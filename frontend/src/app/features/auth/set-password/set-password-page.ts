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
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import {
  PASSWORD_VALIDATORS,
  passwordRules,
  passwordsMatchValidator,
} from '../../../shared/validation/password';
import { LegalText, STAFF_TERMS_KEY } from '../../../shared/legal/legal-api';
import { LegalTextView } from '../../../shared/legal/legal-text-view';
import { AccountApi, ActivationLookup, SetPasswordRequest } from '../account-api';
import { takeLinkToken } from '../link-privacy';

/** Which emailed link the page serves: set in the route data. */
export type SetPasswordMode = 'activate' | 'reset';

/** Same wording as the API for a link that is unknown, used, replaced or expired. */
export const INVALID_LINK_MESSAGE = 'El enlace no es válido o ya venció. Solicite uno nuevo.';

interface ModeTexts {
  title: string;
  intro: string;
  submit: string;
  done: string;
  /** What to do when the link no longer works. */
  invalidHelp: string;
}

const TEXTS: Record<SetPasswordMode, ModeTexts> = {
  activate: {
    title: 'Active su cuenta',
    intro: 'Defina la contraseña con la que ingresará a Rehab Elite.',
    submit: 'Activar cuenta',
    done:
      'Su cuenta está activa. Ya puede iniciar sesión con su correo y la contraseña que acaba de definir. ' +
      'Al ingresar, revise sus datos de contacto.',
    invalidHelp: 'Pida al administrador de la clínica que le reenvíe la invitación.',
  },
  reset: {
    title: 'Restablezca su contraseña',
    intro: 'Defina una contraseña nueva para su cuenta de Rehab Elite.',
    submit: 'Guardar contraseña',
    done: 'Su contraseña se restableció y las sesiones abiertas se cerraron. Ingrese con la contraseña nueva.',
    invalidHelp: 'Puede solicitar un enlace nuevo; vence una hora después de enviado.',
  },
};

/**
 * Public pages of the emailed links (MEJ-01): /activar-cuenta sets the first password of a pending account and
 * /restablecer-contrasena sets a new one. The token is read once, removed from the address bar and kept only in
 * memory; while the page is open no request sends a Referer (see {@link takeLinkToken}). MEJ-22 (D159): before the
 * password, a staff account reads and accepts the terms of use and confidentiality in force, without spending the link.
 */
@Component({
  selector: 'app-set-password-page',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
    MatCheckboxModule,
    MatExpansionModule,
    MatIconModule,
    MatProgressSpinnerModule,
    LegalTextView,
  ],
  templateUrl: './set-password-page.html',
  styleUrl: './set-password-page.scss',
})
export class SetPasswordPage {
  private readonly api = inject(AccountApi);

  /** Only in memory: never in the URL, the history or the storage. */
  private readonly token = takeLinkToken();

  protected readonly mode: SetPasswordMode =
    inject(ActivatedRoute).snapshot.data['mode'] === 'reset' ? 'reset' : 'activate';
  protected readonly texts = TEXTS[this.mode];

  protected readonly form = inject(NonNullableFormBuilder).group(
    {
      password: ['', PASSWORD_VALIDATORS],
      passwordConfirmation: ['', Validators.required],
    },
    { validators: passwordsMatchValidator },
  );

  private readonly value = toSignal(this.form.valueChanges, { initialValue: this.form.value });
  protected readonly rules = computed(() =>
    passwordRules(this.value().password ?? '', this.value().passwordConfirmation ?? ''),
  );

  /** MEJ-22: what the activation link asks for (the terms of the staff), read before the password. */
  protected readonly lookup = rxResource<ActivationLookup, string | undefined>({
    // undefined keeps the resource idle: the reset, or an activation without a token, reads nothing
    params: () => (this.mode === 'activate' ? (this.token ?? undefined) : undefined),
    stream: ({ params }) => this.api.activationLookup(params),
  });
  /** The terms of the staff as a legal text, or null for a patient or while loading. */
  protected readonly staffTerms = computed<LegalText | null>(() => {
    const terms = this.lookup.hasValue() ? this.lookup.value().staffTerms : null;
    return terms ? { ...terms, key: STAFF_TERMS_KEY } : null;
  });
  protected readonly termsAccepted = signal(false);
  /** The activation waits for its lookup; the reset needs none. */
  protected readonly ready = computed(() => this.mode === 'reset' || this.lookup.hasValue());

  protected readonly hidePassword = signal(true);
  protected readonly submitting = signal(false);
  protected readonly done = signal(false);
  /** The link cannot be used: missing token, or the API rejected it. */
  private readonly rejectedLink = signal(this.token === null);
  protected readonly invalidLink = computed(
    () => this.rejectedLink() || this.lookup.error() !== undefined,
  );
  protected readonly errorMessage = signal<string | null>(null);

  protected submit(): void {
    const terms = this.staffTerms();
    if (this.form.invalid || this.submitting() || this.token === null || !this.ready()) {
      this.form.markAllAsTouched();
      return;
    }
    if (terms && !this.termsAccepted()) {
      this.errorMessage.set(
        'Lea y acepte las condiciones de uso y confidencialidad para activar su cuenta.',
      );
      return;
    }
    this.submitting.set(true);
    this.errorMessage.set(null);

    const { password, passwordConfirmation } = this.form.getRawValue();
    const request: SetPasswordRequest = { token: this.token, password, passwordConfirmation };
    if (terms) {
      request.staffTermsVersion = terms.version;
    }
    const call: Observable<void> =
      this.mode === 'activate' ? this.api.activate(request) : this.api.resetPassword(request);
    call.subscribe({
      next: () => {
        this.submitting.set(false);
        this.done.set(true);
      },
      error: (error: unknown) => {
        this.submitting.set(false);
        const message = problemDetailMessage(
          error,
          'No se pudo guardar la contraseña. Intente nuevamente.',
        );
        if (message === INVALID_LINK_MESSAGE) {
          this.rejectedLink.set(true);
        } else {
          this.errorMessage.set(message);
        }
      },
    });
  }
}
