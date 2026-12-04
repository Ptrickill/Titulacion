import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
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

  it('logs out and returns to /login', async () => {
    await renderAs('PATIENT');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    element.querySelector<HTMLButtonElement>('.logout')!.click();

    expect(TestBed.inject(AuthService).isAuthenticated()).toBe(false);
    expect(navigate).toHaveBeenCalledWith(['/login']);
  });
});
