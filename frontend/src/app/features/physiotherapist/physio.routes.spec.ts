import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withRouterConfig } from '@angular/router';
import { PHYSIO_ROUTES } from './physio.routes';
import { RECORD_TABS } from './record/patient-record-context';

describe('PHYSIO_ROUTES (MEJ-10)', () => {
  let router: Router;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'physio', children: PHYSIO_ROUTES }], withRouterConfig({
          paramsInheritanceStrategy: 'always',
        })),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    router = TestBed.inject(Router);
  });

  it.each([
    ['/physio/schedule', '/physio/agenda'],
    ['/physio/clinical-records', '/physio/patients'],
    ['/physio/timeline', '/physio/patients'],
    ['/physio/patients/15/treatments/30', '/physio/patients/15/treatments/30/summary'],
  ])('takes the former address %s to %s', async (from, to) => {
    await router.navigateByUrl(from);
    expect(router.url).toBe(to);
  });

  it('shows no empty placeholder: the AI assistant arrives with HU-16', () => {
    const paths = PHYSIO_ROUTES.map((route) => route.path);
    expect(paths).not.toContain('ai-assistant');
    expect(PHYSIO_ROUTES.some((route) => route.component?.name === 'PlaceholderPage')).toBe(false);
  });

  it('has a child route of the patient record for every tab', () => {
    const record = PHYSIO_ROUTES.find(
      (route) => route.path === 'patients/:patientId/treatments/:treatmentId',
    )!;
    const children = record.children!.map((child) => child.path);
    for (const tab of RECORD_TABS) {
      expect(children).toContain(tab.path);
      for (const other of tab.also ?? []) {
        expect(children).toContain(other);
      }
    }
  });
});
