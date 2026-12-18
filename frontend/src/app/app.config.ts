import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  ApplicationConfig,
  inject,
  LOCALE_ID,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { MatIconRegistry } from '@angular/material/icon';
import { provideRouter, withRouterConfig } from '@angular/router';
import { routes } from './app.routes';
import { authInterceptor } from './core/auth/auth-interceptor';
import { APP_LOCALE } from './core/locale';
import { provideEcDates } from './shared/forms/ec-date-adapter';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    { provide: LOCALE_ID, useValue: APP_LOCALE },
    // MEJ-10: the tabs of the patient record are child routes that read the patient and the treatment of their parent
    provideRouter(routes, withRouterConfig({ paramsInheritanceStrategy: 'always' })),
    // MEJ-03: date fields typed and shown as dd/mm/aaaa, strictly, with the es-EC calendar
    ...provideEcDates(),
    provideHttpClient(withInterceptors([authInterceptor])),
    // index.html loads the Material Symbols font instead of the legacy Material Icons
    provideAppInitializer(() => {
      inject(MatIconRegistry).setDefaultFontSetClass('material-symbols-outlined');
    }),
  ],
};
