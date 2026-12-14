import { TestBed } from '@angular/core/testing';
import { fakeClinicalRecord } from './clinical-record-testing';
import { PatientSummaryCard, SummaryCardPatient } from './patient-summary-card';

describe('PatientSummaryCard (MEJ-17)', () => {
  async function render(overrides: Partial<SummaryCardPatient>): Promise<string> {
    const fixture = TestBed.createComponent(PatientSummaryCard);
    fixture.componentRef.setInput('patient', { ...fakeClinicalRecord(15).patient, ...overrides });
    fixture.componentRef.setInput('showContact', true);
    await fixture.whenStable();
    return (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  }

  it('shows the name of the insurer instead of only Sí', async () => {
    expect(await render({ healthInsurer: 'Saludsa' })).toContain('Seguro de salud: Saludsa');
  });

  it('says the insurer is still to be recorded for a patient registered before', async () => {
    expect(await render({ healthInsurer: null })).toContain(
      'Seguro de salud: Sí · Aseguradora por registrar',
    );
  });

  it('shows No without insurance and a dash after an erasure', async () => {
    expect(await render({ hasHealthInsurance: false, healthInsurer: null })).toContain(
      'Seguro de salud: No',
    );
    expect(await render({ hasHealthInsurance: null, healthInsurer: null })).toContain(
      'Seguro de salud: —',
    );
  });
});
