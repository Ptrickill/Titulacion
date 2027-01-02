import { execFileSync } from 'node:child_process';
import type { APIRequestContext } from '@playwright/test';
import { Clinic, type Account, type Patient, type StaffMember } from '../../e2e/support/clinic';
import {
  ACTIVATION_SUBJECT,
  codeOf,
  CONSENT_SUBJECT,
  Mailbox,
  RESET_SUBJECT,
  tokenOf,
} from '../../e2e/support/mailbox';
import { ADDRESS, letters, nationalId, newPassword, newPerson } from '../../e2e/support/people';
import { quitoDate } from '../../e2e/support/quito';
import { MINIMAL_PDF } from './pdf';

/**
 * PRU-04 (RHE-64): what the analysis needs to reach the code of every operation and not only its validations: real ids,
 * dates and bodies. An operation that changes a state or uses something up has its own victim (an account, a patient, a
 * treatment, an appointment), so an attack on one never spoils another, and never the account that analyses.
 */
export type Role = 'ADMINISTRATOR' | 'PHYSIOTHERAPIST' | 'PATIENT' | 'OPERATIONS_DIRECTOR';
export const ROLES: Role[] = ['ADMINISTRATOR', 'PHYSIOTHERAPIST', 'PATIENT', 'OPERATIONS_DIRECTOR'];

type Method = 'get' | 'post' | 'put' | 'patch';

export interface Example {
  path?: Record<string, string | number>;
  query?: Record<string, string | number | boolean>;
  body?: object;
  /** The only multipart operation. */
  file?: { name: string; mimeType: string; buffer: Buffer };
}

/** By operation ("GET /api/patients/{id}"); a few differ with the role. */
export type Examples = Record<string, Example | ((role: Role | null) => Example)>;

export interface World {
  accounts: Record<Role, Account>;
  examples: Examples;
  /** Passwords, sessions and links: none may appear in a file of results. */
  secrets: string[];
  treatmentId: number;
  patientId: number;
  /** Another patient's treatment, for the portal. */
  foreignTreatmentId: number;
  staffId: number;
  newRecordPatientId: number;
  resetVictim: Account;
  pendingPatientId: number;
  /** The pages of the records that the requests with texts change. */
  changedPages: Partial<Record<Role, string[]>>;
}

const REASON = 'Motivo sintético del análisis de seguridad.';
const DATABASE = 'rehab-elite-zap-db-1';

/** Some days from now, never on a Sunday: the clinic is closed. */
function workingDay(days: number): string {
  const step = days < 0 ? -1 : 1;
  let value = days;
  while (new Date(`${quitoDate(value)}T12:00:00Z`).getUTCDay() === 0) {
    value += step;
  }
  return quitoDate(value);
}

function mondayOf(date: string): string {
  const day = new Date(`${date}T12:00:00Z`);
  const weekday = day.getUTCDay() || 7;
  return new Date(day.getTime() - (weekday - 1) * 86_400_000).toISOString().slice(0, 10);
}

export class WorldBuilder {
  readonly clinic: Clinic;
  private readonly mail: Mailbox;
  private readonly tokens = new Map<string, string>();

  constructor(private readonly request: APIRequestContext) {
    this.clinic = new Clinic(request);
    this.mail = new Mailbox(request);
  }

  async token({ email, password }: Pick<Account, 'email' | 'password'>): Promise<string> {
    let token = this.tokens.get(email);
    if (!token) {
      token = (
        await this.call<{ token: string }>(null, 'post', '/api/auth/login', { email, password })
      ).token;
      this.tokens.set(email, token);
    }
    return token;
  }

