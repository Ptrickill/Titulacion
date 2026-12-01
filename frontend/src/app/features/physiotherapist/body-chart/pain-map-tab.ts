import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { PainZone } from '../../../shared/body-chart/body-zones';
import { AssessmentApi, ClinicalCatalog } from '../assessment/assessment-api';
import { normalizePainMap, PainMapEditor, samePainMap } from './pain-map-editor';

/**
 * Tab "Mapa del dolor" of the assessment (MEJ-09): the pain map of the initial assessment, saved apart. Without zones
 * it records that nothing hurts ("Guardar sin dolor"). Links to the evolution of the map in the sessions.
 */
@Component({
  selector: 'app-pain-map-tab',
  imports: [RouterLink, MatButtonModule, MatIconModule, PainMapEditor],
  template: `
    <section class="block">
      <div class="head">
        <div>
          <h3 class="block-title">Mapa del dolor de la valoración inicial</h3>
          <p class="block-note">
            @if (value() === null) {
              Aún no se registra el mapa. Marque cada zona con dolor; si no hay dolor, guárdelo sin zonas.
            } @else {
              Cada sesión puede registrar su propio mapa; la evolución los compara con este.
            }
          </p>
        </div>
        <a mat-stroked-button [routerLink]="evolutionLink()">
          <mat-icon aria-hidden="true">compare</mat-icon>
          Ver evolución
        </a>
      </div>
      <app-pain-map-editor [catalog]="catalog()" [editable]="editable()" [(zones)]="zones" />
    </section>
    @if (error(); as message) {
      <p class="error" role="alert"><mat-icon aria-hidden="true">error</mat-icon>{{ message }}</p>
    }
    @if (editable()) {
      <div class="actions">
        <button mat-flat-button type="button" [disabled]="saving() || !canSave()" (click)="save()">
          <mat-icon aria-hidden="true">save</mat-icon>
          {{ saving() ? 'Guardando…' : zones().length === 0 ? 'Guardar sin dolor' : 'Guardar mapa' }}
        </button>
      </div>
    }
  `,
  styleUrl: '../assessment/assessment-tab.scss',
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-2) var(--re-space-4);
      align-items: flex-start;
      justify-content: space-between;
      margin-bottom: var(--re-space-3);
    }
    .head .block-note {
      margin-bottom: 0;
    }
  `,
})
export class PainMapTab {
  private readonly api = inject(AssessmentApi);
  private readonly snackBar = inject(MatSnackBar);

  readonly patientId = input.required<number>();
  readonly treatmentId = input.required<number>();
  readonly catalog = input.required<ClinicalCatalog>();
  /** The saved map: its zones, empty when nothing hurts, or null when it was not recorded. */
  readonly value = input.required<PainZone[] | null>();
  readonly editable = input(true);
  readonly saved = output<PainZone[]>();

  protected readonly zones = signal<PainZone[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly evolutionLink = computed(
    () => `/physio/patients/${this.patientId()}/treatments/${this.treatmentId()}/body-chart`,
  );

  constructor() {
    effect(() => this.zones.set(this.value() ?? []));
  }

  /** Changes not saved: zones on a map not recorded yet, or a map that differs from the saved one. */
  dirty(): boolean {
    const value = this.value();
    return value === null ? this.zones().length > 0 : !samePainMap(this.zones(), value);
  }

  /** A map not recorded yet can be saved even without zones (nothing hurts). */
  protected canSave(): boolean {
    return this.value() === null || this.dirty();
  }

  /** Drops the changes not saved. */
  discard(): void {
    this.zones.set(this.value() ?? []);
    this.error.set(null);
  }

  protected save(): void {
    this.saving.set(true);
    this.error.set(null);
    this.api
      .savePainMap(this.treatmentId(), normalizePainMap(this.zones()))
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (saved) => {
          this.snackBar.open('Mapa del dolor guardado.', 'Cerrar', { duration: 4000 });
          this.saved.emit(saved);
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudo guardar el mapa del dolor.')),
      });
  }
}
