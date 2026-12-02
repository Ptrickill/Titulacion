import { formatDate } from '@angular/common';
import { Component, computed, ElementRef, inject, input, LOCALE_ID } from '@angular/core';
import {
  BarController,
  BarElement,
  CategoryScale,
  ChartConfiguration,
  ChartData,
  Legend,
  LinearScale,
  LineController,
  LineElement,
  PointElement,
  Tooltip,
} from 'chart.js';
import { BaseChartDirective, provideCharts } from 'ng2-charts';
import { AssessmentPoint, ClinicalCatalog } from './assessment-api';

/** The series colors when the stylesheet is not loaded (unit tests); same as _tokens.scss. */
const FALLBACK = {
  series: ['#257de0', '#f47230', '#00b894', '#f2a600'],
  surface: '#ffffff',
  grid: '#e2e8f0',
  text: '#64748b',
  font: "'Plus Jakarta Sans', Roboto, 'Segoe UI', sans-serif",
} as const;

/** At most four assessments are compared: the initial one and the three most recent reassessments. */
const MAX_POINTS = 4;

/** A row of the comparison: a movement or a muscle group on a side, with its value in each assessment. */
export interface ComparisonRow {
  label: string;
  values: (number | null)[];
}

/** A scale with its score in each assessment that recorded it. */
export interface ScaleSeries {
  code: string;
  label: string;
  unit: string;
  min: number;
  max: number;
  points: { label: string; score: number }[];
}

const SIDES: Record<string, string> = { LEFT: ' (izq.)', RIGHT: ' (der.)', NONE: '' };

/**
 * The comparative charts of the reassessment (MEJ-10, D65): grouped bars per movement (degrees) and per muscle group
 * (Daniels), one series per assessment in a fixed color order (the initial one first), and one small line per
 * functional scale (each scale has its own range, so they never share an axis). Every value is also in the table
 * below the charts.
 */
@Component({
  selector: 'app-comparison-charts',
  imports: [BaseChartDirective],
  providers: [
    provideCharts({
      registerables: [
        BarController,
        BarElement,
        LineController,
        LineElement,
        PointElement,
        LinearScale,
        CategoryScale,
        Tooltip,
        Legend,
      ],
    }),
  ],
  templateUrl: './comparison-charts.html',
  styleUrl: './comparison-charts.scss',
})
export class ComparisonCharts {
  readonly points = input.required<AssessmentPoint[]>();
  readonly catalog = input.required<ClinicalCatalog>();

  private readonly locale = inject(LOCALE_ID);
  private readonly theme = readTokens(inject(ElementRef<HTMLElement>).nativeElement);
  private readonly font = { family: this.theme.font, size: 12 };

  /** The initial assessment and the most recent reassessments, in chronological order. */
  protected readonly shown = computed(() => {
    const points = this.points();
    return points.length <= MAX_POINTS ? points : [points[0], ...points.slice(-(MAX_POINTS - 1))];
  });

  protected readonly seriesLabels = computed(() =>
    this.shown().map(
      (point) =>
        `${point.kind === 'INITIAL' ? 'Inicial' : 'Reevaluación'} ${formatDate(point.assessedOn, 'dd/MM', this.locale)}`,
    ),
  );

  protected readonly colors = this.theme.series;

  protected readonly rom = computed<ComparisonRow[]>(() =>
    this.rows(
      (point) => point.examination.rom.map((row) => ({
        key: `${row.movement}:${row.side}`,
        label: this.movementLabel(row.movement) + SIDES[row.side],
        value: row.activeDegrees ?? row.passiveDegrees ?? null,
      })),
    ),
  );

  protected readonly strength = computed<ComparisonRow[]>(() =>
    this.rows(
      (point) => point.examination.strength.map((row) => ({
        key: `${row.muscleGroup}:${row.side}`,
        label: this.muscleLabel(row.muscleGroup) + SIDES[row.side],
        value: row.grade,
      })),
    ),
  );

  protected readonly scales = computed<ScaleSeries[]>(() =>
    this.catalog()
      .scales.map((scale) => ({
        code: scale.code,
        label: scale.label,
        unit: scale.unit,
        min: scale.min,
        max: scale.max,
        points: this.shown().flatMap((point, index) => {
          const score = point.examination.scales.find((row) => row.scale === scale.code)?.score;
          return score === undefined ? [] : [{ label: this.seriesLabels()[index], score }];
        }),
      }))
      .filter((series) => series.points.length > 0),
  );

  protected readonly romData = computed(() => this.barData(this.rom()));
  protected readonly strengthData = computed(() => this.barData(this.strength()));

  protected readonly romOptions = this.barOptions('Grados', undefined, '°');
  protected readonly strengthOptions = this.barOptions('Fuerza (0–5)', 5, '/5');

