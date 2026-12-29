import { expect, type APIRequestContext } from '@playwright/test';
import { ACTIVATION_SUBJECT, CONSENT_SUBJECT, Mailbox, tokenOf } from './mailbox';
import { ADDRESS, letters, newPassword, newPerson, type Person } from './people';
import { quitoDate } from './quito';

/**
 * Prepares what a test needs but does not check, with the real API and the real emails: nothing is mocked nor written
 * into the database. What a test does check goes through the pages.
 */
export interface Account extends Person {
  password: string;
}

export interface StaffMember extends Account {
  staffId: number;
}

type StaffRole = 'ADMINISTRATOR' | 'PHYSIOTHERAPIST' | 'OPERATIONS_DIRECTOR';

export interface Patient extends Account {
  id: number;
}

export interface FreeSlot {
  date: string;
  start: string;
}

const WORK_DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];

export const PORTAL_INSTRUCTION = 'Aplicar calor local quince minutos por la noche.';

export class Clinic {
  readonly mail: Mailbox;
  private readonly tokens = new Map<string, Promise<string>>();
  private receptionist?: Promise<StaffMember>;

  constructor(private readonly request: APIRequestContext) {
    this.mail = new Mailbox(request);
  }

  /** The reception of this test: the one that signs in and the one that prepares the patients. */
  reception(): Promise<StaffMember> {
    this.receptionist ??= this.staff('ADMINISTRATOR');
    return this.receptionist;
  }

  direction(): Promise<StaffMember> {
    return this.staff('OPERATIONS_DIRECTOR');
  }

  /** A physiotherapist with a schedule from Monday to Saturday, the whole day of the clinic. */
  async physiotherapist(): Promise<StaffMember> {
    const account = await this.staff('PHYSIOTHERAPIST');
    await this.send('seed', 'put', `/api/staff/${account.staffId}/schedule`, {
      slots: WORK_DAYS.map((day) => ({ day, start: '07:00', end: '20:00' })),
    });
    return account;
  }

  /** Staff registered by the direction that activated the account, accepted the terms and reviewed its data. */
  private async staff(role: StaffRole): Promise<StaffMember> {
    const person = newPerson();
    const password = newPassword();
    const { id } = await this.send<{ id: number }>('seed', 'post', '/api/staff', {
      role,
      nationalId: person.nationalId,
      firstName: person.firstName,
      lastName: person.lastName,
      birthDate: '1990-05-14',
      sex: 'FEMALE',
      phone: person.phone,
      email: person.email,
      address: ADDRESS,
    });
    const token = tokenOf(await this.mail.receive(person.email, ACTIVATION_SUBJECT));
    const { staffTerms } = await this.open<{ staffTerms: { version: string } }>(
      '/api/auth/activation/lookup',
      { token },
    );
    await this.open('/api/auth/activate', {
      token,
      password,
      passwordConfirmation: password,
      staffTermsVersion: staffTerms.version,
    });
    const account = { ...person, password, staffId: id };
    await this.send(account, 'put', '/api/staff/me/personal-data', {
      phone: person.phone,
      email: person.email,
      address: ADDRESS,
    });
    return account;
  }

  /** A patient registered by the reception; the consent email is already in the mailbox. */
  async registeredPatient(): Promise<Person & { id: number }> {
    const person = newPerson();
    const { id } = await this.send<{ id: number }>(
      await this.reception(),
      'post',
      '/api/patients',
      {
        nationalId: person.nationalId,
        firstName: person.firstName,
        lastName: person.lastName,
        birthDate: '1985-03-20',
        sex: 'MALE',
        phone: person.phone,
        email: person.email,
        address: ADDRESS,
        occupation: 'TEACHER',
        educationLevel: 'Superior',
        hasHealthInsurance: false,
      },
    );
    return { ...person, id };
  }

  /** A patient who accepted the consent and created the access to the portal from the link of the email. */
  async patient(): Promise<Patient> {
    const person = await this.registeredPatient();
    const password = newPassword();
    const texts = await this.read<{ key: string; version: string }[]>('/api/legal/consents');
    await this.open('/api/consent-requests/acceptance', {
      token: tokenOf(await this.mail.receive(person.email, CONSENT_SUBJECT)),
      dataProcessingVersion: texts.find((text) => text.key === 'consent-data-processing')!.version,
      emailCommunicationsVersion: null,
      password,
      passwordConfirmation: password,
    });
    return { ...person, password };
  }

