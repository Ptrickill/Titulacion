import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { BadgeTone } from '../../../shared/ui/status-badge';

/**
 * A section of an AI summary, plain text: never shown as Markdown nor HTML. The server says which sections a summary
 * has, in their order: nine since MEJ-24, five in the ones before it.
 */
export interface SummarySection {
  key: string;
  title: string;
  text: string;
}

/** The icon of each section, by its key. */
export const SECTION_ICONS: Readonly<Record<string, string>> = {
  synthesis: 'summarize',
  initialState: 'flag',
  painEvolution: 'trending_down',
  functionalEvolution: 'accessibility_new',
  treatmentResponse: 'monitor_heart',
  interventions: 'healing',
  goals: 'track_changes',
  attendance: 'event_available',
  pointsToReview: 'fact_check',
};

/** What the system calculated when the summary was generated (MEJ-24), apart from the text of the model. */
export interface SystemFacts {
  initialPainScore: number | null;
  currentPainScore: number | null;
  completedSessions: number;
  plannedSessions: number | null;
  rescheduledSessions: number;
  missedSessions: number;
  goalsAchieved: number;
  goalsTotal: number;
  reassessmentDue: boolean;
  sessionsSinceAssessment: number;
  reassessmentEvery: number;
  /** The red flags and the contraindications answered Yes. */
  alerts: string[];
}

export type AiSummaryStatus = 'PENDING_REVIEW' | 'APPROVED' | 'DISCARDED';

export const AI_SUMMARY_STATUS: Record<AiSummaryStatus, { label: string; tone: BadgeTone }> = {
  PENDING_REVIEW: { label: 'Pendiente de validación', tone: 'warning' },
  APPROVED: { label: 'Validado', tone: 'success' },
  DISCARDED: { label: 'Descartado', tone: 'neutral' },
};

/** The longest text of a section the reviewer may leave (HU-17), as the API checks it. */
export const SECTION_MAX_LENGTH = 4000;

/** Why a pending summary is discarded (HU-17): a coded reason, never a free text. */
export type DiscardReason = 'OUTDATED' | 'INACCURATE' | 'AUTHOR_UNAVAILABLE';

export const DISCARD_REASONS: readonly { value: DiscardReason; label: string; hint: string }[] = [
  {
    value: 'OUTDATED',
    label: 'Desactualizado',
    hint: 'Hay sesiones posteriores que el resumen no incluye.',
  },
  {
    value: 'INACCURATE',
    label: 'No refleja lo registrado',
    hint: 'El texto no coincide con la historia clínica.',
  },
  {
    value: 'AUTHOR_UNAVAILABLE',
    label: 'Su autor no puede revisarlo',
    hint: 'Quien lo generó ya no atiende este tratamiento.',
  },
];

export interface AiSummary {
  id: number;
  status: AiSummaryStatus;
  generatedAt: string;
  generatedBy: { id: number; fullName: string | null };
  /** The model that wrote it (it may be the server's fallback model). */
  model: string | null;
  sessionsIncluded: number | null;
  /** The most recent session it read. */
  lastSessionSequence: number | null;
  /** The treatment has sessions after it. */
  newerSessions: boolean;
  /** The approved sections or, while pending, the ones the model wrote. */
  sections: SummarySection[];
  /** What the system calculated when it was generated, or null in a summary before MEJ-24. */
  systemFacts: SystemFacts | null;
  reviewedAt: string | null;
  /** HU-17: who approved it, or null while pending. */
  reviewedBy: { id: number; fullName: string | null } | null;
  /** It was approved with sections different from the ones the model wrote. */
  edited: boolean;
  /** The authenticated user may approve it now (its author, while pending). */
  canApprove: boolean;
  /** The authenticated user may discard it now (its author or the current responsible, while pending). */
  canDiscard: boolean;
}

export interface AiSummaryList {
  /** The assistant is configured on the server. */
  available: boolean;
  /** A summary of the treatment is being written now, by anyone (MEJ-24). */
  generating: boolean;
  /** Why a new summary cannot be generated now, or null. */
  generationBlocked: string | null;
  summaries: AiSummary[];
}

/** Exactly what would be sent to the assistant. */
export interface SummaryInput {
  text: string;
  sessionsIncluded: number;
  completedSessions: number;
  lastSessionSequence: number;
}

/**
 * AI summaries of a treatment (HU-16): `/api/treatments/{id}/ai-summaries`; their review (HU-17):
 * `/api/ai-summaries/{id}/approve` and `/discard`.
 */
@Injectable({ providedIn: 'root' })
export class AiSummaryApi {
  private readonly http = inject(HttpClient);

  list(treatmentId: number): Observable<AiSummaryList> {
    return this.http.get<AiSummaryList>(`/api/treatments/${treatmentId}/ai-summaries`);
  }

  input(treatmentId: number): Observable<SummaryInput> {
    return this.http.get<SummaryInput>(`/api/treatments/${treatmentId}/ai-summaries/input`);
  }

  generate(treatmentId: number): Observable<AiSummary> {
    return this.http.post<AiSummary>(`/api/treatments/${treatmentId}/ai-summaries`, null);
  }

  /** Approves the summary with its final sections, edited or not; only its author may. */
  approve(summaryId: number, sections: SummarySection[]): Observable<AiSummary> {
    return this.http.post<AiSummary>(`/api/ai-summaries/${summaryId}/approve`, {
      sections: sections.map(({ key, text }) => ({ key, text })),
    });
  }

  /** Discards the summary: it is never shown again, only the audit keeps it. */
  discard(summaryId: number, reason: DiscardReason): Observable<void> {
    return this.http.post<void>(`/api/ai-summaries/${summaryId}/discard`, { reason });
  }
}
