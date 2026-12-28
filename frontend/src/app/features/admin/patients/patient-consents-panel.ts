import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { catchError, filter, finalize, Observable, of, switchMap } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { AppointmentApi } from '../../../shared/appointments/appointment-api';
import { appointmentsToCancel } from '../../../shared/appointments/appointment-labels';
import {
  CONSENT_TEXT_KEYS,
  ConsentType,
  LegalApi,
  PatientConsentView,
} from '../../../shared/legal/legal-api';
import {
  CONSENT_CHANNEL_LABELS,
  CONSENT_STATUS_LABELS,
  CONSENT_STATUS_TONES,
  CONSENT_TYPE_LABELS,
} from '../../../shared/legal/privacy-labels';
import { StatusBadge } from '../../../shared/ui/status-badge';
import {
  openAcceptCodeDialog,
  openConsentReasonDialog,
  PendingConsent,
} from './consent-dialogs';
import { ConsentHistoryEntry, PatientConsents, PatientPrivacyApi } from './patient-privacy-api';

/**
 * "Consentimientos" of the patient record. Since MEJ-16 only the patient gives or revokes them: the reception sends
 * the code to the patient's email ("Enviar código") and, at the desk, the patient types it ("Aceptar con el código");
 * the patient may also accept from the link of the email, and revokes from its portal. Only for a patient without
 * email the reception records the paper signature of the data consent and the revocation, each with its reason.
 * The record emits `changed` so the page reloads the patient (pending consent, portal account).
 */
