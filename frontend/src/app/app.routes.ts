import { inject, isDevMode } from '@angular/core';
import { RedirectFunction, Routes } from '@angular/router';
import { authGuard, roleGuard } from './core/auth/auth-guard';
import { AuthService } from './core/auth/auth-service';
import { ROLE_HOME } from './core/auth/role';
import { layout } from './shared/layout/page-layout';

/** Home panel of the logged-in user's role, or /login without a valid session. */
const toRoleHome: RedirectFunction = () => {
  const auth = inject(AuthService);
  return auth.hasValidSession() ? ROLE_HOME[auth.role()!] : '/login';
};

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: toRoleHome },
  {
    path: 'login',
    title: 'Iniciar sesión | Rehab Elite',
    loadComponent: () => import('./features/auth/login/login').then((m) => m.Login),
  },
  // MEJ-01: public pages of the emailed account links. Their paths are in Spanish because they appear in the
  // emails (agreed exception to the English route rule, see CLAUDE.md)
  {
    path: 'activar-cuenta',
    title: 'Activar cuenta | Rehab Elite',
    data: { mode: 'activate' },
    loadComponent: () =>
      import('./features/auth/set-password/set-password-page').then((m) => m.SetPasswordPage),
  },
  {
    path: 'restablecer-contrasena',
    title: 'Restablecer contraseña | Rehab Elite',
    data: { mode: 'reset' },
    loadComponent: () =>
      import('./features/auth/set-password/set-password-page').then((m) => m.SetPasswordPage),
  },
  // MEJ-02: link to confirm the new email of an account; Spanish for the same reason as the MEJ-01 links
  {
    path: 'confirmar-correo',
    title: 'Confirmar correo | Rehab Elite',
    loadComponent: () =>
      import('./features/auth/confirm-email/confirm-email-page').then((m) => m.ConfirmEmailPage),
  },
  // MEJ-16: the emailed consent link, accepted by the patient or its legal representative; Spanish for the same
  // reason as the MEJ-01 links
  {
    path: 'consentimiento',
    title: 'Consentimiento | Rehab Elite',
    loadComponent: () =>
      import('./features/auth/consent-link/consent-link-page').then((m) => m.ConsentLinkPage),
  },
  // MEJ-06: the privacy notice in force, public (linked from the login page and the portal)
  {
    path: 'privacy-notice',
    title: 'Aviso de privacidad | Rehab Elite',
    loadComponent: () =>
      import('./features/legal/privacy-notice-page').then((m) => m.PrivacyNoticePage),
  },
  {
    path: 'olvide-contrasena',
    title: 'Recuperar contraseña | Rehab Elite',
    loadComponent: () =>
      import('./features/auth/forgot-password/forgot-password-page').then(
        (m) => m.ForgotPasswordPage,
      ),
  },
  {
    path: '',
    loadComponent: () => import('./shared/layout/app-shell').then((m) => m.AppShell),
    canActivate: [authGuard],
    children: [
      {
        path: 'physio',
        canActivate: [roleGuard('PHYSIOTHERAPIST')],
        loadChildren: () =>
          import('./features/physiotherapist/physio.routes').then((m) => m.PHYSIO_ROUTES),
      },
      {
        path: 'admin',
        canActivate: [roleGuard('ADMINISTRATOR')],
        loadChildren: () => import('./features/admin/admin.routes').then((m) => m.ADMIN_ROUTES),
      },
      {
        path: 'director',
        canActivate: [roleGuard('OPERATIONS_DIRECTOR')],
        loadChildren: () =>
          import('./features/director/director.routes').then((m) => m.DIRECTOR_ROUTES),
      },
      {
        path: 'patient',
        canActivate: [roleGuard('PATIENT')],
        loadChildren: () =>
          import('./features/patient/patient.routes').then((m) => m.PATIENT_ROUTES),
      },
      {
        // Shown when the API answers 403 (see authInterceptor)
        path: 'access-denied',
        title: 'Acceso denegado | Rehab Elite',
        data: layout('form'),
        loadComponent: () =>
          import('./shared/layout/access-denied-page').then((m) => m.AccessDeniedPage),
      },
      {
        // Development-only component gallery; not matched in production builds
        path: 'ui-kit',
        title: 'Catálogo de componentes | Rehab Elite',
        data: layout('data'),
        canMatch: [() => isDevMode()],
        loadComponent: () => import('./features/dev/ui-kit').then((m) => m.UiKit),
      },
    ],
  },
  // Unknown URLs go to the user's own panel (or to /login without a session)
  { path: '**', redirectTo: toRoleHome },
];