  /** A treatment in assessment with its pain map: only the diagnosis and the plan are missing. */
  async treatmentInAssessment(by: StaffMember, patient: { id: number }): Promise<number> {
    const record = await this.send<{ treatments: { id: number }[] }>(
      by,
      'post',
      `/api/patients/${patient.id}/clinical-record`,
      { treatment: { chiefComplaint: 'Dolor lumbar sintético al levantar peso' } },
    );
    const id = record.treatments[0].id;
    await this.send(by, 'put', `/api/treatments/${id}/initial-assessment/pain-map`, {
      zones: [{ zone: 'LUMBAR_SPINE', intensity: 7 }],
    });
    return id;
  }

  /** An active treatment: the plan completes the assessment. */
  async treatment(
    by: StaffMember,
    patient: { id: number },
    diagnosisCode = 'M54.5',
  ): Promise<number> {
    const id = await this.treatmentInAssessment(by, patient);
    await this.send(by, 'put', `/api/treatments/${id}/plan`, {
      diagnosisCode,
      severity: 'MODERATE',
      plannedSessions: 10,
      frequencyPerWeek: 2,
      icfItems: [],
      interventions: ['MANUAL_THERAPY'],
    });
    return id;
  }

  /** A completed session of today. */
  async session(
    by: StaffMember,
    treatmentId: number,
    painScore: number,
    sessionTime = '08:00',
  ): Promise<void> {
    await this.send(by, 'post', `/api/treatments/${treatmentId}/therapy-sessions`, {
      sessionDate: quitoDate(),
      sessionTime,
      sessionType: 'Terapia manual',
      clinicalObservations: 'Nota interna sintética.',
      patientInstructions: PORTAL_INSTRUCTION,
      painScore,
      progressStatus: 'IMPROVING',
      status: 'COMPLETED',
      painMap: [{ zone: 'LUMBAR_SPINE', intensity: painScore }],
      interventions: [{ intervention: 'MANUAL_THERAPY', durationMinutes: 20 }],
    });
  }

  /** The free times of the next two weeks: there are some on any day and at any time. */
  async freeSlots(staffId: number): Promise<FreeSlot[]> {
    const { slots } = await this.read<{ slots: FreeSlot[] }>(
      `/api/appointments/free-slots?staffId=${staffId}&days=14`,
      await this.reception(),
    );
    return slots;
  }

  async appointment(staffId: number, patientId: number): Promise<FreeSlot> {
    const { date, start } = (await this.freeSlots(staffId)).at(-1)!;
    await this.send(await this.reception(), 'post', '/api/appointments', {
      patientId,
      staffId,
      date,
      start,
      type: 'FOLLOW_UP',
    });
    return { date, start };
  }

  /** An ultrasound of this test alone, so its reservations never meet those of another one. */
  async equipment(): Promise<{ name: string; code: string }> {
    const suffix = letters(8);
    const unit = { name: `Ultrasonido ${suffix}`, code: `US-${suffix.toUpperCase()}` };
    await this.send('seed', 'post', '/api/equipment/units', { ...unit, type: 'ULTRASOUND' });
    return unit;
  }

  /** What the server answers to a request that the pages do not even let make. */
  async answer(
    as: Account,
    method: 'post' | 'put' | 'patch',
    path: string,
    data: object,
  ): Promise<{ status: number; body: string }> {
    const response = await this.request[method](path, { data, headers: await this.bearer(as) });
    return { status: response.status(), body: await response.text() };
  }

  private async send<T>(
    as: 'seed' | Account,
    method: 'post' | 'put',
    path: string,
    data: object,
  ): Promise<T> {
    const response = await this.request[method](path, { data, headers: await this.bearer(as) });
    return this.bodyOf<T>(response, `${method.toUpperCase()} ${path}`);
  }

  /** The public endpoints of the links. */
  private async open<T>(path: string, data: object): Promise<T> {
    return this.bodyOf<T>(await this.request.post(path, { data }), `POST ${path}`);
  }

  private async read<T>(path: string, as?: Account): Promise<T> {
    const response = await this.request.get(path, { headers: as ? await this.bearer(as) : {} });
    return this.bodyOf<T>(response, `GET ${path}`);
  }

  private async bodyOf<T>(
    response: Awaited<ReturnType<APIRequestContext['get']>>,
    what: string,
  ): Promise<T> {
    const body = await response.text();
    expect(response.ok(), `${what} answered ${response.status()}: ${body}`).toBe(true);
    return (body ? JSON.parse(body) : undefined) as T;
  }

  private async bearer(as: 'seed' | Account): Promise<Record<string, string>> {
    const token = as === 'seed' ? process.env['E2E_DIRECTION_TOKEN'] : await this.tokenOf(as);
    return { Authorization: `Bearer ${token}` };
  }

  private tokenOf({ email, password }: Account): Promise<string> {
    let token = this.tokens.get(email);
    if (!token) {
      token = this.open<{ token: string }>('/api/auth/login', { email, password }).then(
        (session) => session.token,
      );
      this.tokens.set(email, token);
    }
    return token;
  }
}