@Component({
  selector: 'app-patient-consents-panel',
  imports: [DatePipe, MatButtonModule, MatIconModule, MatProgressBarModule, StatusBadge],
  template: `
    @if (consents.hasValue()) {
      @let data = consents.value();
      <ul class="consents" aria-label="Consentimientos del paciente">
        @for (consent of data.consents; track consent.type) {
          @let entry = latestOf(data.history, consent.type);
          <li class="consent">
            <div class="head">
              <span class="name">{{ typeLabels[consent.type] }}</span>
              <app-status-badge
                [label]="statusLabels[consent.status]"
                [tone]="statusTones[consent.status]"
              />
            </div>
            <p class="detail">
              @switch (consent.status) {
                @case ('PENDING') {
                  Sin aceptar.
                  @if (consent.type === 'DATA_PROCESSING') {
                    Sin este consentimiento el paciente no recibe atenciones nuevas ni acceso al
                    portal.
                  }
                }
                @case ('REVOKED') {
                  Revocado el {{ consent.revokedAt | date: 'dd/MM/yyyy, HH:mm' }} ({{
                    channelLabels[consent.revocationChannel!]
                  }}).
                  @if (entry?.revocationReason; as reason) {
                    Motivo: {{ reason }}
                  }
                }
                @default {
                  Versión {{ consent.textVersion }} · {{ channelLabels[consent.channel!] }} ·
                  {{ consent.grantedAt | date: 'dd/MM/yyyy, HH:mm' }}.
                  @if (consent.status === 'PREVIOUS_VERSION') {
                    Hay una versión nueva del texto ({{ consent.currentTextVersion }}).
                  }
                }
              }
            </p>
            @if (consent.status !== 'PENDING' && consent.status !== 'REVOKED') {
              @if (entry?.representativeLabel; as representative) {
                <p class="detail">Otorgado por su representante: {{ representative }}.</p>
              }
              @if (entry?.exceptionReason; as reason) {
                <p class="detail">Firma física sin correo. Motivo: {{ reason }}</p>
              }
            }
            @if (!blocked() && !hasEmail()) {
              <div class="actions">
                @if (consent.type === 'DATA_PROCESSING' && consent.status !== 'CURRENT') {
                  <button
                    mat-stroked-button
                    type="button"
                    [disabled]="busy() || !textOf(consent.type)"
                    (click)="signOnPaper(consent)"
                  >
                    <mat-icon aria-hidden="true">draw</mat-icon>
                    Registrar firma física
                  </button>
                }
                @if (consent.status === 'CURRENT' || consent.status === 'PREVIOUS_VERSION') {
                  <button mat-button type="button" [disabled]="busy()" (click)="revoke(consent)">
                    Revocar
                  </button>
                }
              </div>
            }
          </li>
        }
      </ul>

      @if (!blocked()) {
        @if (hasEmail()) {
          <div class="code" aria-label="Código de consentimiento">
            <p class="note">
              El paciente acepta sus consentimientos con su correo: en el mostrador con el código,
              o desde el enlace del correo. Los revoca desde su portal.
            </p>
            @if (data.openRequest; as sent) {
              <p class="sent" role="status">
                <mat-icon aria-hidden="true">mark_email_read</mat-icon>
                <span>
                  @if (sent.codeUsed) {
                    El paciente ya aceptó con el código. El enlace del correo sigue vigente hasta el
                    {{ sent.linkExpiresAt | date: 'dd/MM/yyyy, HH:mm' }} para que cree su acceso al
                    portal.
                  } @else {
                    Código enviado el {{ sent.sentAt | date: 'dd/MM/yyyy, HH:mm' }}: vence a las
                    {{ sent.codeExpiresAt | date: 'HH:mm' }} ({{ attemptsLabel(sent.attemptsLeft) }}).
                    El enlace del correo vence el
                    {{ sent.linkExpiresAt | date: 'dd/MM/yyyy, HH:mm' }}.
                  }
                </span>
              </p>
            }
            @if (pendingOf(data).length > 0) {
              <div class="actions">
                @if (data.openRequest && !data.openRequest.codeUsed) {
                  <button
                    mat-flat-button
                    type="button"
                    [disabled]="busy() || !textsReady()"
                    (click)="acceptWithCode(data)"
                  >
                    <mat-icon aria-hidden="true">pin</mat-icon>
                    Aceptar con el código
                  </button>
                }
                <button mat-stroked-button type="button" [disabled]="busy()" (click)="sendCode()">
                  <mat-icon aria-hidden="true">forward_to_inbox</mat-icon>
                  {{ data.openRequest ? 'Reenviar código' : 'Enviar código' }}
                </button>
              </div>
            }
          </div>
        } @else {
          <p class="note">
            El paciente no tiene correo: la recepción registra la firma física del consentimiento y
            su revocación, con un motivo.
          </p>
        }
      }
    } @else if (consents.error()) {
      <p class="error" role="alert">No se pudieron cargar los consentimientos.</p>
      <button mat-stroked-button type="button" (click)="consents.reload()">Reintentar</button>
    } @else {
      <mat-progress-bar mode="indeterminate" aria-label="Cargando consentimientos" />
    }
  `,
  styles: `
    @use 'breakpoints' as bp;

    .consents {
      display: grid;
      gap: var(--re-space-3);
      margin: 0;
      padding: 0;
      list-style: none;
    }
    // TEC-18: the consents side by side from the expanded window class; each keeps its status and buttons in view
    @include bp.from(expanded) {
      .consents {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }
    .consent {
      padding: var(--re-space-3) var(--re-space-4);
      border: 1px solid var(--re-gray-200);
      border-radius: var(--re-radius-md);
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: var(--re-space-2);
    }
    .name {
      font-weight: 700;
      color: var(--re-navy);
    }
    .detail {
      margin: var(--re-space-2) 0 0;
      color: var(--re-text-muted);
      font-size: 0.9rem;
      overflow-wrap: anywhere;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-2);
      margin-top: var(--re-space-2);
    }
    .code {
      margin-top: var(--re-space-4);
    }
    .note {
      margin: var(--re-space-3) 0 0;
      color: var(--re-text-muted);
      font-size: 0.9rem;
    }
    .sent {
      display: flex;
      align-items: flex-start;
      gap: var(--re-space-2);
      margin: var(--re-space-2) 0 0;
      font-size: 0.9rem;
      overflow-wrap: anywhere;
    }
    .sent mat-icon {
      flex: none;
      color: var(--re-text-teal);
    }
    .error {
      color: var(--re-danger);
    }
  `,
})
export class PatientConsentsPanel {
  private readonly api = inject(PatientPrivacyApi);
  private readonly appointments = inject(AppointmentApi);
  private readonly legal = inject(LegalApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  readonly patientId = input.required<number>();
  readonly patientName = input.required<string>();
  /** A blocked patient (accepted erasure) gets no new consent. */
  readonly blocked = input(false);
  /** MEJ-16: with email the patient gives and revokes; without it, the reception records them with a reason. */
  readonly hasEmail = input(true);
  /** A consent changed: the page reloads the patient (pending consent, portal account). */
  readonly changed = output<void>();

  protected readonly typeLabels = CONSENT_TYPE_LABELS;
  protected readonly statusLabels = CONSENT_STATUS_LABELS;
  protected readonly statusTones = CONSENT_STATUS_TONES;
  protected readonly channelLabels = CONSENT_CHANNEL_LABELS;
  protected readonly busy = signal(false);

  protected readonly consents = rxResource({
    params: () => this.patientId(),
    stream: ({ params }) => this.api.consents(params),
  });
  private readonly texts = rxResource({ stream: () => this.legal.consentTexts() });
  private readonly textsByKey = computed(
    () =>
      new Map((this.texts.hasValue() ? this.texts.value() : []).map((text) => [text.key, text])),
  );
  protected readonly textsReady = computed(() => this.textsByKey().size > 0);

  protected textOf(type: ConsentType) {
    return this.textsByKey().get(CONSENT_TEXT_KEYS[type]);
  }

  /** The newest entry of the history of a type: its reasons and its representative. */
  protected latestOf(history: ConsentHistoryEntry[], type: ConsentType): ConsentHistoryEntry | null {
    return (
      history
        .filter((entry) => entry.type === type)
        .sort((a, b) => b.grantedAt.localeCompare(a.grantedAt))[0] ?? null
    );
  }

  /** The consents the code can still accept: not current, with their text in force. */
  protected pendingOf(data: PatientConsents): PendingConsent[] {
    return data.consents
      .filter((consent) => consent.status !== 'CURRENT')
      .flatMap((consent) => {
        const text = this.textOf(consent.type);
        return text ? [{ type: consent.type, text }] : [];
      });
  }

  protected attemptsLabel(left: number): string {
    return left === 1 ? 'le queda 1 intento' : `le quedan ${left} intentos`;
  }

  protected sendCode(): void {
    if (this.busy()) {
      return;
    }
    this.run(this.api.sendCode(this.patientId())).subscribe({
      next: (data) => this.done(data, 'Enviamos el código al correo del paciente.'),
      error: (error: unknown) => this.fail(error),
    });
  }

  protected acceptWithCode(data: PatientConsents): void {
    if (this.busy()) {
      return;
    }
    openAcceptCodeDialog(this.dialog, {
      patientId: this.patientId(),
      patientName: this.patientName(),
      pending: this.pendingOf(data),
    }).subscribe((accepted) => {
      if (accepted) {
        this.done(accepted, 'Consentimiento aceptado por el paciente.');
      } else {
        // A wrong code used an attempt: show the attempts left
        this.consents.reload();
      }
    });
  }

  protected signOnPaper(consent: PatientConsentView): void {
    const text = this.textOf(consent.type);
    if (!text || this.busy()) {
      return;
    }
    openConsentReasonDialog(this.dialog, {
      title: 'Registrar firma física',
      message: `${this.patientName()} no tiene correo: registre por qué firma en papel (por ejemplo, no usa correo electrónico).`,
      confirmLabel: 'Registrar firma',
      text,
    })
      .pipe(
        filter((reason): reason is string => !!reason),
        switchMap((reason) =>
          this.run(this.api.signOnPaper(this.patientId(), text.version, reason)),
        ),
      )
      .subscribe({
        next: (data) => this.done(data, 'Firma física registrada.'),
        error: (error: unknown) => this.fail(error),
      });
  }

  protected revoke(consent: PatientConsentView): void {
    if (this.busy()) {
      return;
    }
    const dataProcessing = consent.type === 'DATA_PROCESSING';
    // TEC-17: revoking DATA_PROCESSING cancels the patient's appointments that have not started
    const appointments: Observable<number | null> = dataProcessing
      ? this.appointments
          .cancellationPreview({ patientId: this.patientId() })
          .pipe(catchError(() => of(null)))
      : of(0);
    appointments
      .pipe(
        switchMap((count) =>
          openConsentReasonDialog(this.dialog, {
            title: 'Revocar consentimiento',
            message: dataProcessing
              ? `Se revocará el consentimiento de ${this.patientName()} para el tratamiento de sus datos. Su acceso al portal se desactivará y no podrá recibir historias clínicas, tratamientos, sesiones ni citas nuevas; lo ya registrado se conserva.${revocationNotice(count)}`
              : `Se revocará el consentimiento de ${this.patientName()} para recibir comunicaciones por correo.`,
            confirmLabel: 'Revocar',
            danger: true,
          }),
        ),
        filter((reason): reason is string => !!reason),
        switchMap((reason) => this.run(this.api.revoke(this.patientId(), consent.type, reason))),
      )
      .subscribe({
        next: (data) => this.done(data, 'Consentimiento revocado.'),
        error: (error: unknown) => this.fail(error),
      });
  }

  private run(request: Observable<PatientConsents>): Observable<PatientConsents> {
    this.busy.set(true);
    return request.pipe(finalize(() => this.busy.set(false)));
  }

  private done(data: PatientConsents, message: string): void {
    this.consents.set(data);
    this.changed.emit();
    this.snackBar.open(message, 'Cerrar', { duration: 5000 });
  }

  private fail(error: unknown): void {
    this.snackBar.open(
      problemDetailMessage(error, 'No se pudo guardar el consentimiento. Intente nuevamente.'),
      'Cerrar',
      { duration: 6000 },
    );
  }
}

/** TEC-17: what the revocation does to the patient's appointments; null when the count could not be read. */
function revocationNotice(count: number | null): string {
  if (count === null) {
    return ' Sus citas agendadas que aún no empiezan se cancelarán.';
  }
  return count > 0 ? ` ${appointmentsToCancel(count)}` : '';
}
