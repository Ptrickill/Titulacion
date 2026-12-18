import { consentPendingLabel } from './privacy-labels';

/** MEJ-16 (D24): how long a consent has been pending. */
describe('consentPendingLabel', () => {
  it('counts the days, or says since today, or only that it is pending', () => {
    expect(consentPendingLabel(null)).toBe('Consentimiento pendiente');
    expect(consentPendingLabel(undefined)).toBe('Consentimiento pendiente');
    expect(consentPendingLabel(0)).toBe('Consentimiento pendiente · desde hoy');
    expect(consentPendingLabel(1)).toBe('Consentimiento pendiente · 1 día');
    expect(consentPendingLabel(12)).toBe('Consentimiento pendiente · 12 días');
  });
});
