import { HttpClient } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Observable } from 'rxjs';
import { problemDetailMessage } from '../../core/http/problem-detail';
import { LegalApi } from '../legal/legal-api';
import { LegalTextView } from '../legal/legal-text-view';

/** What the staff member chose: the terms were accepted, or the session must close. */
export type StaffTermsChoice = 'accepted' | 'logout';

/**
 * MEJ-22 (D160): the terms of use and confidentiality that a staff account already active has not accepted yet. It
 * cannot be dismissed with Escape or a click outside: the staff member accepts them or closes the session. Accepting
 * calls POST /api/users/me/staff-terms with the version shown.
 */
@Component({
  selector: 'app-staff-terms-dialog',
  imports: [
    MatDialogModule,
    MatButtonModule,
    MatCheckboxModule,
    MatIconModule,
    MatProgressSpinnerModule,
    LegalTextView,
  ],
  template: `
    <h2 mat-dialog-title class="title">
      <mat-icon aria-hidden="true">gavel</mat-icon>
      Condiciones de uso y confidencialidad
    </h2>
    <mat-dialog-content>
      <p class="intro">
        Para seguir usando el sistema, lea y acepte las condiciones de uso y confidencialidad del
        personal.
      </p>
      @if (terms.hasValue()) {
        @let text = terms.value();
        <div class="terms">
          <app-legal-text-view [text]="text" />
        </div>
        <mat-checkbox class="choice" [checked]="read()" (change)="read.set($event.checked)">
          Leí y acepto las condiciones de uso y confidencialidad (versión {{ text.version }}).
        </mat-checkbox>
      } @else if (terms.error()) {
        <p class="error" role="alert">
          No se pudieron cargar las condiciones. Cierre la sesión e intente de nuevo.
        </p>
      } @else {
        <mat-spinner diameter="28" aria-label="Cargando las condiciones" class="loading" />
      }
      @if (errorMessage(); as message) {
        <p class="error" role="alert">{{ message }}</p>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="ref.close('logout')">Cerrar sesión</button>
      <button
        mat-flat-button
        type="button"
        [disabled]="!read() || saving() || !terms.hasValue()"
        (click)="accept()"
      >
        Aceptar
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    .title {
      display: flex;
      align-items: center;
      gap: var(--re-space-2);
    }
    .intro {
      margin-top: 0;
    }
    .terms {
      max-height: 45vh;
      overflow-y: auto;
      padding: var(--re-space-3);
      border-radius: var(--re-radius-md);
      background: var(--re-field);
    }
    .choice {
      display: block;
      margin-top: var(--re-space-3);
    }
    .error {
      color: var(--re-danger);
    }
    .loading {
      margin: var(--re-space-4) auto;
    }
  `,
})
export class StaffTermsDialog {
  protected readonly ref = inject<MatDialogRef<StaffTermsDialog, StaffTermsChoice>>(MatDialogRef);
  private readonly legal = inject(LegalApi);
  private readonly http = inject(HttpClient);

  protected readonly terms = rxResource({ stream: () => this.legal.staffTerms() });
  protected readonly read = signal(false);
  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected accept(): void {
    if (!this.terms.hasValue() || !this.read() || this.saving()) {
      return;
    }
    this.saving.set(true);
    this.errorMessage.set(null);
    this.http
      .post<void>('/api/users/me/staff-terms', { version: this.terms.value().version })
      .subscribe({
        next: () => this.ref.close('accepted'),
        error: (error: unknown) => {
          this.saving.set(false);
          this.errorMessage.set(
            problemDetailMessage(error, 'No se pudo registrar su aceptación. Intente nuevamente.'),
          );
          this.terms.reload();
          this.read.set(false);
        },
      });
  }
}

/** Opens the terms of the staff; emits what the staff member chose. */
export function openStaffTermsDialog(dialog: MatDialog): Observable<StaffTermsChoice | undefined> {
  return dialog
    .open<StaffTermsDialog, void, StaffTermsChoice>(StaffTermsDialog, {
      disableClose: true,
      width: '720px',
      maxWidth: 'calc(100vw - 32px)',
      role: 'alertdialog',
      ariaLabel: 'Condiciones de uso y confidencialidad',
    })
    .afterClosed();
}
