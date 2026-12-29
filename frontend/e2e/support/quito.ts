/** Dates of the clinic, always in Quito, whatever the zone of the machine that runs the tests. */
const ZONE = 'America/Guayaquil';

/** yyyy-MM-dd in Quito, some days from now. */
export function quitoDate(daysFromNow = 0): string {
  const moment = new Date(Date.now() + daysFromNow * 24 * 60 * 60 * 1000);
  return new Intl.DateTimeFormat('en-CA', { timeZone: ZONE }).format(moment);
}

/** dd/MM/yyyy, as the pages show and type a date. */
export function shown(date: string): string {
  const [year, month, day] = date.split('-');
  return `${day}/${month}/${year}`;
}

/**
 * Clicks of "Semana siguiente" from the current week of the clinic to the week of a date. The week goes from Monday to
 * Saturday, and on a Sunday the clinic shows the following one.
 */
export function weeksUntil(date: string): number {
  const day = 24 * 60 * 60 * 1000;
  const mondayOf = (value: string): number => {
    const time = Date.parse(`${value}T00:00:00Z`);
    const weekday = new Date(time).getUTCDay();
    return time + (weekday === 0 ? 1 : 1 - weekday) * day;
  };
  return Math.round((mondayOf(date) - mondayOf(quitoDate())) / (7 * day));
}
