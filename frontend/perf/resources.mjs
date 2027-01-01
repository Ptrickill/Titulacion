// PRU-03 (RHE-63): CPU and memory of the containers while the load runs. `docker stats` reads them from outside, so the
// measure does not use the little CPU of the containers; the counters of their limits are read only before and after.
import { spawn, spawnSync } from 'node:child_process';
import { cpus } from 'node:os';

const UNITS = { B: 1, kB: 1e3, KiB: 1024, MB: 1e6, MiB: 1024 ** 2, GB: 1e9, GiB: 1024 ** 3 };
const SERVICES = ['backend', 'db', 'web', 'k6'];

function bytesOf(text) {
    const [, value, unit] = /^([\d.]+)([A-Za-z]+)$/.exec(text.trim());
    return Number(value) * UNITS[unit];
}

const times = () =>
    cpus().reduce(
        (sum, { times: t }) => ({
            idle: sum.idle + t.idle,
            total: sum.total + t.user + t.nice + t.sys + t.irq + t.idle,
        }),
        { idle: 0, total: 0 },
    );

function summary(values) {
    const sorted = [...values].sort((a, b) => a - b);
    return {
        average: sorted.reduce((sum, value) => sum + value, 0) / sorted.length,
        p95: sorted[Math.ceil(sorted.length * 0.95) - 1],
        max: sorted.at(-1),
    };
}

// SetThreadExecutionState lasts as long as the process, and this one ends with its input: no setting of Windows changes
const KEEP_AWAKE = `
$kernel = Add-Type -Name Power -Namespace Perf -PassThru -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint flags);'
[void]$kernel::SetThreadExecutionState([uint32]2147483649)
[void][Console]::In.ReadToEnd()
`;

/** Keeps Windows from sleeping when nobody uses the keyboard: a sleeping machine stops the test in the middle. */
export function keepAwake() {
    if (process.platform !== 'win32') {
        return () => undefined;
    }
    const child = spawn('powershell.exe', ['-NoProfile', '-Command', KEEP_AWAKE], {
        stdio: ['pipe', 'ignore', 'ignore'],
    });
    child.on('error', () => undefined);
    return () => child.stdin.end();
}

/** 'AC' or 'battery', which makes a laptop slower; null where there is no battery to ask about. */
export function powerSource() {
    if (process.platform !== 'win32') {
        return null;
    }
    const { stdout } = spawnSync(
        'powershell.exe',
        ['-NoProfile', '-Command', '(Get-CimInstance Win32_Battery).BatteryStatus'],
        { encoding: 'utf8' },
    );
    const status = stdout?.trim();
    return status ? (status === '1' ? 'battery' : 'AC') : null;
}

const TICK_MILLIS = 2000;

export class Monitor {
    #samples = [];
    #machine = [];
    #rest = '';
    #longestStop = 0;