  async call<T = unknown>(
    as: Pick<Account, 'email' | 'password'> | null,
    method: Method,
    path: string,
    data?: object,
  ): Promise<T> {
    const response = await this.request[method](path, {
      data,
      headers: as ? { Authorization: `Bearer ${await this.token(as)}` } : {},
    });
    const body = await response.text();
    if (!response.ok()) {
      throw new Error(`${method.toUpperCase()} ${path} answered ${response.status()}: ${body}`);
    }
    return (/^[[{]/.test(body) ? JSON.parse(body) : undefined) as T;
  }

  async build(directorPassword: string): Promise<World> {
    const { clinic } = this;
    const first = { email: 'direccion@example.com', password: directorPassword };
    // Clinic registers its staff with this session
    process.env['E2E_DIRECTION_TOKEN'] = await this.token(first);

    const reception = await clinic.reception();
    const direction = await clinic.direction();
    const physio = await clinic.physiotherapist();
    const other = await clinic.physiotherapist();
    const texts = await this.call<{ key: string; version: string }[]>(
      null,
      'get',
      '/api/legal/consents',
    );
    const dataVersion = texts.find(({ key }) => key === 'consent-data-processing')!.version;
    const emailVersion = texts.find(({ key }) => key !== 'consent-data-processing')!.version;
    const { version: termsVersion } = await this.call<{ version: string }>(
      null,
      'get',
      '/api/legal/staff-terms',
    );

    // The patient of every reading, with a whole treatment
    const patient = await clinic.patient();
    const treatmentId = await clinic.treatment(physio, patient);
    for (const [index, pain] of [6, 5, 4].entries()) {
      await clinic.session(physio, treatmentId, pain, `0${7 + index}:15`);
    }
    const sessions = await this.call<{ content: { id: number }[] }>(
      physio,
      'get',
      `/api/treatments/${treatmentId}/therapy-sessions`,
    );
    const treated = async (): Promise<{ patient: Patient; treatmentId: number }> => {
      const person = await clinic.patient();
      return { patient: person, treatmentId: await clinic.treatment(physio, person) };
    };
    const withSession = async () => {
      const result = await treated();
      await clinic.session(physio, result.treatmentId, 5);
      return result;
    };

    const personalData = (person: Partial<Patient>, more: object = {}) => ({
      identificationType: 'NATIONAL_ID',
      nationalId: person.nationalId,
      admissionDate: quitoDate(),
      firstName: person.firstName,
      lastName: person.lastName,
      birthDate: '1985-03-20',
      sex: 'MALE',
      phone: person.phone,
      email: person.email,
      address: ADDRESS,
      occupation: 'OTHER',
      occupationOther: 'Artesano',
      educationLevel: 'Superior',
      hasHealthInsurance: true,
      healthInsurer: 'CONFIAMED',
      ethnicSelfIdentification: 'Mestiza',
      religion: 'Ninguna',
      ...more,
    });
    // With an insurer that has a form
    await this.call(reception, 'put', `/api/patients/${patient.id}`, personalData(patient));
    const edited = await clinic.registeredPatient();

    // --- Clinical victims
    const summarized = await withSession();
    const discarded = await withSession();
    const toSummarize = await withSession();
    interface Summary {
      id: number;
      sections: { key: string; text: string }[];
    }
    const summaryOf = (id: number) =>
      this.call<Summary>(physio, 'post', `/api/treatments/${id}/ai-summaries`);
    const summary = await summaryOf(summarized.treatmentId);
    const summaryToDiscard = await summaryOf(discarded.treatmentId);
    const reassigned = await treated();
    const reassignedByDirection = await treated();
    const changed = await treated();
    const abandoned = await treated();
    await this.call(physio, 'patch', `/api/treatments/${abandoned.treatmentId}/status`, {
      newStatus: 'ABANDONED',
      reason: REASON,
    });
    const abandonedRecord = await this.call<{ clinicalRecord: { id: number } }>(
      physio,
      'get',
      `/api/patients/${abandoned.patient.id}/clinical-record`,
    );
    const withoutRecord = await clinic.patient();
    const goal = await this.call<{ id: number }>(
      physio,
      'post',
      `/api/treatments/${treatmentId}/goals`,
      {
        term: 'SHORT',
        template: 'REDUCE_PAIN',
        metric: 'PAIN_SCORE',
        targetValue: 3,
        targetWeeks: 4,
      },
    );
    const exam = { type: 'XRAY', examDate: quitoDate(), treatmentId, zoneCode: 'LUMBAR_SPINE' };
    const examBody = { ...exam, findings: 'Sin hallazgos de importancia (dato sintético).' };
    const examsPath = `/api/patients/${patient.id}/clinical-record/exams`;
    const readExam = await this.call<{ id: number }>(physio, 'post', examsPath, examBody);
    const attachedExam = await this.call<{ id: number }>(physio, 'post', examsPath, examBody);
    const pdf = { name: 'informe.pdf', mimeType: 'application/pdf', buffer: MINIMAL_PDF };
    const fileId = await this.upload(physio, `${examsPath}/${readExam.id}/files`, pdf);

    // --- Agenda and equipment
    const day = workingDay(3);
    const book = (person: { id: number }, start: string, date = day, staff = physio) =>
      this.call<{ id: number }>(reception, 'post', '/api/appointments', {
        patientId: person.id,
        staffId: staff.staffId,
        date,
        start,
        type: 'FOLLOW_UP',
      });
    const ownAppointment = await book(patient, '08:00');
    const appointmentToMove = await book(changed.patient, '09:00');
    const appointmentToCancel = await book(reassigned.patient, '10:00');
    const past = await book(summarized.patient, '11:00');
    this.sql(
      `UPDATE appointments SET appointment_date = '${workingDay(-1)}' WHERE id = ${Number(past.id)};`,
    );
    const unit = (type: string) =>
      this.call<{ id: number }>(direction, 'post', '/api/equipment/units', {
        name: `Equipo ${letters(6)}`,
        code: `EQ-${letters(8).toUpperCase()}`,
        type,
      });
    const reservedUnit = await unit('ULTRASOUND');
    const freeUnit = await unit('LASER');
    const editedUnit = await unit('ELECTROTHERAPY');
    const reservation = await this.call<{ id: number }>(
      physio,
      'post',
      `/api/physio/appointments/${ownAppointment.id}/equipment-reservations`,
      { unitId: reservedUnit.id, start: '08:00', end: '08:20', contraindicationsConfirmed: false },
    );
    const block = await this.maintenance(direction, editedUnit.id, workingDay(5));

    // --- Consents, requests of the data subject and accounts
    const pending = await clinic.registeredPatient();
    const atTheDesk = await clinic.registeredPatient();
    const code = codeOf(await this.mail.receive(atTheDesk.email, CONSENT_SUBJECT));
    const linked = await clinic.registeredPatient();
    const linkToken = tokenOf(await this.mail.receive(linked.email, CONSENT_SUBJECT));
    const withoutPortal = async () => {
      const person = await clinic.registeredPatient();
      await this.call(null, 'post', '/api/consent-requests/acceptance', {
        token: tokenOf(await this.mail.receive(person.email, CONSENT_SUBJECT)),
        dataProcessingVersion: dataVersion,
        emailCommunicationsVersion: null,
      });
      return person;
    };
    const toInvite = await withoutPortal();
    const invited = await withoutPortal();
    await this.call(reception, 'post', `/api/patients/${invited.id}/portal-account`);
    const withoutEmail = async () => {
      const person = newPerson();
      const { id } = await this.call<{ id: number }>(
        reception,
        'post',
        '/api/patients',
        personalData(person, { email: null }),
      );
      return { ...person, id };
    };
    const toSign = await withoutEmail();
    const signed = await withoutEmail();
    await this.call(reception, 'post', `/api/patients/${signed.id}/consents/physical-signature`, {
      version: dataVersion,
      reason: REASON,
    });
    const requestOf = (person: { id: number }, type: string) =>
      this.call<{ id: number }>(reception, 'post', `/api/patients/${person.id}/data-requests`, {
        type,
        receivedOn: quitoDate(),
      });
    const access = await requestOf(edited, 'ACCESS');
    const erased = await clinic.registeredPatient();
    const erasure = await requestOf(erased, 'ERASURE');
    const kept = await clinic.registeredPatient();
    const refusedErasure = await requestOf(kept, 'ERASURE');
    const deactivated = await clinic.patient();
    const accountOf = async (person: { id: number }) =>
      (
        await this.call<{ portalAccount: { userId: number } }>(
          reception,
          'get',
          `/api/patients/${person.id}`,
        )
      ).portalAccount.userId;
    const deactivatedAccount = await accountOf(deactivated);
    const invitedAccount = await accountOf(invited);

    const staffData = (person: Partial<Account>) => ({
      nationalId: person.nationalId,
      firstName: person.firstName,
      lastName: person.lastName,
      birthDate: '1990-05-14',
      sex: 'FEMALE',
      phone: person.phone,
      email: person.email,
      address: ADDRESS,
    });
    const pendingStaff = async () => {
      const person = newPerson();
      const record = await this.call<{ id: number; account: { userId: number } }>(
        direction,
        'post',
        '/api/staff',
        { role: 'PHYSIOTHERAPIST', ...staffData(person) },
      );
      const token = tokenOf(await this.mail.receive(person.email, ACTIVATION_SUBJECT));
      return { ...person, ...record, token };
    };
    const toActivate = await pendingStaff();
    const toResend = await pendingStaff();
    const toLookUp = await pendingStaff();
    const staffToDeactivate = await pendingStaff();
    const editedStaff = await pendingStaff();
    const scheduled = await pendingStaff();

    const loginVictim = await clinic.patient();
    const resetVictim = await clinic.patient();
    await this.call(null, 'post', '/api/auth/forgot-password', { email: resetVictim.email });
    const resetToken = tokenOf(await this.mail.receive(resetVictim.email, RESET_SUBJECT));
    const moving = await clinic.patient();
    const newEmail = `${letters(12)}@example.com`;
    await this.call(moving, 'put', '/api/portal/personal-data', {
      ...this.ownData(moving),
      email: newEmail,
      currentPassword: moving.password,
      occupation: 'TEACHER',
      educationLevel: 'Superior',
    });
    const emailToken = tokenOf(
      await this.mail.receive(newEmail, 'Confirme su nuevo correo de Rehab Elite'),
    );
    const password = newPassword();
    const registered = newPerson();
    const registeredStaff = newPerson();

    const accounts: Record<Role, Account> = {
      ADMINISTRATOR: reception,
      PHYSIOTHERAPIST: physio,
      PATIENT: patient,
      OPERATIONS_DIRECTOR: direction,
    };
    const period = { from: quitoDate(-30), to: quitoDate() };
    const page = { page: 0, size: 10 };
    const ofTreatment = { path: { treatmentId } };
    const ofPatient = { path: { patientId: patient.id } };
    const session = {
      sessionDate: quitoDate(),
      sessionTime: '12:15',
      sessionType: 'Terapia manual',
      activitiesPerformed: 'Movilización suave (dato sintético).',
      clinicalObservations: 'Nota interna sintética.',
      patientInstructions: 'Calor local quince minutos.',
      painScore: 4,
      progressStatus: 'IMPROVING',
      status: 'COMPLETED',
      painMap: [
        {
          zone: 'LUMBAR_SPINE',
          intensity: 4,
          types: ['DULL'],
          pattern: 'INTERMITTENT',
          depth: 'DEEP',
          radiatesTo: 'BUTTOCK_RIGHT',
        },
      ],
      comparedToPrevious: 'BETTER',
      tolerance: 'GOOD',
      measurements: [{ kind: 'ROM', code: 'TRUNK_FLEXION', side: 'NONE', value: 50 }],
      interventions: [
        {
          intervention: 'ULTRASOUND',
          durationMinutes: 15,
          equipmentUnitId: reservedUnit.id,
          materials: ['ELASTIC_BAND'],
        },
      ],
      homeExercises: [{ exercise: 'PELVIC_TILT', sets: 3, repetitions: 10, timesPerDay: 2 }],
    };
    const examination = {
      assessedOn: quitoDate(),
      rom: [{ movement: 'TRUNK_FLEXION', side: 'NONE', activeDegrees: 45, passiveDegrees: 50 }],
      strength: [{ muscleGroup: 'TRUNK_FLEXORS', side: 'NONE', grade: 3 }],
      scales: [{ scale: 'OSWESTRY', scoredOn: quitoDate(), score: 42 }],
    };
    const anyGoal = {
      term: 'LONG',
      template: 'IMPROVE_RANGE_OF_MOTION',
      metric: 'ROM_DEGREES',
      metricReference: 'TRUNK_FLEXION',
      targetValue: 60,
      targetWeeks: 8,
    };
    const report = { status: 'ACTIVE', physiotherapistId: 0, ...period };
    report.physiotherapistId = (
      await this.call<{ id: number }[]>(physio, 'get', '/api/physio/physiotherapists')
    )[0].id;
    const otherAccount = (
      await this.call<{ account: { userId: number } }>(
        direction,
        'get',
        `/api/staff/${other.staffId}`,
      )
    ).account.userId;

    const examples: Examples = {
      // Public
      'POST /api/auth/login': {
        body: { email: loginVictim.email, password: loginVictim.password },
      },
      'POST /api/auth/activation/lookup': { body: { token: toLookUp.token } },
      'POST /api/auth/activate': {
        body: {
          token: toActivate.token,
          password,
          passwordConfirmation: password,
          staffTermsVersion: termsVersion,
        },
      },
      'POST /api/auth/forgot-password': { body: { email: loginVictim.email } },
      'POST /api/auth/reset-password': {
        body: { token: resetToken, password, passwordConfirmation: password },
      },
      'POST /api/auth/confirm-email': { body: { token: emailToken } },
      'POST /api/consent-requests/lookup': { body: { token: linkToken } },
      'POST /api/consent-requests/acceptance': {
        body: {
          token: linkToken,
          dataProcessingVersion: dataVersion,
          emailCommunicationsVersion: emailVersion,
          password,
          passwordConfirmation: password,
        },
      },
      'GET /api/legal/consents': {},
      'GET /api/legal/privacy-notice': {},
      'GET /api/legal/staff-terms': {},
      'GET /api/catalogs/locations': {},

      // Accounts and own data
      'PATCH /api/users/{id}/status': (role) => ({
        path: {
          id:
            role === 'OPERATIONS_DIRECTOR' ? staffToDeactivate.account.userId : deactivatedAccount,
        },
        body: { active: false },
      }),
      'POST /api/users/{id}/resend-invitation': (role) => ({
        path: {
          id: role === 'OPERATIONS_DIRECTOR' ? toResend.account.userId : invitedAccount,
        },
      }),
      'POST /api/users/me/staff-terms': { body: { version: termsVersion } },
      'GET /api/staff/me/personal-data': {},
      'PUT /api/staff/me/personal-data': (role) => {
        const own = accounts[role && role !== 'PATIENT' ? role : 'PHYSIOTHERAPIST'];
        return { body: { ...this.ownData(own), currentPassword: own.password } };
      },

      // Patients
      'GET /api/patients': { query: { q: patient.lastName.split(' ')[0], ...page } },
      'POST /api/patients': { body: personalData(registered) },
      'GET /api/patients/{id}': { path: { id: patient.id } },
      'PUT /api/patients/{id}': { path: { id: edited.id }, body: personalData(edited) },
      'POST /api/patients/{id}/portal-account': { path: { id: toInvite.id } },
      'GET /api/patients/{patientId}/consents': ofPatient,
      'POST /api/patients/{patientId}/consents/code': { path: { patientId: pending.id } },
      'POST /api/patients/{patientId}/consents/code-acceptance': {
        path: { patientId: atTheDesk.id },
        body: {
          code,
          dataProcessingVersion: dataVersion,
          emailCommunicationsVersion: emailVersion,
        },
      },
      'POST /api/patients/{patientId}/consents/physical-signature': {
        path: { patientId: toSign.id },
        body: { version: dataVersion, reason: REASON },
      },
      'POST /api/patients/{patientId}/consents/{type}/revocation': {
        path: { patientId: signed.id, type: 'DATA_PROCESSING' },
        body: { reason: REASON },
      },
      'GET /api/patients/{patientId}/data-export.json': ofPatient,
      'GET /api/patients/{patientId}/data-export.pdf': ofPatient,
      'GET /api/patients/{patientId}/data-requests': { path: { patientId: edited.id } },
      'POST /api/patients/{patientId}/data-requests': {
        path: { patientId: edited.id },
        body: { type: 'RECTIFICATION', receivedOn: quitoDate() },
      },
      'PATCH /api/patients/{patientId}/data-requests/{requestId}': {
        path: { patientId: edited.id, requestId: access.id },
        body: { status: 'IN_PROGRESS', response: REASON },
      },
      'GET /api/people': {
        query: { q: patient.lastName.split(' ')[0], accountStatus: 'ACTIVE', ...page },
      },
      'GET /api/people/stats': {},
      'GET /api/people/matches': {
        query: {
          nationalId: nationalId(),
          email: 'nadie@example.com',
          passportCountry: 'COL',
          passportNumber: 'ZZ9999999',
        },
      },

      // Agenda
      'GET /api/appointments/agenda': {
        query: { weekStart: mondayOf(day), staffId: physio.staffId, includeSystemCancelled: true },
      },
      'GET /api/appointments/cancellation-preview': (role): Example =>
        role === 'OPERATIONS_DIRECTOR'
          ? { query: { staffId: physio.staffId } }
          : { query: { patientId: patient.id } },
      'GET /api/appointments/free-slots': { query: { staffId: physio.staffId, days: 14 } },
      'GET /api/appointments/suggested-specialist': {
        query: { patientId: patient.id, type: 'FOLLOW_UP' },
      },
      'POST /api/appointments': {
        body: {
          patientId: patient.id,
          staffId: other.staffId,
          date: workingDay(4),
          start: '08:00',
          type: 'FOLLOW_UP',
        },
      },
      'POST /api/appointments/series': {
        body: {
          patientId: summarized.patient.id,
          staffId: other.staffId,
          days: [1, 3],
          start: '15:00',
          count: 2,
          from: workingDay(8),
        },
      },
      'PUT /api/appointments/{id}': {
        path: { id: appointmentToMove.id },
        body: { staffId: other.staffId, date: workingDay(6), start: '16:00', type: 'FOLLOW_UP' },
      },
      'PATCH /api/appointments/{id}/status': (role) =>
        role === 'PHYSIOTHERAPIST'
          ? { path: { id: past.id }, body: { status: 'ATTENDED' } }
          : { path: { id: appointmentToCancel.id }, body: { status: 'CANCELLED' } },

      // Clinical record
      'GET /api/patients/{patientId}/clinical-record': ofPatient,
      'POST /api/patients/{patientId}/clinical-record': {
        path: { patientId: withoutRecord.id },
        body: {
          treatment: {
            chiefComplaint: 'Dolor lumbar sintético',
            referringPhysician: 'Sin médico remitente',
          },
        },
      },
      'PUT /api/patients/{patientId}/clinical-record': {
        ...ofPatient,
        body: {
          habits: 'Dato sintético',
          physicalActivity: 'Dato sintético',
          allergies: 'Dato sintético',
          currentMedication: 'Dato sintético',
          personalHistory: 'Dato sintético',
          surgicalHistory: 'Dato sintético',
          familyHistory: 'Dato sintético',
        },
      },
      'PUT /api/patients/{patientId}/clinical-record/background': {
        ...ofPatient,
        body: {
          physicalActivity: 'OCCASIONAL',
          smoking: 'NEVER',
          sleepQuality: 'FAIR',
          workDemand: 'LIGHT',
          hasAllergies: true,
          allergyDetails: 'Penicilina (dato sintético)',
          pacemaker: false,
          pregnancy: false,
          metalImplants: false,
          activeCancer: false,
          impairedSensation: false,
          anticoagulation: false,
          deepVeinThrombosis: false,
          epilepsy: false,
          note: 'Nota sintética',
          conditions: [{ kind: 'PERSONAL', condition: 'OTHER', otherText: 'Dato sintético' }],
          surgeries: [{ description: 'Dato sintético', year: 2015 }],
          medications: [{ name: 'Dato sintético', dosage: '50 mg' }],
        },
      },
      'GET /api/patients/{patientId}/clinical-record/exams': ofPatient,
      'POST /api/patients/{patientId}/clinical-record/exams': { ...ofPatient, body: examBody },
      'PUT /api/patients/{patientId}/clinical-record/exams/{examId}': {
        path: { patientId: patient.id, examId: readExam.id },
        body: { ...examBody, findings: 'Hallazgos corregidos (dato sintético).' },
      },
      'POST /api/patients/{patientId}/clinical-record/exams/{examId}/files': {
        path: { patientId: patient.id, examId: attachedExam.id },
        file: pdf,
      },
      'GET /api/patients/{patientId}/clinical-record/exams/{examId}/files/{fileId}': {
        path: { patientId: patient.id, examId: readExam.id, fileId },
        query: { disposition: 'inline' },
      },
      'GET /api/patients/{patientId}/clinical-record/export.json': ofPatient,
      'GET /api/patients/{patientId}/clinical-record/export.pdf': ofPatient,
      'GET /api/patients/{patientId}/clinical-record/reimbursement-form': ofPatient,
      'POST /api/clinical-records/{clinicalRecordId}/treatments': {
        path: { clinicalRecordId: abandonedRecord.clinicalRecord.id },
        body: { chiefComplaint: 'Dolor cervical sintético', referringPhysician: 'Sin remitente' },
      },

      // Treatments
      'GET /api/treatments/{treatmentId}': ofTreatment,
      'GET /api/treatments/{treatmentId}/history': ofTreatment,
      'GET /api/treatments/{treatmentId}/assessment': ofTreatment,
      'GET /api/treatments/{treatmentId}/assessments/comparison': ofTreatment,
      'GET /api/treatments/{treatmentId}/body-chart': ofTreatment,
      'GET /api/treatments/{treatmentId}/timeline': { ...ofTreatment, query: period },
      'PUT /api/treatments/{treatmentId}/anamnesis': {
        ...ofTreatment,
        body: {
          chiefComplaint: 'Dolor lumbar sintético',
          onsetValue: 3,
          onsetUnit: 'WEEKS',
          mechanism: 'OTHER',
          mechanismOther: 'Dato sintético',
          course: 'SAME',
          irritability: 'MEDIUM',
          factors: [{ factor: 'OTHER_AGGRAVATING', otherText: 'Dato sintético' }],
          expectations: 'Volver a trabajar (dato sintético)',
        },
      },
      'PUT /api/treatments/{treatmentId}/flags': {
        ...ofTreatment,
        body: { flags: [{ flag: 'FEVER', positive: false }] },
      },
      'PUT /api/treatments/{treatmentId}/initial-assessment': {
        ...ofTreatment,
        body: {
          ...examination,
          findings: ['TENDERNESS'],
          postureNote: 'Dato sintético',
          palpationNote: 'Dato sintético',
          specialTests: [{ test: 'LASEGUE', side: 'RIGHT', result: 'NEGATIVE' }],
        },
      },
      'PUT /api/treatments/{treatmentId}/initial-assessment/pain-map': {
        ...ofTreatment,
        body: { zones: session.painMap },
      },
      'PUT /api/treatments/{treatmentId}/plan': {
        ...ofTreatment,
        body: {
          diagnosisCode: 'M54.5',
          severity: 'MODERATE',
          plannedSessions: 10,
          frequencyPerWeek: 2,
          icfItems: ['b280'],
          icfNote: 'Dato sintético',
          interventions: ['ULTRASOUND'],
          reassessmentEvery: 6,
        },
      },
      'POST /api/treatments/{treatmentId}/goals': { ...ofTreatment, body: anyGoal },
      'PUT /api/treatments/{treatmentId}/goals/{goalId}': {
        path: { treatmentId, goalId: goal.id },
        body: { ...anyGoal, status: 'IN_PROGRESS' },
      },
      'POST /api/treatments/{treatmentId}/procedure-consents': {
        ...ofTreatment,
        body: { intervention: 'DRY_NEEDLING', consentedOn: quitoDate() },
      },
      'POST /api/treatments/{treatmentId}/reassessments': {
        ...ofTreatment,
        body: { ...examination, achievedGoalIds: [] },
      },
      'PUT /api/treatments/{treatmentId}/responsible': {
        path: { treatmentId: reassigned.treatmentId },
        body: { physiotherapistId: otherAccount },
      },
      'PATCH /api/treatments/{treatmentId}/status': {
        path: { treatmentId: changed.treatmentId },
        body: { newStatus: 'ABANDONED', reason: REASON },
      },
      'GET /api/treatments/{treatmentId}/therapy-sessions': { ...ofTreatment, query: page },
      'POST /api/treatments/{treatmentId}/therapy-sessions': { ...ofTreatment, body: session },
      'GET /api/therapy-sessions/{sessionId}': { path: { sessionId: sessions.content[0].id } },
      'GET /api/therapy-sessions/{sessionId}/versions': {
        path: { sessionId: sessions.content[0].id },
      },
      'PUT /api/therapy-sessions/{sessionId}': {
        path: { sessionId: sessions.content[1].id },
        body: session,
      },
      'GET /api/treatments/{treatmentId}/ai-summaries': {
        path: { treatmentId: summarized.treatmentId },
      },
      'GET /api/treatments/{treatmentId}/ai-summaries/input': ofTreatment,
      'POST /api/treatments/{treatmentId}/ai-summaries': {
        path: { treatmentId: toSummarize.treatmentId },
      },
      'POST /api/ai-summaries/{id}/approve': {
        path: { id: summary.id },
        body: { sections: summary.sections.map(({ key, text }) => ({ key, text })) },
      },
      'POST /api/ai-summaries/{id}/discard': {
        path: { id: summaryToDiscard.id },
        body: { reason: 'OUTDATED' },
      },
      'GET /api/icd10-diagnoses': { query: { q: 'lumbago' } },
      'GET /api/clinical-catalogs': {},

      // The physiotherapist
      'GET /api/physio/home': {},
      'GET /api/physio/schedule': {},
      'GET /api/physio/physiotherapists': {},
      'GET /api/physio/patients': {
        query: { q: patient.lastName.split(' ')[0], assignedToMe: false, ...page },
      },
      'GET /api/physio/appointments': { query: { weekStart: mondayOf(day) } },
      'GET /api/physio/equipment-units': {},
      'GET /api/physio/equipment-reservations': { query: { weekStart: mondayOf(day) } },
      'GET /api/physio/appointments/{appointmentId}/equipment-options': {
        path: { appointmentId: ownAppointment.id },
        query: { start: '08:20', end: '08:40' },
      },
      'GET /api/physio/appointments/{appointmentId}/equipment-reservations': {
        path: { appointmentId: ownAppointment.id },
      },
      'POST /api/physio/appointments/{appointmentId}/equipment-reservations': {
        path: { appointmentId: ownAppointment.id },
        body: {
          unitId: freeUnit.id,
          start: '08:20',
          end: '08:40',
          contraindicationsConfirmed: true,
        },
      },
      'POST /api/physio/equipment-reservations/{reservationId}/release': {
        path: { reservationId: reservation.id },
      },

      // The portal
      'GET /api/portal/appointments': {},
      'GET /api/portal/consents': {},
      'POST /api/portal/consents': {
        body: { type: 'EMAIL_COMMUNICATIONS', version: emailVersion },
      },
      // Never DATA_PROCESSING: it ends the session of the account (access.spec.ts tries it)
      'POST /api/portal/consents/{type}/revocation': { path: { type: 'EMAIL_COMMUNICATIONS' } },
      'GET /api/portal/personal-data': {},
      'PUT /api/portal/personal-data': {
        body: {
          ...this.ownData(patient),
          currentPassword: patient.password,
          occupation: 'OTHER',
          occupationOther: 'Artesano',
          educationLevel: 'Superior',
          ethnicSelfIdentification: 'Mestiza',
          religion: 'Ninguna',
        },
      },
      'GET /api/portal/treatments': {},
      'GET /api/portal/treatments/{treatmentId}/progress': ofTreatment,
      'GET /api/portal/treatments/{treatmentId}/sessions': ofTreatment,
      'GET /api/portal/treatments/{treatmentId}/body-chart': ofTreatment,
      'GET /api/portal/treatments/{treatmentId}/instructions': ofTreatment,

      // The direction
      'GET /api/staff': {
        query: {
          q: physio.lastName.split(' ')[0],
          role: 'PHYSIOTHERAPIST',
          accountStatus: 'ACTIVE',
          ...page,
        },
      },
      'POST /api/staff': { body: { role: 'PHYSIOTHERAPIST', ...staffData(registeredStaff) } },
      'GET /api/staff/stats': {},
      'GET /api/staff/{id}': { path: { id: physio.staffId } },
      'PUT /api/staff/{id}': { path: { id: editedStaff.id }, body: staffData(editedStaff) },
      'GET /api/staff/{id}/schedule': { path: { id: physio.staffId } },
      'PUT /api/staff/{id}/schedule': {
        path: { id: scheduled.id },
        body: { slots: [{ day: 'MONDAY', start: '08:00', end: '12:00' }] },
      },
      'GET /api/operations/schedules': {},
      'GET /api/operations/availability': { query: { day: 'MONDAY', from: '09:00', to: '11:00' } },
      'GET /api/operations/treatments': { query: { inactiveResponsible: false, ...page } },
      'PUT /api/operations/treatments/{id}/responsible': {
        path: { id: reassignedByDirection.treatmentId },
        body: { physiotherapistId: otherAccount },
      },
      'GET /api/operations/exam-storage': {},
      'GET /api/data-requests/erasures': {},
      'POST /api/data-requests/erasures/{requestId}/acceptance': {
        path: { requestId: erasure.id },
        body: { identificationNumber: erased.nationalId, response: REASON },
      },
      'POST /api/data-requests/erasures/{requestId}/rejection': {
        path: { requestId: refusedErasure.id },
        body: { response: REASON },
      },
      'GET /api/equipment/units': {},
      'POST /api/equipment/units': {
        body: { name: 'Equipo nuevo', code: `EQ-${letters(8).toUpperCase()}`, type: 'TRACTION' },
      },
      'PUT /api/equipment/units/{id}': {
        path: { id: editedUnit.id },
        body: { name: 'Equipo editado', code: `EQ-${letters(8).toUpperCase()}`, type: 'TRACTION' },
      },
      'PATCH /api/equipment/units/{id}/status': {
        path: { id: editedUnit.id },
        body: { status: 'AVAILABLE', releaseReservations: true },
      },
      'POST /api/equipment/units/{id}/maintenance-blocks': {
        path: { id: editedUnit.id },
        body: {
          date: workingDay(7),
          start: '10:00',
          end: '11:00',
          reason: 'Calibración',
          releaseReservations: true,
        },
      },
      'POST /api/equipment/maintenance-blocks/{id}/cancellation': { path: { id: block } },
      'GET /api/equipment/occupancy': { query: { date: day, view: 'WEEK' } },
      'GET /api/equipment/usage': { query: period },
      'GET /api/reports/summary': { query: report },
      'GET /api/reports/summary.pdf': { query: report },
      'GET /api/reports/treatments': { query: { ...report, ...page } },
      'GET /api/reports/physiotherapists': {},
      'GET /api/audit-logs': {
        query: {
          action: 'CREATE',
          entityType: 'Patient',
          entityId: patient.id,
          ...period,
          ...page,
        },
      },
      'GET /api/audit-logs/entity-types': {},
      'GET /api/audit-logs/users': {},
    };

    for (const account of Object.values(accounts)) {
      await this.token(account);
    }
    return {
      accounts,
      examples,
      treatmentId,
      patientId: patient.id,
      foreignTreatmentId: changed.treatmentId,
      staffId: physio.staffId,
      newRecordPatientId: withoutRecord.id,
      resetVictim,
      pendingPatientId: pending.id,
      changedPages: {
        ADMINISTRATOR: [edited, toSign, signed, erased, kept].map(
          ({ id }) => `/admin/patients/${id}`,
        ),
        PHYSIOTHERAPIST: [
          `/physio/patients/${changed.patient.id}/treatments/${changed.treatmentId}/plan`,
          `/physio/patients/${summarized.patient.id}/treatments/${summarized.treatmentId}/ai-summaries`,
        ],
        OPERATIONS_DIRECTOR: [`/director/staff/${editedStaff.id}`],
      },
      secrets: [
        ...this.tokens.values(),
        ...Object.values(accounts).map((account) => account.password),
        loginVictim.password,
        password,
        linkToken,
        resetToken,
        emailToken,
        toActivate.token,
        toLookUp.token,
      ],
    };
  }

  /** The newest HTML emails with these subjects that carry a text: escaped, as HTML, or missing. */
  async markedEmails(subjects: string[], text: string): Promise<Record<string, string>> {
    const base = process.env['E2E_MAIL_URL'];
    const escaped = text.replaceAll('<', '&lt;').replaceAll('>', '&gt;');
    const found: Record<string, string> = {};
    for (const subject of subjects) {
      found[subject] = 'missing';
      // Some emails leave in another thread after the answer
      for (let attempt = 0; attempt < 20 && found[subject] === 'missing'; attempt++) {
        const list = await this.request.get(`${base}/api/v1/search`, {
          params: { query: `subject:"${subject}"`, limit: '3' },
        });
        for (const { ID } of ((await list.json()) as { messages: { ID: string }[] }).messages) {
          const message = await this.request.get(`${base}/api/v1/message/${ID}`);
          const { HTML } = (await message.json()) as { HTML: string };
          if (HTML.includes(text)) {
            found[subject] = 'HTML';
          } else if (HTML.includes(escaped)) {
            found[subject] = 'escaped';
          }
        }
        await new Promise((resolve) => setTimeout(resolve, 500));
      }
    }
    return found;
  }

  private ownData({ phone, email }: Pick<Account, 'phone' | 'email'>): object {
    return { phone, email, address: ADDRESS };
  }

  private async maintenance(as: StaffMember, unitId: number, date: string): Promise<number> {
    const answer = await this.call<{ id?: number; block?: { id: number } }>(
      as,
      'post',
      `/api/equipment/units/${unitId}/maintenance-blocks`,
      { date, start: '10:00', end: '11:00', reason: 'Calibración', releaseReservations: false },
    );
    return (answer.block?.id ?? answer.id)!;
  }

  private async upload(
    as: Account,
    path: string,
    file: { name: string; mimeType: string; buffer: Buffer },
  ): Promise<number> {
    const response = await this.request.post(path, {
      multipart: { file },
      headers: { Authorization: `Bearer ${await this.token(as)}` },
    });
    if (!response.ok()) {
      throw new Error(`POST ${path} answered ${response.status()}: ${await response.text()}`);
    }
    return ((await response.json()) as { id: number }).id;
  }

  /** Only what no operation allows, like an appointment that already started. */
  sql(statement: string): void {
    execFileSync('docker', [
      'exec', '-i', DATABASE, 'psql', '-U', 'rehab_zap', '-d', 'rehab_elite', '-v', 'ON_ERROR_STOP=1', '-q',
    ], { input: statement }); // prettier-ignore
  }
}
