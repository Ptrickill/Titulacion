/**
 * The colours of the body chart (MEJ-09): one token per point of the EVA, from green (0) to red (10), with a text
 * colour that keeps its contrast. A zone without pain registered has no colour of the scale.
 */

export const PAIN_LEVELS = Array.from({ length: 11 }, (_, intensity) => intensity);

export function painFill(intensity: number): string {
  return `var(--re-pain-${clamp(intensity)})`;
}

/** Navy reads on every colour of the scale but the darkest red. */
export function painInk(intensity: number): string {
  return clamp(intensity) >= 10 ? '#ffffff' : 'var(--re-navy)';
}

/** The intensity in words, as the scale reads it. */
export function painWords(intensity: number): string {
  if (intensity === 0) {
    return 'sin dolor';
  }
  if (intensity <= 3) {
    return 'leve';
  }
  if (intensity <= 6) {
    return 'moderado';
  }
  return 'intenso';
}

function clamp(intensity: number): number {
  return Math.max(0, Math.min(10, Math.round(intensity)));
}