    constructor({ project }) {
        this.project = project;
        this.stats = spawn('docker', ['stats', '--no-trunc', '--format', '{{json .}}']);
        this.stats.stdout.on('data', (chunk) => this.#read(String(chunk)));
        this.stats.on('error', () => undefined);
        let previous = times();
        let last = Date.now();
        this.timer = setInterval(() => {
            this.#longestStop = Math.max(this.#longestStop, Date.now() - last - TICK_MILLIS);
            last = Date.now();
            const current = times();
            const total = current.total - previous.total;
            this.#machine.push({ at: Date.now(), cpu: 1 - (current.idle - previous.idle) / total });
            previous = current;
        }, TICK_MILLIS);
    }

    #read(text) {
        // The stream redraws a screen: each line may start with control sequences
        const lines = (this.#rest + text).split('\n');
        this.#rest = lines.pop();
        for (const line of lines) {
            const start = line.indexOf('{');
            const end = line.lastIndexOf('}');
            if (start < 0 || end < start) {
                continue;
            }
            const { Name, CPUPerc, MemUsage } = JSON.parse(line.slice(start, end + 1));
            if (!CPUPerc.startsWith('-')) {
                this.#samples.push({
                    at: Date.now(),
                    name: Name,
                    // In cores: 100 % of docker stats is a whole core
                    cpu: Number(CPUPerc.replace('%', '')) / 100,
                    memory: bytesOf(MemUsage.split('/')[0]),
                });
            }
        }
    }

    /** The longest time this process did not run: the machine slept or froze, and the load with it. */
    get longestStopSeconds() {
        return this.#longestStop / 1000;
    }

    stop() {
        clearInterval(this.timer);
        this.stats.kill();
        return this;
    }

    /** The use of each container of the test, of the others together and of the whole machine in a period. */
    between(from, to) {
        const inside = this.#samples.filter(({ at }) => at >= from && at <= to);
        const serviceOf = (name) =>
            SERVICES.find((service) => name.startsWith(`${this.project}-${service}-`));
        const services = {};
        for (const service of SERVICES) {
            const own = inside.filter(({ name }) => serviceOf(name) === service);
            services[service] = {
                samples: own.length,
                cpuCores: summary(own.map(({ cpu }) => cpu)),
                memoryBytes: summary(own.map(({ memory }) => memory)),
            };
        }
        const others = {};
        for (const { name, cpu, memory } of inside.filter((sample) => !serviceOf(sample.name))) {
            others[name] ??= { cpu: [], memory: [] };
            others[name].cpu.push(cpu);
            others[name].memory.push(memory);
        }
        const byName = Object.fromEntries(
            Object.entries(others).map(([name, { cpu, memory }]) => [
                name,
                { cpuCores: summary(cpu).average, memoryBytes: summary(memory).average },
            ]),
        );
        const minutes = [];
        for (let start = from; start < to; start += 60_000) {
            const ofMinute = (service) =>
                summary(
                    inside
                        .filter(
                            ({ at, name }) =>
                                at >= start && at < start + 60_000 && serviceOf(name) === service,
                        )
                        .map(({ cpu }) => cpu),
                ).average;
            minutes.push({ backendCpuCores: ofMinute('backend'), dbCpuCores: ofMinute('db') });
        }
        const machine = this.#machine
            .filter(({ at }) => at >= from && at <= to)
            .map(({ cpu }) => cpu);
        return {
            services,
            minutes,
            others: {
                containers: byName,
                cpuCores: Object.values(byName).reduce((sum, { cpuCores }) => sum + cpuCores, 0),
                cores: cpus().length,
            },
            machineCpu: summary(machine),
        };
    }
}

const READ_CGROUP = `
if [ -f /sys/fs/cgroup/cgroup.controllers ]; then
  cat /sys/fs/cgroup/cpu.stat
  echo cpu_max $(cat /sys/fs/cgroup/cpu.max)
  echo memory_limit $(cat /sys/fs/cgroup/memory.max)
  echo swap_limit $(cat /sys/fs/cgroup/memory.swap.max)
  echo memory_peak $(cat /sys/fs/cgroup/memory.peak)
  sed 's/^/event_/' /sys/fs/cgroup/memory.events
else
  cat /sys/fs/cgroup/cpu/cpu.stat
  echo usage_nsec $(cat /sys/fs/cgroup/cpuacct/cpuacct.usage)
  echo cpu_max $(cat /sys/fs/cgroup/cpu/cpu.cfs_quota_us) $(cat /sys/fs/cgroup/cpu/cpu.cfs_period_us)
  echo memory_limit $(cat /sys/fs/cgroup/memory/memory.limit_in_bytes)
  echo memory_and_swap_limit $(cat /sys/fs/cgroup/memory/memory.memsw.limit_in_bytes)
  echo memory_peak $(cat /sys/fs/cgroup/memory/memory.max_usage_in_bytes)
  echo event_max $(cat /sys/fs/cgroup/memory/memory.failcnt)
fi
grep -E '^(VmHWM|VmRSS)' /proc/1/status | tr -d ':' | sed 's/ kB//'
`;

/** The limits of a container and the counters of its use, the same with both versions of cgroup. */
export async function readCgroup(shell) {
    const values = Object.fromEntries(
        (await shell(READ_CGROUP))
            .trim()
            .split('\n')
            .map((line) =>
                line
                    .trim()
                    .split(/\s+(.*)/)
                    .slice(0, 2),
            ),
    );
    const [quota, period] = values.cpu_max.split(' ').map(Number);
    return {
        cpuLimit: quota / period,
        memoryLimitBytes: Number(values.memory_limit),
        withoutSwap:
            values.memory_and_swap_limit === undefined
                ? values.swap_limit === '0'
                : values.memory_and_swap_limit === values.memory_limit,
        cpuSeconds: values.usage_usec ? values.usage_usec / 1e6 : values.usage_nsec / 1e9,
        periods: Number(values.nr_periods),
        throttledPeriods: Number(values.nr_throttled),
        throttledSeconds: values.throttled_usec
            ? values.throttled_usec / 1e6
            : values.throttled_time / 1e9,
        memoryPeakBytes: Number(values.memory_peak),
        memoryLimitHits: Number(values.event_max),
        processPeakBytes: Number(values.VmHWM) * 1024,
    };
}
