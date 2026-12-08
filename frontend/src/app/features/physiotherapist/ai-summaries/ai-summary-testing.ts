import { AiSummary, AiSummaryList, SummaryInput } from './ai-summary-api';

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
    sections: {
      painEvolution: 'La EVA bajó de 7/10 en la evaluación inicial a 4/10 en la sesión 4.',
      treatmentResponse: 'Tolerancia buena desde la sesión 2.',
      interventions: 'Terapia manual y TENS en cada sesión.',
      attendance: 'Cuatro sesiones realizadas de diez planificadas.',
      pointsToReview: 'Revisar el objetivo de corto plazo.\nComparar con la próxima reevaluación.',
    },
    reviewedAt: null,
    reviewedBy: null,
    edited: false,
    canApprove: true,
    canDiscard: true,
    ...overrides,
  };
}

export function fakeAiSummaryList(overrides: Partial<AiSummaryList> = {}): AiSummaryList {
  return { available: true, generationBlocked: null, summaries: [], ...overrides };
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
