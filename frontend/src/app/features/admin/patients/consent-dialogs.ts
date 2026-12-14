import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { finalize, Observable } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { AllowedCharsDirective } from '../../../shared/forms/allowed-chars';
import { ConsentType, LegalText } from '../../../shared/legal/legal-api';
import { LegalTextView } from '../../../shared/legal/legal-text-view';
import { CONSENT_TYPE_LABELS } from '../../../shared/legal/privacy-labels';
import { PatientConsents, PatientPrivacyApi } from './patient-privacy-api';

const DIALOG_WIDTH = { width: '640px', maxWidth: 'calc(100vw - 32px)' };

/** The limits of the reason of a paper signature or a revocation (MEJ-16, the same as the API). */
export const REASON_MIN = 10;
export const REASON_MAX = 300;

/**
 * MEJ-16: the paper signature or the revocation of a patient without email. The reason is required (10 to 300
 * characters) and stays in the history and in the audit log; a signature also shows the text and asks to confirm it.
 */
export interface ConsentReasonData {
  title: string;
  message: string;
  confirmLabel: string;
  /** The text signed on paper; absent for a revocation. */
  text?: LegalText;
  danger?: boolean;
}

@Component({
  selector: 'app-consent-reason-dialog',
  imports: [
    MatDialogModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    LegalTextView,
  ],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <p class="message">{{ data.message }}</p>
      @if (data.text; as text) {
        <app-legal-text-view [text]="text" />
        <mat-checkbox class="statement" [formControl]="signed">
          El paciente leyó y firmó este texto (versión {{ text.version }}).
        </mat-checkbox>
      }
      <mat-form-field appearance="fill" class="reason" subscriptSizing="dynamic">
        <mat-label>Motivo</mat-label>
        <textarea
          matInput
          id="consent-reason"
          rows="3"
          [maxlength]="max"
          [formControl]="reason"
        ></textarea>
        <mat-hint align="end">{{ reason.value.length }}/{{ max }}</mat-hint>
        @if (reason.hasError('required') || reason.hasError('pattern')) {
          <mat-error>Escriba el motivo.</mat-error>
        } @else if (reason.hasError('minlength')) {
          <mat-error>El motivo debe tener entre {{ min }} y {{ max }} caracteres.</mat-error>
        }
      </mat-form-field>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" mat-dialog-close>Cancelar</button>
      <button
        mat-flat-button
        type="button"
        [class.danger]="data.danger"
        [disabled]="!!data.text && !signed.value"
        (click)="save()"
      >
        {{ data.confirmLabel }}
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    .message {
      margin: 0 0 var(--re-space-3);
    }
    .statement {
      display: block;
      margin: var(--re-space-3) 0;
    }
    .reason {
      width: 100%;
      padding-top: var(--re-space-2);
    }
    .danger {
      --mat-button-filled-container-color: var(--re-danger);
      --mat-button-filled-label-text-color: #ffffff;
    }
  `,
})
export class ConsentReasonDialog {
  private readonly ref = inject<MatDialogRef<ConsentReasonDialog, string>>(MatDialogRef);
  protected readonly data = inject<ConsentReasonData>(MAT_DIALOG_DATA);
  protected readonly min = REASON_MIN;
  protected readonly max = REASON_MAX;
  private readonly fb = inject(NonNullableFormBuilder);
  protected readonly signed = this.fb.control(false);
  protected readonly reason = this.fb.control('', [
    Validators.required,
    Validators.pattern(/\S/),
    Validators.minLength(REASON_MIN),
    Validators.maxLength(REASON_MAX),
  ]);

  protected save(): void {
    if (this.reason.invalid || (this.data.text && !this.signed.value)) {
      this.reason.markAsTouched();
      return;
    }
    this.ref.close(this.reason.value.trim());
  }
}

export function openConsentReasonDialog(
  dialog: MatDialog,
  data: ConsentReasonData,
): Observable<string | undefined> {
  return dialog
    .open<ConsentReasonDialog, ConsentReasonData, string>(ConsentReasonDialog, {
      ...DIALOG_WIDTH,
      data,
    })
    .afterClosed();
}

/** A consent the patient can accept with the code: its text in force. */
export interface PendingConsent {
  type: ConsentType;
  text: LegalText;
}

export interface AcceptCodeData {
  patientId: number;
  patientName: string;
  pending: PendingConsent[];
}

/**
 * MEJ-16: at the desk, the patient reads the texts, chooses the consents and types the code it received by email.
 * The dialog sends it itself: a wrong code keeps it open with the API message (the attempts left), and it closes
 * with the consents once accepted.
 */
@Component({
  selector: 'app-accept-code-dialog',
  imports: [
    MatDialogModule,
    MatButtonModule,
    MatCheckboxModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    AllowedCharsDirective,
    LegalTextView,
  ],
  template: `
    <h2 mat-dialog-title>Aceptar con el código</h2>
    <mat-dialog-content>
      <p class="message">
        {{ data.patientName }} lee los textos, elige qué acepta y escribe el código de 6 dígitos que
        recibió en su correo.
      </p>
      <div class="choices">
        @for (consent of data.pending; track consent.type) {
          <div class="choice">
            <mat-checkbox
              [checked]="chosen().has(consent.type)"
              (change)="toggle(consent.type, $event.checked)"
            >
              {{ typeLabels[consent.type] }} (versión {{ consent.text.version }})
            </mat-checkbox>
            <mat-expansion-panel class="text">
              <mat-expansion-panel-header>
                <mat-panel-title>Leer el texto</mat-panel-title>
              </mat-expansion-panel-header>
              <app-legal-text-view [text]="consent.text" />
            </mat-expansion-panel>
          </div>
        }
      </div>
      <mat-form-field appearance="fill" class="code" subscriptSizing="dynamic">
        <mat-label>Código del correo</mat-label>
        <input
          matInput
          id="consent-code"
          inputmode="numeric"
          autocomplete="one-time-code"
          maxlength="6"
          appAllowedChars="digits"
          [formControl]="code"
          (keydown.enter)="accept()"
        />
        @if (code.invalid) {
          <mat-error>Escriba los 6 dígitos del código.</mat-error>
        }
      </mat-form-field>
      @if (error(); as message) {
        <p class="error" role="alert">{{ message }}</p>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" mat-dialog-close>Cancelar</button>
      <button
        mat-flat-button
        type="button"
        [disabled]="busy() || chosen().size === 0"
        (click)="accept()"
      >
        Aceptar consentimientos
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    .message {
      margin: 0 0 var(--re-space-3);
    }
    .choices {
      display: grid;
      gap: var(--re-space-3);
      margin-bottom: var(--re-space-4);
    }
    .text {
      margin-top: var(--re-space-1);
    }
    .code {
      width: 100%;
      max-width: var(--re-field-short);
    }
    .error {
      margin: var(--re-space-2) 0 0;
      color: var(--re-danger);
    }
  `,
})
export class AcceptCodeDialog {
  private readonly api = inject(PatientPrivacyApi);
  private readonly ref = inject<MatDialogRef<AcceptCodeDialog, PatientConsents>>(MatDialogRef);
  protected readonly data = inject<AcceptCodeData>(MAT_DIALOG_DATA);
  protected readonly typeLabels = CONSENT_TYPE_LABELS;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  /** The data processing consent is chosen by default; the email communications are opt-in. */
  protected readonly chosen = signal(
    new Set<ConsentType>(
      this.data.pending.filter((c) => c.type === 'DATA_PROCESSING').map((c) => c.type),
    ),
  );
  protected readonly code = inject(NonNullableFormBuilder).control('', [
    Validators.required,
    Validators.pattern(/^\d{6}$/),
  ]);

  protected toggle(type: ConsentType, checked: boolean): void {
    const next = new Set(this.chosen());
    if (checked) {
      next.add(type);
    } else {
      next.delete(type);
    }
    this.chosen.set(next);
  }

  protected accept(): void {
    if (this.busy() || this.chosen().size === 0) {
      return;
    }
    if (this.code.invalid) {
      this.code.markAsTouched();
      return;
    }
    const versionOf = (type: ConsentType) =>
      this.chosen().has(type)
        ? (this.data.pending.find((c) => c.type === type)?.text.version ?? null)
        : null;
    this.busy.set(true);
    this.error.set(null);
    this.api
      .acceptWithCode(
        this.data.patientId,
        this.code.value,
        versionOf('DATA_PROCESSING'),
        versionOf('EMAIL_COMMUNICATIONS'),
      )
      .pipe(finalize(() => this.busy.set(false)))
      .subscribe({
        next: (consents) => this.ref.close(consents),
        error: (error: unknown) =>
          this.error.set(
            problemDetailMessage(error, 'No se pudo aceptar el código. Intente nuevamente.'),
          ),
      });
  }
}

export function openAcceptCodeDialog(
  dialog: MatDialog,
  data: AcceptCodeData,
): Observable<PatientConsents | undefined> {
  return dialog
    .open<AcceptCodeDialog, AcceptCodeData, PatientConsents>(AcceptCodeDialog, {
      ...DIALOG_WIDTH,
      data,
    })
    .afterClosed();
}