  protected lineData(series: ScaleSeries): ChartData<'line', number[], string> {
    const color = this.theme.series[0];
    return {
      labels: series.points.map((point) => point.label),
      datasets: [
        {
          label: series.label,
          data: series.points.map((point) => point.score),
          borderColor: color,
          borderWidth: 2,
          pointRadius: 4,
          pointHoverRadius: 6,
          pointHitRadius: 12,
          pointBackgroundColor: color,
          pointBorderColor: this.theme.surface,
          pointBorderWidth: 2,
        },
      ],
    };
  }

  protected lineOptions(series: ScaleSeries): ChartConfiguration<'line', number[], string>['options'] {
    return {
      responsive: true,
      maintainAspectRatio: false,
      animation: false,
      scales: {
        y: {
          min: series.min,
          max: series.max,
          ticks: { color: this.theme.text, font: this.font, maxTicksLimit: 5 },
          grid: { color: this.theme.grid },
          border: { display: false },
        },
        x: { ticks: { color: this.theme.text, font: this.font, maxRotation: 0 }, grid: { display: false } },
      },
      plugins: {
        legend: { display: false },
        tooltip: {
          displayColors: false,
          callbacks: { label: (item) => `${item.raw} ${series.unit}` },
        },
      },
    };
  }

  /** The score of the scale in the assessment of that column, or a dash. */
  protected scoreOf(series: ScaleSeries, label: string): string {
    const point = series.points.find((candidate) => candidate.label === label);
    return point ? `${point.score} ${series.unit}` : '—';
  }

  /** The rows of every assessment shown, each value in the column of its assessment. */
  private rows(
    read: (point: AssessmentPoint) => { key: string; label: string; value: number | null }[],
  ): ComparisonRow[] {
    const rows = new Map<string, ComparisonRow>();
    const shown = this.shown();
    shown.forEach((point, column) => {
      for (const cell of read(point)) {
        const row = rows.get(cell.key) ?? { label: cell.label, values: shown.map(() => null) };
        row.values[column] = cell.value;
        rows.set(cell.key, row);
      }
    });
    return [...rows.values()];
  }

  private barData(rows: ComparisonRow[]): ChartData<'bar', (number | null)[], string> {
    return {
      labels: rows.map((row) => row.label),
      datasets: this.shown().map((_, column) => ({
        label: this.seriesLabels()[column],
        data: rows.map((row) => row.values[column]),
        backgroundColor: this.theme.series[column],
        // A 2px surface border separates the bars of a group
        borderColor: this.theme.surface,
        borderWidth: 2,
        borderRadius: 4,
        borderSkipped: 'start',
        maxBarThickness: 28,
      })),
    };
  }

  private barOptions(
    title: string,
    max: number | undefined,
    unit: string,
  ): ChartConfiguration<'bar', (number | null)[], string>['options'] {
    return {
      responsive: true,
      maintainAspectRatio: false,
      animation: false,
      interaction: { mode: 'index', intersect: false },
      scales: {
        y: {
          beginAtZero: true,
          max,
          ticks: { color: this.theme.text, font: this.font, stepSize: max === 5 ? 1 : undefined },
          grid: { color: this.theme.grid },
          border: { display: false },
          title: { display: true, text: title, color: this.theme.text, font: this.font },
        },
        x: { ticks: { color: this.theme.text, font: this.font, autoSkip: false }, grid: { display: false } },
      },
      plugins: {
        legend: {
          position: 'top',
          align: 'start',
          labels: { color: this.theme.text, font: this.font, boxWidth: 12, boxHeight: 12 },
        },
        tooltip: {
          callbacks: {
            label: (item) =>
              item.raw === null ? `${item.dataset.label}: sin medir` : `${item.dataset.label}: ${item.raw}${unit}`,
          },
        },
      },
    };
  }

  private movementLabel(code: string): string {
    const movement = this.catalog().movements.find((option) => option.code === code);
    const region = this.catalog().bodyRegions.find((option) => option.code === movement?.region)?.label;
    return movement ? `${region ?? ''} ${movement.label.toLowerCase()}`.trim() : code;
  }

  private muscleLabel(code: string): string {
    return this.catalog().muscleGroups.find((option) => option.code === code)?.label ?? code;
  }
}

/** Chart.js draws on a canvas, which cannot read CSS variables: the tokens are resolved once. */
function readTokens(element: HTMLElement) {
  const style = getComputedStyle(element);
  const token = (name: string, fallback: string) => style.getPropertyValue(name).trim() || fallback;
  return {
    series: FALLBACK.series.map((color, index) => token(`--re-series-${index + 1}`, color)),
    surface: token('--re-card', FALLBACK.surface),
    grid: token('--re-gray-200', FALLBACK.grid),
    text: token('--re-text-muted', FALLBACK.text),
    font: token('--re-font-sans', FALLBACK.font),
  };
}
