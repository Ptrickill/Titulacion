import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatChipOption } from '@angular/material/chips';
import { MatSelect } from '@angular/material/select';
import { By } from '@angular/platform-browser';
import { fakeUnitSummary } from '../../../shared/equipment/equipment-testing';
import { fakeCatalog } from '../assessment/assessment-testing';
import {
  ExerciseRow,
  exerciseProblem,
  exercisesOf,
  exercisesSummary,
  measurementProblem,
  MeasurementRow,
  measurementsSummary,
  SessionExercises,
  SessionInterventions,
  SessionMeasurements,
} from './soap-editors';
import { AppliedIntervention } from './therapy-session-api';

@Component({
  imports: [SessionMeasurements, SessionInterventions, SessionExercises],
  template: `
    <app-session-measurements [catalog]="catalog" [(rows)]="measurements" />
    <app-session-interventions
      [catalog]="catalog"
      [units]="units"
      [reservedUnits]="reservedUnits()"
      [(interventions)]="interventions"
    />
    <app-session-exercises [catalog]="catalog" [(rows)]="exercises" />
  `,
})
class Host {
  readonly catalog = fakeCatalog();
  readonly measurements = signal<MeasurementRow[]>([]);
  readonly interventions = signal<AppliedIntervention[]>([]);
  readonly exercises = signal<ExerciseRow[]>([]);
  readonly units = [
    fakeUnitSummary(),
    fakeUnitSummary({ id: 3, name: 'Electroestimulador portátil', code: 'TENS-02' }),
    fakeUnitSummary({ id: 2, name: 'Ultrasonido', code: 'US-01', type: 'ULTRASOUND' }),
  ];
  readonly reservedUnits = signal<Partial<Record<string, number>>>({});
}

