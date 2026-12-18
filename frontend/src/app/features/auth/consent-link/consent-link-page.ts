import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { RouterLink } from '@angular/router';
import { EMPTY } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { CONSENT_TEXT_KEYS, LegalText } from '../../../shared/legal/legal-api';
import { LegalTextView } from '../../../shared/legal/legal-text-view';
import { takeLinkToken } from '../link-privacy';
import { ConsentLink, ConsentLinkApi } from './consent-link-api';

/** The generic answer of the API to a token that does not work (the same for every reason). */
export const INVALID_CONSENT_LINK_MESSAGE =
  'El enlace no es válido o ya venció. Pida uno nuevo en la recepción de la clínica.';

/**
 * Public page of the consent link (MEJ-16): /consentimiento, in Spanish because it appears in the email (agreed
 * exception to the English route rule). The patient, or the legal representative of a patient under 15, reads the
 * texts in force and accepts them with a click; the data consent is checked by default, the email communications are
 * opt-in. Nothing is accepted when the page loads, so an email scanner that opens the link does not spend it. The
 * token is protected like the account links ({@link takeLinkToken}).
 */
@Component({
  selector: 'app-consent-link-page',
  imports: [
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatExpansionModule,
    MatIconModule,
    MatProgressSpinnerModule,
    LegalTextView,
  ],
  templateUrl: './consent-link-page.html',
  styleUrl: './consent-link-page.scss',
})
export class ConsentLinkPage {
  private readonly api = inject(ConsentLinkApi);

  /** Only in memory: never in the URL, the history or the storage. */
  private readonly token = takeLinkToken();

  protected readonly link = rxResource<ConsentLink, string | null>({
    params: () => this.token,
    stream: ({ params }) => (params ? this.api.lookup(params) : EMPTY),
  });
  protected readonly invalidLink = computed(() => this.token === null || this.link.error() !== undefined);

  protected readonly dataProcessing = signal(true);
  protected readonly emailCommunications = signal(false);
  protected readonly submitting = signal(false);
  protected readonly done = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly invalidMessage = INVALID_CONSENT_LINK_MESSAGE;

  protected textOf(link: ConsentLink, type: keyof typeof CONSENT_TEXT_KEYS): LegalText | null {
    return link.texts.find((text) => text.key === CONSENT_TEXT_KEYS[type]) ?? null;
  }

  /** What can still be accepted: at least one checked consent that is not current. */
  protected canAccept(link: ConsentLink): boolean {
    return (
      (!link.dataProcessingCurrent && this.dataProcessing()) ||
      (!link.emailCommunicationsCurrent && this.emailCommunications())
    );
  }

  protected accept(link: ConsentLink): void {
    if (this.submitting() || this.token === null || !this.canAccept(link)) {
      return;
    }
    const dataVersion =
      !link.dataProcessingCurrent && this.dataProcessing()
        ? (this.textOf(link, 'DATA_PROCESSING')?.version ?? null)
        : null;
    const emailVersion =
      !link.emailCommunicationsCurrent && this.emailCommunications()
        ? (this.textOf(link, 'EMAIL_COMMUNICATIONS')?.version ?? null)
        : null;
    this.submitting.set(true);
    this.errorMessage.set(null);
    this.api.accept(this.token, dataVersion, emailVersion).subscribe({
      next: () => {
        this.submitting.set(false);
        this.done.set(true);
      },
      error: (error: unknown) => {
        this.submitting.set(false);
        this.errorMessage.set(
          problemDetailMessage(error, 'No se pudo registrar su aceptación. Intente nuevamente.'),
        );
      },
    });
  }
}
