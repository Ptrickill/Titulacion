import { Component, computed, inject, signal } from '@angular/core';
import { rxResource, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatStepperModule } from '@angular/material/stepper';
import { RouterLink } from '@angular/router';
import { EMPTY } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { CONSENT_TEXT_KEYS, LegalText } from '../../../shared/legal/legal-api';
import { LegalTextView } from '../../../shared/legal/legal-text-view';
import {
  PASSWORD_VALIDATORS,
  passwordRules,
  passwordsMatchValidator,
} from '../../../shared/validation/password';
import { takeLinkToken } from '../link-privacy';
import { ConsentLink, ConsentLinkApi, PortalAccess } from './consent-link-api';

/** The generic answer of the API to a token that does not work (the same for every reason). */
export const INVALID_CONSENT_LINK_MESSAGE =
  'El enlace no es válido o ya venció. Pida uno nuevo en la recepción de la clínica.';

/** MEJ-22 (D151): why step 3 offers no password, by the state of the portal access. */
export const PORTAL_ACCESS_NOTES: Record<
  Exclude<PortalAccess, 'CAN_CREATE' | 'CAN_ACTIVATE'>,
  string
> = {
  ALREADY_ACTIVE: 'Ya tiene acceso al portal del paciente: ingrese con su correo y su contraseña.',
  INACTIVE:
    'Su acceso al portal está desactivado. Pida a la recepción de la clínica que lo reactive.',
  EMAIL_TAKEN:
    'Otra cuenta ya usa este correo para el portal, así que no se puede crear un acceso con él. ' +
    'Puede aceptar sus consentimientos; para el portal, pida ayuda en la recepción de la clínica.',
};

/** How the page ended: the consents only, or with the portal access ready. */
type Outcome = 'consents' | 'portal';

/**
 * Public page of the consent link (MEJ-16, MEJ-22): /consentimiento, in Spanish because it appears in the email
 * (agreed exception to the English route rule). Three steps (D149): read the texts, mark the consents (none is
 * checked; the data consent is required to go on, the email communications are optional) and create the password of
 * the portal, or accept without it. Nothing is sent until the last click, so an email scanner that opens the link
 * does not spend it, and the consents and the account go in one request (D150). The token is protected like the
 * account links ({@link takeLinkToken}).
 */
@Component({
  selector: 'app-consent-link-page',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressSpinnerModule,
    MatStepperModule,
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
  protected readonly invalidLink = computed(
    () => this.token === null || this.link.error() !== undefined,
  );

  /** D149: neither consent is checked when the page opens. */
  protected readonly dataProcessing = signal(false);
  protected readonly emailCommunications = signal(false);
  protected readonly submitting = signal(false);
  protected readonly outcome = signal<Outcome | null>(null);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly invalidMessage = INVALID_CONSENT_LINK_MESSAGE;
  protected readonly hidePassword = signal(true);

  protected readonly passwordForm = inject(NonNullableFormBuilder).group(
    {
      password: ['', PASSWORD_VALIDATORS],
      passwordConfirmation: ['', Validators.required],
    },
    { validators: passwordsMatchValidator },
  );
  private readonly passwordValue = toSignal(this.passwordForm.valueChanges, {
    initialValue: this.passwordForm.value,
  });
  protected readonly rules = computed(() =>
    passwordRules(
      this.passwordValue().password ?? '',
      this.passwordValue().passwordConfirmation ?? '',
    ),
  );

  protected textOf(link: ConsentLink, type: keyof typeof CONSENT_TEXT_KEYS): LegalText | null {
    return link.texts.find((text) => text.key === CONSENT_TEXT_KEYS[type]) ?? null;
  }

  /** Step 2 is complete when the data consent is in force or checked. */
  protected marked(link: ConsentLink): boolean {
    return link.dataProcessingCurrent || this.dataProcessing();
  }

  /** At least one checked consent that is not in force yet. */
  protected somethingToAccept(link: ConsentLink): boolean {
    return (
      (!link.dataProcessingCurrent && this.dataProcessing()) ||
      (!link.emailCommunicationsCurrent && this.emailCommunications())
    );
  }

  protected portalAvailable(link: ConsentLink): boolean {
    return link.portalAccess === 'CAN_CREATE' || link.portalAccess === 'CAN_ACTIVATE';
  }

  protected portalNote(link: ConsentLink): string | null {
    return this.portalAvailable(link)
      ? null
      : PORTAL_ACCESS_NOTES[link.portalAccess as keyof typeof PORTAL_ACCESS_NOTES];
  }

  /** The consents, and the password of the portal when {@code withPortal}; one request (D150). */
  protected accept(link: ConsentLink, withPortal: boolean): void {
    if (this.submitting() || this.token === null || !this.marked(link)) {
      return;
    }
    if (withPortal && this.passwordForm.invalid) {
      this.passwordForm.markAllAsTouched();
      return;
    }
    if (!withPortal && !this.somethingToAccept(link)) {
      return;
    }
    const { password, passwordConfirmation } = this.passwordForm.getRawValue();
    this.submitting.set(true);
    this.errorMessage.set(null);
    this.api
      .accept(this.token, {
        dataProcessingVersion:
          !link.dataProcessingCurrent && this.dataProcessing()
            ? (this.textOf(link, 'DATA_PROCESSING')?.version ?? null)
            : null,
        emailCommunicationsVersion:
          !link.emailCommunicationsCurrent && this.emailCommunications()
            ? (this.textOf(link, 'EMAIL_COMMUNICATIONS')?.version ?? null)
            : null,
        password: withPortal ? password : null,
        passwordConfirmation: withPortal ? passwordConfirmation : null,
      })
      .subscribe({
        next: () => {
          this.submitting.set(false);
          this.outcome.set(withPortal ? 'portal' : 'consents');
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