describe('SOAP editors (MEJ-10)', () => {
  const catalog = fakeCatalog();

  describe('rules', () => {
    it('checks a measurement as the backend does', () => {
      const row = (change: Partial<MeasurementRow>): MeasurementRow => ({
        kind: 'ROM',
        code: 'SHOULDER_FLEXION',
        side: 'LEFT',
        value: 120,
        ...change,
      });
      expect(measurementProblem(row({}), catalog)).toBeNull();
      expect(measurementProblem(row({ value: null }), catalog)).toBe(
        'Complete la medición o quítela.',
      );
      expect(measurementProblem(row({ side: 'NONE' }), catalog)).toBe('Elija el lado.');
      expect(measurementProblem(row({ value: 201 }), catalog)).toBe('Los grados van de -90 a 200.');
      expect(
        measurementProblem(
          row({ kind: 'STRENGTH', code: 'TRUNK_FLEXORS', side: 'NONE', value: 6 }),
          catalog,
        ),
      ).toBe('La fuerza va de 0 a 5.');
    });

    it('checks the dose of an exercise and turns the rows into the request', () => {
      const row: ExerciseRow = {
        exercise: 'PELVIC_TILT',
        sets: 3,
        repetitions: 10,
        timesPerDay: 2,
      };
      expect(exerciseProblem(row)).toBeNull();
      expect(exerciseProblem({ ...row, repetitions: 101 })).toBe(
        'Las repeticiones van de 1 a 100.',
      );
      expect(exerciseProblem({ ...row, timesPerDay: 0 })).toBe('De 1 a 5 veces al día.');
      expect(exercisesOf([row])).toEqual([row]);
      expect(exercisesOf([{ ...row, exercise: '' }])).toBeNull();
    });
  });

  describe('components', () => {
    let fixture: ComponentFixture<Host>;
    let host: Host;
    let element: HTMLElement;

    async function settle(): Promise<void> {
      fixture.detectChanges();
      await fixture.whenStable();
    }

    const button = (text: string) =>
      Array.from(element.querySelectorAll('button')).find((b) => b.textContent?.includes(text))!;

    beforeEach(async () => {
      fixture = TestBed.createComponent(Host);
      host = fixture.componentInstance;
      element = fixture.nativeElement;
      await settle();
    });

    it('adds and removes measurements and exercises, with a common dose by default', async () => {
      button('Agregar medición').click();
      button('Agregar ejercicio').click();
      await settle();

      expect(host.measurements()).toEqual([{ kind: 'ROM', code: '', side: 'NONE', value: null }]);
      expect(host.exercises()).toEqual([
        { exercise: '', sets: 3, repetitions: 10, timesPerDay: 2 },
      ]);
      expect(element.querySelectorAll('.row').length).toBe(2);

      element.querySelector<HTMLButtonElement>('[aria-label="Quitar medición 1"]')!.click();
      await settle();
      expect(host.measurements()).toEqual([]);
    });

    it('shows the problem of a complete row out of range', async () => {
      host.measurements.set([{ kind: 'STRENGTH', code: 'KNEE_EXTENSORS', side: 'LEFT', value: 7 }]);
      host.exercises.set([{ exercise: 'PELVIC_TILT', sets: 12, repetitions: 10, timesPerDay: 2 }]);
      await settle();

      const problems = Array.from(element.querySelectorAll('.problem')).map((p) => p.textContent);
      expect(problems).toEqual(['La fuerza va de 0 a 5.', 'Las series van de 1 a 10.']);
    });

    it('chooses the interventions in the order of the catalog, 10 minutes each by default', async () => {
      const chips = fixture.debugElement.queryAll(By.directive(MatChipOption));
      expect(chips.length).toBe(catalog.interventions.length);
      // The invasive one (dry needling) carries its icon and its notice once chosen
      const needling = chips.find((chip) =>
        chip.nativeElement.textContent.includes('Punción seca'),
      )!;
      (needling.componentInstance as MatChipOption).selectViaInteraction();
      (chips.at(0)!.componentInstance as MatChipOption).selectViaInteraction();
      await settle();

      expect(host.interventions().map((item) => item.intervention)).toEqual([
        catalog.interventions[0].code,
        'DRY_NEEDLING',
      ]);
      expect(host.interventions().every((item) => item.durationMinutes === 10)).toBe(true);
      expect(element.textContent).toContain('La punción seca necesita el consentimiento');

      const duration = element.querySelector<HTMLInputElement>('.durations input')!;
      duration.value = '25';
      duration.dispatchEvent(new Event('input'));
      await settle();
      expect(host.interventions()[0].durationMinutes).toBe(25);
    });
    it('offers the units of the type of an intervention with equipment, starting with the reserved one (MEJ-12)', async () => {
      host.reservedUnits.set({ ELECTROTHERAPY: 3 });
      await settle();
      const chips = fixture.debugElement.queryAll(By.directive(MatChipOption));
      const tens = chips.find((chip) => chip.nativeElement.textContent.includes('TENS'))!;
      const manual = chips.find((chip) =>
        chip.nativeElement.textContent.includes('Terapia manual'),
      )!;
      (tens.componentInstance as MatChipOption).selectViaInteraction();
      (manual.componentInstance as MatChipOption).selectViaInteraction();
      await settle();

      expect(host.interventions()).toEqual([
        { intervention: 'MANUAL_THERAPY', durationMinutes: 10, equipmentUnitId: null },
        { intervention: 'TENS', durationMinutes: 10, equipmentUnitId: 3 },
      ]);
      // Only the intervention with equipment asks for its unit, and only among those of its type
      const unitCss = '.intervention mat-select[aria-label^="Equipo usado"]';
      const selects = element.querySelectorAll(unitCss);
      expect(selects.length).toBe(1);
      expect(selects[0].getAttribute('aria-label')).toBe(
        'Equipo usado en Corrientes analgésicas (TENS)',
      );
      const select = fixture.debugElement.query(By.css(unitCss)).componentInstance as MatSelect;
      expect(select.value).toBe(3);
      expect(select.options.map((option) => option.viewValue)).toEqual([
        'Sin indicar',
        'Electroestimulador TENS · TENS-01',
        'Electroestimulador portátil · TENS-02',
      ]);

      select.valueChange.emit(null);
      await settle();
      expect(host.interventions()[1]).toEqual({
        intervention: 'TENS',
        durationMinutes: 10,
        equipmentUnitId: null,
      });
    });

    it('groups the interventions and records the material used, never reserved (MEJ-18)', async () => {
      const groups = Array.from(
        element.querySelectorAll('app-session-interventions .chip-group'),
      ).map((group) => group.getAttribute('aria-label'));
      expect(groups).toEqual([
        'Terapia manual',
        'Ejercicio terapéutico',
        'Agentes físicos y equipos',
        'Otras',
      ]);
      // Every chip is still in the one listbox
      expect(fixture.debugElement.queryAll(By.directive(MatChipOption)).length).toBe(
        catalog.interventions.length,
      );

      host.interventions.set([{ intervention: 'STRENGTHENING', durationMinutes: 20 }]);
      await settle();
      const material = fixture.debugElement.query(
        By.css('mat-select[aria-label="Material usado en Fortalecimiento"]'),
      ).componentInstance as MatSelect;
      expect(material.options.map((option) => option.viewValue)).toEqual([
        'Pesas',
        'Bosu',
        'Pelota de Bobath',
        'Banda elástica',
      ]);
      // Kept in the order of the catalog, whatever the order of the clicks
      material.valueChange.emit(['ELASTIC_BAND', 'WEIGHTS']);
      await settle();
      expect(host.interventions()[0].materials).toEqual(['WEIGHTS', 'ELASTIC_BAND']);

      material.valueChange.emit([]);
      await settle();
      expect(host.interventions()[0].materials).toBeUndefined();
      expect(JSON.stringify(host.interventions()[0])).not.toContain('materials');
    });

    it('resets a measurement when its kind changes and starts a sided one on the left', async () => {
      host.measurements.set([{ kind: 'ROM', code: 'SHOULDER_FLEXION', side: 'RIGHT', value: 90 }]);
      host.exercises.set([{ exercise: 'PELVIC_TILT', sets: 3, repetitions: 10, timesPerDay: 2 }]);
      await settle();
      const selectsOf = (css: string) =>
        fixture.debugElement
          .queryAll(By.css(css))
          .map((debug) => debug.componentInstance as MatSelect);
      const [kind, code] = selectsOf('app-session-measurements mat-select');

      kind.valueChange.emit('STRENGTH');
      await settle();
      expect(host.measurements()).toEqual([
        { kind: 'STRENGTH', code: '', side: 'NONE', value: null },
      ]);

      code.valueChange.emit('KNEE_EXTENSORS');
      await settle();
      expect(host.measurements()[0].side).toBe('LEFT');

      code.valueChange.emit('TRUNK_FLEXORS');
      await settle();
      expect(host.measurements()[0]).toEqual({
        kind: 'STRENGTH',
        code: 'TRUNK_FLEXORS',
        side: 'NONE',
        value: null,
      });

      const [exercise] = selectsOf('app-session-exercises mat-select');
      exercise.valueChange.emit('');
      await settle();
      expect(host.exercises()[0].exercise).toBe('');
    });
  });

  describe('summaries of the folded lists (TEC-18)', () => {
    it('names each measurement with its side and value, and skips the rows without a code', () => {
      const rows: MeasurementRow[] = [
        { kind: 'ROM', code: 'SHOULDER_FLEXION', side: 'LEFT', value: 110 },
        { kind: 'STRENGTH', code: 'TRUNK_FLEXORS', side: 'NONE', value: 4 },
        { kind: 'STRENGTH', code: 'KNEE_EXTENSORS', side: 'RIGHT', value: null },
        { kind: 'ROM', code: 'UNKNOWN', side: 'NONE', value: 30 },
        { kind: 'ROM', code: '', side: 'NONE', value: null },
      ];

      expect(measurementsSummary(rows, catalog)).toBe(
        'Flexión izquierdo 110°, Flexores de tronco 4/5, Extensores de rodilla derecho, UNKNOWN 30°',
      );
    });

    it('names each home exercise with its dose, with a dash for what is missing', () => {
      const rows: ExerciseRow[] = [
        { exercise: 'PELVIC_TILT', sets: 3, repetitions: 10, timesPerDay: 2 },
        { exercise: 'UNKNOWN', sets: null, repetitions: null, timesPerDay: null },
        { exercise: '', sets: 1, repetitions: 1, timesPerDay: 1 },
      ];

      expect(exercisesSummary(rows, catalog)).toBe(
        'Basculación pélvica acostado 3 × 10, 2 al día, UNKNOWN – × –, – al día',
      );
    });
  });
});
