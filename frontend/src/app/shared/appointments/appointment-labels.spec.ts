import {
  addDays,
  appointmentsToCancel,
  dayHeading,
  longDate,
  shortDayHeading,
  weekDates,
  weekRangeLabel,
  workDayOf,
} from './appointment-labels';

describe('appointment labels (MEJ-07)', () => {
  it('moves between days across months and years, without time zone shifts', () => {
    expect(addDays('2026-11-30', 7)).toBe('2026-12-07');
    expect(addDays('2026-12-28', 7)).toBe('2027-01-04');
    expect(addDays('2026-12-07', -7)).toBe('2026-11-30');
  });

  it('lists Monday to Saturday of a week', () => {
    expect(weekDates('2026-11-30')).toEqual([
      '2026-11-30',
      '2026-12-01',
      '2026-12-02',
      '2026-12-03',
      '2026-12-04',
      '2026-12-05',
    ]);
  });

  it('names the days in Spanish', () => {
    expect(workDayOf('2026-11-30')).toBe('MONDAY');
    expect(workDayOf('2026-12-06')).toBeNull();
    expect(dayHeading('2026-12-02')).toBe('Miércoles 02/12');
    expect(shortDayHeading('2026-12-05')).toBe('Sáb 05/12');
    expect(longDate('2026-12-02')).toBe('miércoles 2 de diciembre');
    expect(weekRangeLabel('2026-12-28', '2027-01-02')).toBe('28/12 – 02/01/2027');
  });

  it('tells how many appointments the system will cancel (TEC-17)', () => {
    expect(appointmentsToCancel(0)).toBe('');
    expect(appointmentsToCancel(1)).toBe('Se cancelará 1 cita agendada que aún no empieza.');
    expect(appointmentsToCancel(4)).toBe('Se cancelarán 4 citas agendadas que aún no empiezan.');
  });
});
