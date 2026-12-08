import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { BadgeTone } from '../../../shared/ui/status-badge';

/** The five sections of an AI summary (HU-16), each one plain text: never shown as Markdown nor HTML. */
export interface SummarySections {
  painEvolution: string;
  treatmentResponse: string;
  interventions: string;
  attendance: string;
  pointsToReview: string;
}

/** The sections in the order they are shown, with their Spanish heading. */
export const SUMMARY_SECTIONS: readonly { key: keyof SummarySections; label: string; icon: string }[] = [
  { key: 'painEvolution', label: 'Evolución del dolor', icon: 'trending_down' },
  { key: 'treatmentResponse', label: 'Respuesta al tratamiento', icon: 'monitor_heart' },
  { key: 'interventions', label: 'Intervenciones', icon: 'healing' },
  { key: 'attendance', label: 'Asistencia', icon: 'event_available' },
  { key: 'pointsToReview', label: 'Puntos a revisar', icon: 'fact_check' },
];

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
  sections: SummarySections;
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
  approve(summaryId: number, sections: SummarySections): Observable<AiSummary> {
    return this.http.post<AiSummary>(`/api/ai-summaries/${summaryId}/approve`, sections);
  }

  /** Discards the summary: it is never shown again, only the audit keeps it. */
  discard(summaryId: number, reason: DiscardReason): Observable<void> {
    return this.http.post<void>(`/api/ai-summaries/${summaryId}/discard`, { reason });
  }
}
