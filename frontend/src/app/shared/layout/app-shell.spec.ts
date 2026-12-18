import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { AuthService } from '../../core/auth/auth-service';
import { logInForTest } from '../../core/auth/auth-testing';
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
