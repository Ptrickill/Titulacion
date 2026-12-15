import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { Observable } from 'rxjs';

export interface PersonalDataReviewData {
  /** The patient also completes its occupation and education level. */
  patient: boolean;
}

/**
 * MEJ-20: offered after login while the own personal data was never reviewed or something is missing. "Más tarde"
 * closes it (it is offered again at the next login) and never blocks the system; "Revisar mis datos" opens "Mis datos".
 * Closes with true to review now.
 */
@Component({
  selector: 'app-personal-data-review-dialog',
  imports: [MatDialogModule, MatButtonModule, MatIconModule],
  template: `
    <h2 mat-dialog-title>
      <mat-icon aria-hidden="true">badge</mat-icon>
      Revise sus datos personales
    </h2>
    <mat-dialog-content>
      <p>
        Ayúdenos a mantener sus datos al día: revise su teléfono, su correo y su dirección{{
          data.patient ? ', su ocupación y su nivel de instrucción' : ''
        }}. Le tomará un minuto.
      </p>
      <p class="note">
        Si elige "Más tarde", se lo recordaremos en su próximo ingreso. También puede hacerlo cuando
        quiera desde "Mis datos", en el menú de su usuario.
      </p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" [mat-dialog-close]="false">Más tarde</button>
      <button mat-flat-button type="button" [mat-dialog-close]="true" cdkFocusInitial>
        Revisar mis datos
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    h2 {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    h2 mat-icon {
      color: var(--re-text-teal);
    }
    p {
      margin: 0 0 12px;
      color: var(--re-text);
      line-height: 1.5;
    }
    .note {
      color: var(--re-text-muted);
      font-size: 13px;
    }
  `,
})
export class PersonalDataReviewDialog {
  protected readonly data = inject<PersonalDataReviewData>(MAT_DIALOG_DATA);
}

/** Opens the offer; emits true to review now, false or undefined for "Más tarde". */
export function openPersonalDataReviewDialog(
  dialog: MatDialog,
  data: PersonalDataReviewData,
): Observable<boolean | undefined> {
  return dialog
    .open<PersonalDataReviewDialog, PersonalDataReviewData, boolean>(PersonalDataReviewDialog, {
      data,
      width: '480px',
      maxWidth: 'calc(100vw - 32px)',
    })
    .afterClosed();
}
