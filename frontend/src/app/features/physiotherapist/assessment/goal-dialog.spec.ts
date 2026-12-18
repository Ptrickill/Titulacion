import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { GoalDialog, GoalDialogData } from './goal-dialog';
import { fakeCatalog } from './assessment-testing';

describe('GoalDialog (MEJ-08)', () => {
  const ref = { close: vi.fn() };

  async function open(data: Partial<GoalDialogData> = {}) {
    TestBed.configureTestingModule({
      providers: [
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: { catalog: fakeCatalog(), ...data } },
      ],
    });
    const fixture = TestBed.createComponent(GoalDialog);
    await fixture.whenStable();
    return fixture;
  }

  beforeEach(() => ref.close.mockReset());

  it('starts with "Reducir el dolor", whose metric is the EVA, and closes with the request', async () => {
    const fixture = await open();
    const form = fixture.componentInstance['form'];
    form.patchValue({ targetValue: 3, targetWeeks: 6, metric: 'OTHER' });
    await fixture.whenStable();

    expect(fixture.nativeElement.textContent).toContain('EVA meta (0 a 10)');
    fixture.componentInstance['save']();
    expect(ref.close).toHaveBeenCalledWith({
      term: 'SHORT',
      template: 'REDUCE_PAIN',
      description: null,
      metric: 'PAIN_SCORE',
      metricReference: null,
      targetValue: 3,
      targetWeeks: 6,
      status: undefined,
    });
  });

  it('asks for a short text and drops the target of a goal without a measure', async () => {
    const fixture = await open();
    const form = fixture.componentInstance['form'];
    form.patchValue({ template: null, description: ' Volver a correr 5 km ', metric: 'OTHER', targetValue: 9 });
    await fixture.whenStable();

    expect(fixture.nativeElement.querySelector('[formcontrolname="description"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[formcontrolname="targetValue"]')).toBeNull();
    fixture.componentInstance['save']();
    expect(ref.close).toHaveBeenCalledWith(
      expect.objectContaining({ description: 'Volver a correr 5 km', metric: 'OTHER', targetValue: null }),
    );
  });

  it('edits a goal with its status', async () => {
    const fixture = await open({
      goal: {
        id: 9,
        term: 'LONG',
        template: 'RETURN_TO_WORK',
        description: null,
        metric: 'OTHER',
        metricReference: null,
        targetValue: null,
        targetWeeks: 12,
        status: 'IN_PROGRESS',
        achievedOn: null,
      },
    });
    expect(fixture.nativeElement.textContent).toContain('Editar objetivo');
    fixture.componentInstance['form'].patchValue({ status: 'ACHIEVED' });
    fixture.componentInstance['save']();
    expect(ref.close).toHaveBeenCalledWith(
      expect.objectContaining({ template: 'RETURN_TO_WORK', status: 'ACHIEVED', targetWeeks: 12 }),
    );
  });
});
