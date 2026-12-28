import { Component, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { AiSummaryApi } from './ai-summary-api';

/**
 * "Datos que se enviarán al asistente" (HU-16, D99): exactly the text the server would send to the Claude API, so the
 * physiotherapist sees before generating that it carries only coded data. Reading it is audited by the server.
 */
@Component({
  selector: 'app-summary-input-dialog',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, MatProgressBarModule],
  template: `
    <h2 mat-dialog-title>Datos que se enviarán al asistente</h2>
    <mat-dialog-content>
      <p class="note">
        <mat-icon aria-hidden="true">shield</mat-icon>
        <span>
          Este es exactamente el texto que recibe el asistente. Solo lleva datos codificados: sin
          nombres, identificación, fechas, datos de contacto, aseguradora, textos libres ni
          archivos; la edad va por décadas. Al generar un resumen se envía a Anthropic, que procesa
          los datos por encargo de la clínica.
        </span>
      </p>
      @if (input.hasValue()) {
        <pre class="input" tabindex="0" aria-label="Texto que se enviará">{{
          input.value().text
        }}</pre>
      } @else if (input.error()) {
        <p class="error" role="alert">
          <mat-icon aria-hidden="true">error</mat-icon>
          <span>No se pudieron cargar los datos. Intente nuevamente.</span>
        </p>
      } @else {
        <mat-progress-bar mode="indeterminate" aria-label="Cargando los datos" />
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-flat-button type="button" mat-dialog-close>Cerrar</button>
    </mat-dialog-actions>
  `,
  styles: `
    .note {
      display: flex;
      gap: var(--re-space-2);
      align-items: flex-start;
      margin: 0 0 var(--re-space-3);
      /* Room above the icon: the dialog content scrolls and would clip it */
      padding-top: var(--re-space-1);
      color: var(--re-text-muted);
      font-size: 13px;

      mat-icon {
        flex: none;
        color: var(--re-text-teal);
      }
    }

    .input {
      /* Only the text scrolls, never the whole dialog content as well */
      max-height: 50vh;
      margin: 0;
      padding: var(--re-space-3);
      overflow: auto;
      color: var(--re-text);
      font-family: inherit;
      font-size: 13px;
      line-height: 1.55;
      white-space: pre-wrap;
      overflow-wrap: anywhere;
      background: var(--re-field);
      border-radius: var(--re-radius-sm);

      &:focus-visible {
        outline: 2px solid var(--re-teal);
        outline-offset: 2px;
      }

      @media (max-width: 599px) {
        max-height: 40vh;
      }
    }

    .error {
      display: flex;
      gap: var(--re-space-2);
      align-items: center;
      color: var(--re-danger);
    }
  `,
})
export class SummaryInputDialog {
  private readonly treatmentId = inject<number>(MAT_DIALOG_DATA);
  private readonly api = inject(AiSummaryApi);

  protected readonly input = rxResource({ stream: () => this.api.input(this.treatmentId) });
}

export function openSummaryInputDialog(dialog: MatDialog, treatmentId: number): void {
  dialog.open(SummaryInputDialog, {
    data: treatmentId,
    // Focus the title, not the text (it is focusable to scroll it with the keyboard): focusing the text scrolled the
    // dialog past the note about what is sent
    autoFocus: 'first-heading',
    width: '720px',
    maxWidth: 'calc(100vw - 32px)',
  });
}
