import { HttpClient } from '@angular/common/http';
import { Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatIconModule } from '@angular/material/icon';
import { Observable } from 'rxjs';
import { formatStorage } from './exam-storage';

/** GET /api/operations/exam-storage (MEJ-11): only totals, no exam or patient data. */
export interface ExamStorageStatus {
  usedBytes: number;
  files: number;
  budgetBytes: number;
  alertPercent: number;
  usedPercent: number;
  alert: boolean;
}

/**
 * "Almacenamiento de exámenes" (MEJ-11, adjustment 2): the space the encrypted exam files take in the database against
 * their budget (`app.exams.storage-budget`), with a warning once it reaches `app.exams.storage-alert-percent`. It loads
 * by itself: if it fails, the report is not affected.
 */
@Component({
  selector: 'app-exam-storage-card',
  imports: [MatIconModule],
  template: `
    <section class="card" aria-labelledby="exam-storage-title">
      <header class="heading">
        <div>
          <h2 class="title" id="exam-storage-title">Almacenamiento de exámenes</h2>
          <p class="subtitle">Archivos cifrados de los exámenes en la base de datos</p>
        </div>
        <mat-icon class="icon" aria-hidden="true">storage</mat-icon>
      </header>
      @if (status(); as s) {
        <p class="figures">
          <strong>{{ format(s.usedBytes) }}</strong> de {{ format(s.budgetBytes) }} ({{
            s.usedPercent
          }}
          %) · {{ s.files }} {{ s.files === 1 ? 'archivo' : 'archivos' }}
        </p>
        <div
          class="meter"
          [class.alert]="s.alert"
          role="progressbar"
          aria-label="Almacenamiento usado"
          aria-valuemin="0"
          aria-valuemax="100"
          [attr.aria-valuenow]="clamped()"
        >
          <span class="fill" [style.width.%]="clamped()"></span>
          <span class="threshold" [style.left.%]="s.alertPercent" aria-hidden="true"></span>
        </div>
        @if (s.alert) {
          <p class="warning" role="status">
            <mat-icon aria-hidden="true">warning</mat-icon>
            <span>
              Se alcanzó el {{ s.alertPercent }} % del presupuesto. Coordine ampliar el plan de la
              base de datos antes de llenarla.
            </span>
          </p>
        } @else {
          <p class="note">Aviso al llegar al {{ s.alertPercent }} % del presupuesto.</p>
        }
      } @else if (resource.error()) {
        <p class="note" role="status">No se pudo consultar el almacenamiento.</p>
      } @else {
        <p class="note">Cargando…</p>
      }
    </section>
  `,
  styleUrl: './exam-storage-card.scss',
})
export class ExamStorageCard {
  private readonly http = inject(HttpClient);

  protected readonly resource = rxResource({
    stream: (): Observable<ExamStorageStatus> =>
      this.http.get<ExamStorageStatus>('/api/operations/exam-storage'),
  });
  protected readonly status = computed(() =>
    this.resource.hasValue() ? this.resource.value() : null,
  );
  protected readonly clamped = computed(() => Math.min(100, this.status()?.usedPercent ?? 0));
  protected readonly format = formatStorage;
}
