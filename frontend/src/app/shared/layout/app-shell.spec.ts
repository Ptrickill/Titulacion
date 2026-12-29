import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { AuthService, LOGIN_URL } from '../../core/auth/auth-service';
import { fakeLoginResponse, logInForTest } from '../../core/auth/auth-testing';
import { Role } from '../../core/auth/role';
import { AppShell } from './app-shell';
import { IdleSession } from '../../core/auth/idle-session';

describe('AppShell', () => {
  let fixture: ComponentFixture<AppShell>;
  let element: HTMLElement;

  async function renderAs(role: Role): Promise<void> {
    logInForTest(role);
    fixture = TestBed.createComponent(AppShell);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  const menuLabels = () =>
    Array.from(element.querySelectorAll('.nav-item span')).map((span) => span.textContent?.trim());

  beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
  });

  afterEach(() => fixture.destroy());

  it('shows the physiotherapist menu: the day, the agenda, the patients (MEJ-10) and the equipment (MEJ-12)', async () => {
    await renderAs('PHYSIOTHERAPIST');

    // "Asistente Clínico IA" arrives with HU-16: no entry opens an empty page
    expect(menuLabels()).toEqual(['Inicio', 'Mi Agenda', 'Mis Pacientes', 'Equipos']);
    expect(element.querySelector('.panel-label')?.textContent?.trim()).toBe(
      'Panel de especialistas',
    );
  });

  it('starts every new page at the top of the content area', async () => {
    await renderAs('PHYSIOTHERAPIST');
    const content = element.querySelector<HTMLElement>('mat-sidenav-content')!;
    // jsdom has no layout (scrollTop is always 0), so a plain property records what the shell sets
    Object.defineProperty(content, 'scrollTop', { value: 400, writable: true });

    await TestBed.inject(Router).navigateByUrl('/');
    await fixture.whenStable();

    expect(content.scrollTop).toBe(0);
  });

  it('shows the administrator, director and patient menus', async () => {
    await renderAs('ADMINISTRATOR');
    // MEJ-05: the reception registers patients; the director manages the staff
    expect(menuLabels()).toEqual([
      'Inicio',
      'Registro de Pacientes',
      'Agenda',
      'Equipos',
      'Auditoría',
    ]);
    fixture.destroy();

    await renderAs('OPERATIONS_DIRECTOR');
    expect(menuLabels()).toEqual([
      'Reportes Consolidados',
      'Gestión de Personal',
      'Horarios y asignaciones',
      'Equipos',
      'Eliminación de datos',
      'Auditoría',
    ]);
    fixture.destroy();

    await renderAs('PATIENT');
    expect(menuLabels()).toEqual(['Mi Tratamiento']);
  });

  it('shows user name, role and the date in Spanish in the header', async () => {
    await renderAs('OPERATIONS_DIRECTOR');

    expect(element.querySelector('.user-name')?.textContent).toBe('Usuario de prueba');
    expect(element.querySelector('.role-badge')?.textContent?.trim()).toBe('Dirección operativa');
    expect(element.querySelector('.avatar')?.textContent?.trim()).toBe('UD');
    expect(element.querySelector('.date time')?.textContent).toMatch(
      /^[a-záéíóúñ]+, \d{1,2} de [a-záéíóúñ]+ de \d{4}$/,
    );
  });

  it('warns before closing an idle session and keeps it with "Seguir conectado" (MEJ-06)', async () => {
    const warning = signal(false);
    const idle = {
      warning,
      secondsLeft: signal(95),
      start: vi.fn(),
      end: vi.fn(),
      stayConnected: vi.fn(),
    };
    TestBed.overrideProvider(IdleSession, { useValue: idle });
    await renderAs('PHYSIOTHERAPIST');
    expect(idle.start).toHaveBeenCalled();

    warning.set(true);
    await fixture.whenStable();
    const dialog = document.querySelector('app-idle-warning-dialog')!;
    expect(dialog.textContent).toContain('Su sesión está por cerrarse');
    expect(dialog.textContent).toContain('1:35');

    Array.from(dialog.querySelectorAll('button'))
      .find((button) => button.textContent?.includes('Seguir conectado'))!
      .click();
    // afterClosed emits once the closing animation ends
    await vi.waitFor(() => expect(idle.stayConnected).toHaveBeenCalled());
    expect(TestBed.inject(AuthService).isAuthenticated()).toBe(true);
  });

  const userButton = () => element.querySelector<HTMLButtonElement>('button.user')!;

  async function openUserMenu(): Promise<HTMLElement> {
    userButton().click();
    await fixture.whenStable();
    return document.querySelector<HTMLElement>('.mat-mdc-menu-panel')!;
  }

  it('opens the user menu from the user block of the header, with the name and the role (TEC-18)', async () => {
    await renderAs('PHYSIOTHERAPIST');

    const button = userButton();
    expect(button.getAttribute('aria-label')).toBe('Menú de Usuario de prueba');
    // matMenuTriggerFor sets the popup state of the button
    expect(button.getAttribute('aria-haspopup')).toBe('menu');
    expect(button.getAttribute('aria-expanded')).toBe('false');

    const menu = await openUserMenu();
    expect(button.getAttribute('aria-expanded')).toBe('true');
    expect(menu.querySelector('.user-menu-name')?.textContent?.trim()).toBe('Usuario de prueba');
    expect(menu.querySelector('.user-role')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Rol: Fisioterapeuta',
    );
    // MEJ-20: "Mis datos" before "Cerrar sesión"
    expect(
      Array.from(menu.querySelectorAll('[mat-menu-item]')).map((item) => item.textContent?.trim()),
    ).toEqual(['badgeMis datos', 'logoutCerrar sesión']);
    expect(menu.querySelector('a.my-data')?.getAttribute('href')).toBe('/physio/my-data');
  });

  it('links "Mis datos" to the area of each role (MEJ-20)', async () => {
    await renderAs('PATIENT');
    let menu = await openUserMenu();
    expect(menu.querySelector('a.my-data')?.getAttribute('href')).toBe('/patient/my-data');
    fixture.destroy();

    await renderAs('OPERATIONS_DIRECTOR');
    menu = await openUserMenu();
    expect(menu.querySelector('a.my-data')?.getAttribute('href')).toBe('/director/my-data');
  });

  describe('the review of the own personal data (MEJ-20)', () => {
    const personalData = (url: string, reviewPending: boolean) => {
      const http = TestBed.inject(HttpTestingController);
      http.expectOne(url).flush({ firstName: 'Rosa', lastName: 'Ortiz', reviewPending });
    };
    const reviewDialog = () => document.querySelector('app-personal-data-review-dialog');
    const dialogButton = (text: string) =>
      Array.from(reviewDialog()!.querySelectorAll('button')).find((button) =>
        button.textContent?.includes(text),
      )!;

    it('is offered once per login while it is pending; "Más tarde" only closes it', async () => {
      await renderAs('PATIENT');
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
      personalData('/api/portal/personal-data', true);
      await fixture.whenStable();

      expect(reviewDialog()?.textContent).toContain('Revise sus datos personales');
      expect(reviewDialog()?.textContent).toContain('su ocupación y su nivel de instrucción');
      expect(TestBed.inject(AuthService).personalDataReviewOffered()).toBe(true);
      dialogButton('Más tarde').click();
      await vi.waitFor(() => expect(reviewDialog()).toBeNull());
      expect(navigate).not.toHaveBeenCalled();

      // The same session does not ask again
      fixture.destroy();
      fixture = TestBed.createComponent(AppShell);
      await fixture.whenStable();
      TestBed.inject(HttpTestingController).expectNone('/api/portal/personal-data');
    });

    it('opens "Mis datos" with "Revisar mis datos"', async () => {
      await renderAs('PHYSIOTHERAPIST');
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
      personalData('/api/staff/me/personal-data', true);
      await fixture.whenStable();

      expect(reviewDialog()?.textContent).not.toContain('ocupación');
      dialogButton('Revisar mis datos').click();
      await vi.waitFor(() => expect(navigate).toHaveBeenCalledWith('/physio/my-data'));
    });

    it('is not offered when the data was reviewed and is complete', async () => {
      await renderAs('ADMINISTRATOR');
      personalData('/api/staff/me/personal-data', false);
      await fixture.whenStable();

      expect(reviewDialog()).toBeNull();
      expect(TestBed.inject(AuthService).personalDataReviewOffered()).toBe(true);
    });

    it('is offered again after a new login', async () => {
      await renderAs('PATIENT');
      personalData('/api/portal/personal-data', true);
      await fixture.whenStable();
      dialogButton('Más tarde').click();
      await vi.waitFor(() => expect(reviewDialog()).toBeNull());
      fixture.destroy();

      TestBed.inject(AuthService).logout();
      await renderAs('PATIENT');
      personalData('/api/portal/personal-data', true);
      await fixture.whenStable();
      expect(reviewDialog()).not.toBeNull();
    });
  });

  describe('the terms of the staff (MEJ-22, D160)', () => {
    const termsDialog = () => document.querySelector('app-staff-terms-dialog');
    const termsButton = (text: string) =>
      Array.from(termsDialog()!.querySelectorAll('button')).find((button) =>
        button.textContent?.includes(text),
      )!;

    async function renderWithPendingTerms(): Promise<HttpTestingController> {
      const http = TestBed.inject(HttpTestingController);
      TestBed.inject(AuthService)
        .login({ email: 'usuario@rehabelite.test', password: 'secret' })
        .subscribe();
      http
        .expectOne(LOGIN_URL)
        .flush({ ...fakeLoginResponse('PHYSIOTHERAPIST'), staffTermsPending: true });
      fixture = TestBed.createComponent(AppShell);
      element = fixture.nativeElement as HTMLElement;
      // The dialog's resource keeps the fixture unstable until its request is answered
      TestBed.tick();
      const terms = await vi.waitFor(() => {
        TestBed.tick();
        return http.expectOne('/api/legal/staff-terms');
      });
      terms.flush({
        version: '1.0',
        title: 'Condiciones de uso y confidencialidad del personal',
        content: '## Confidencialidad\n\nGuarde reserva.',
      });
      await fixture.whenStable();
      return http;
    }

    it('asks for them before the review of the own data and records the version accepted', async () => {
      const http = await renderWithPendingTerms();

      expect(termsDialog()?.textContent).toContain('Guarde reserva.');
      // The review of the own data waits for the terms
      http.expectNone('/api/staff/me/personal-data');
      expect(termsButton('Aceptar').disabled).toBe(true);

      termsDialog()!.querySelector<HTMLInputElement>('mat-checkbox input')!.click();
      await fixture.whenStable();
      termsButton('Aceptar').click();
      const accept = http.expectOne('/api/users/me/staff-terms');
      expect(accept.request.body).toEqual({ version: '1.0' });
      accept.flush(null);
      await vi.waitFor(() => expect(termsDialog()).toBeNull());

      expect(TestBed.inject(AuthService).staffTermsPending()).toBe(false);
      http.expectOne('/api/staff/me/personal-data').flush({ reviewPending: false });
    });

    it('closes the session with "Cerrar sesión"', async () => {
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      await renderWithPendingTerms();

      termsButton('Cerrar sesión').click();
      await vi.waitFor(() => expect(navigate).toHaveBeenCalledWith(['/login']));
      expect(TestBed.inject(AuthService).isAuthenticated()).toBe(false);
    });

    it('is not shown when the terms in force were accepted', async () => {
      await renderAs('PHYSIOTHERAPIST');

      TestBed.inject(HttpTestingController).expectNone('/api/legal/staff-terms');
      expect(termsDialog()).toBeNull();
    });
  });

  it('no longer has "Cerrar sesión" at the foot of the sidebar (TEC-18)', async () => {
    await renderAs('ADMINISTRATOR');

    expect(element.querySelector('.sidebar-footer')).toBeNull();
    expect(element.querySelector('mat-sidenav')?.textContent).not.toContain('Cerrar sesión');
  });

  it('logs out from the user menu and returns to /login', async () => {
    const idle = {
      warning: signal(false),
      secondsLeft: signal(0),
      start: vi.fn(),
      end: vi.fn(),
      stayConnected: vi.fn(),
    };
    TestBed.overrideProvider(IdleSession, { useValue: idle });
    await renderAs('PATIENT');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    const menu = await openUserMenu();
    menu.querySelector<HTMLButtonElement>('.logout')!.click();

    expect(idle.end).toHaveBeenCalled();
    expect(TestBed.inject(AuthService).isAuthenticated()).toBe(false);
    expect(navigate).toHaveBeenCalledWith(['/login']);
  });

  it('sets the width of the content area from the layout of the route (TEC-18)', async () => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'board', data: { layout: 'board' }, children: [] },
          { path: 'form', data: { layout: 'form' }, children: [] },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    await renderAs('PHYSIOTHERAPIST');
    const page = () => element.querySelector('main.page')!;
    expect(page().classList).toContain('layout-data');

    await TestBed.inject(Router).navigateByUrl('/board');
    await fixture.whenStable();
    expect(page().classList).toContain('layout-board');

    await TestBed.inject(Router).navigateByUrl('/form');
    await fixture.whenStable();
    expect(page().classList).toContain('layout-form');
    expect(page().classList).not.toContain('layout-board');
  });
});
