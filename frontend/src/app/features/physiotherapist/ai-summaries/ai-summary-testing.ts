import {
  AiSummary,
  AiSummaryList,
  SummaryInput,
  SummarySection,
  SystemFacts,
} from './ai-summary-api';

/** The nine sections of a summary (MEJ-24). */
export function fakeSections(): SummarySection[] {
  return [
    { key: 'synthesis', title: 'Síntesis', text: 'Menos dolor y mejor función que al inicio.' },
    { key: 'initialState', title: 'Estado inicial', text: 'EVA 7/10 (valoración inicial).' },
    {
      key: 'painEvolution',
      title: 'Evolución del dolor',
      text: 'La EVA bajó de 7/10 en la valoración inicial a 4/10 en la sesión 4.',
    },
    {
      key: 'functionalEvolution',
      title: 'Evolución funcional',
      text: 'La flexión de tronco ganó 15° (reevaluación 1).',
    },
    {
      key: 'treatmentResponse',
      title: 'Respuesta al tratamiento',
      text: 'Tolerancia buena desde la sesión 2.',
    },
    {
      key: 'interventions',
      title: 'Intervenciones',
      text: 'Terapia manual y TENS en cada sesión.',
    },
    { key: 'goals', title: 'Objetivos', text: 'Uno de dos objetivos logrado.' },
    {
      key: 'attendance',
      title: 'Asistencia',
      text: 'Cuatro sesiones realizadas de diez planificadas.',
    },
    {
      key: 'pointsToReview',
      title: 'Puntos a revisar',
      text: 'Revisar el objetivo de corto plazo.\nComparar con la próxima reevaluación.',
    },
  ];
}

/** The five sections of a summary before MEJ-24. */
export function fakeFirstFormatSections(): SummarySection[] {
  const keys = [
    'painEvolution',
    'treatmentResponse',
    'interventions',
    'attendance',
    'pointsToReview',
  ];
  return fakeSections().filter((section) => keys.includes(section.key));
}

export function fakeSystemFacts(overrides: Partial<SystemFacts> = {}): SystemFacts {
  return {
    initialPainScore: 7,
    currentPainScore: 4,
    completedSessions: 4,
    plannedSessions: 10,
    rescheduledSessions: 1,
    missedSessions: 0,
    goalsAchieved: 1,
    goalsTotal: 2,
    reassessmentDue: false,
    sessionsSinceAssessment: 4,
    reassessmentEvery: 6,
    alerts: [],
    ...overrides,
  };
}

/** A pending AI summary (HU-16) of treatment 30. */
export function fakeAiSummary(overrides: Partial<AiSummary> = {}): AiSummary {
  return {
    id: 81,
    status: 'PENDING_REVIEW',
    generatedAt: '2026-12-07T15:30:00Z',
    generatedBy: { id: 4, fullName: 'Lucía Andrade' },
    model: 'claude-opus-5-5',
    sessionsIncluded: 4,
    lastSessionSequence: 4,
    newerSessions: false,
    sections: fakeSections(),
    systemFacts: fakeSystemFacts(),
    reviewedAt: null,
    reviewedBy: null,
    edited: false,
    canApprove: true,
    canDiscard: true,
    ...overrides,
  };
}

export function fakeAiSummaryList(overrides: Partial<AiSummaryList> = {}): AiSummaryList {
  return {
    available: true,
    generating: false,
    generationBlocked: null,
    summaries: [],
    ...overrides,
  };
}

export function fakeSummaryInput(overrides: Partial<SummaryInput> = {}): SummaryInput {
  return {
    text: 'Tratamiento\n- Diagnóstico CIE-10: M54.5 Lumbago no especificado\n\nSesiones registradas (1)\nSesión 1 · día 1 del tratamiento · Realizada · EVA 6/10',
    sessionsIncluded: 1,
    completedSessions: 1,
    lastSessionSequence: 1,
    ...overrides,
  };
}
