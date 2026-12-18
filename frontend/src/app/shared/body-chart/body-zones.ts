/**
 * The zones of the body chart (MEJ-09): the same codes, labels, views, regions and sides as the backend catalog
 * (`ec.rehabelite.clinicalrecords.BodyZone`; `BodyZoneCatalogTests` checks that both lists match), and the shape of
 * each one on its silhouette. The silhouette is our own: simple polygons on a 200 × 470 box per view, drawn for this
 * project. On the front view the patient's right side is on the viewer's left; on the back view, on the viewer's right.
 */

export type BodyView = 'FRONT' | 'BACK';
export type BodySide = 'RIGHT' | 'LEFT' | 'NONE';

export interface BodyZoneShape {
  code: string;
  label: string;
  view: BodyView;
  region: string;
  side: BodySide;
  /** The polygon, in the coordinates of its view (200 × 470). */
  points: readonly (readonly [number, number])[];
}

/** A painful zone as the API sends it. */
export interface PainZone {
  zone: string;
  intensity: number;
  types: string[];
  pattern: string | null;
  depth: string | null;
  radiatesTo: string | null;
}

export const VIEW_LABELS: Record<BodyView, string> = { FRONT: 'Frente', BACK: 'Espalda' };

export const REGION_LABELS: Record<string, string> = {
  HEAD_NECK: 'Cabeza y cuello',
  SPINE: 'Columna',
  SHOULDER_ARM: 'Hombro y brazo',
  ELBOW_FOREARM: 'Codo y antebrazo',
  WRIST_HAND: 'Muñeca y mano',
  THORAX: 'Tórax',
  ABDOMEN: 'Abdomen',
  HIP_PELVIS: 'Cadera y pelvis',
  THIGH_KNEE: 'Muslo y rodilla',
  LEG_FOOT: 'Pierna, tobillo y pie',
};

type Point = readonly [number, number];
type Shape = readonly Point[];

/** An ellipse as a polygon, for the head. */
function ellipse(cx: number, cy: number, rx: number, ry: number, steps = 18): Shape {
  return Array.from({ length: steps }, (_, i) => {
    const angle = (2 * Math.PI * i) / steps;
    return [Math.round((cx + rx * Math.cos(angle)) * 10) / 10, Math.round((cy + ry * Math.sin(angle)) * 10) / 10];
  });
}

/** The same shape on the other side of the vertical axis of the view. */
function mirror(shape: Shape): Shape {
  return shape.map(([x, y]) => [200 - x, y] as const);
}

// Shapes on the viewer's left half (x < 100); the other half is their mirror
const HEAD = ellipse(100, 36, 21, 26);
const NECK: Shape = [[90, 60], [110, 60], [112, 80], [88, 80]];
const SHOULDER: Shape = [[88, 80], [66, 83], [52, 92], [46, 106], [48, 120], [60, 121], [70, 110], [72, 104], [86, 96]];
const CHEST: Shape = [[100, 84], [88, 80], [86, 96], [72, 104], [70, 150], [100, 150]];
const ABDOMEN_UPPER: Shape = [[70, 150], [130, 150], [128, 192], [72, 192]];
const ABDOMEN_LOWER: Shape = [[72, 192], [128, 192], [130, 222], [100, 232], [70, 222]];
const HIP_GROIN: Shape = [[70, 222], [100, 232], [100, 262], [96, 268], [66, 264], [66, 240]];
const ARM: Shape = [[48, 120], [60, 121], [66, 124], [62, 180], [44, 178]];
const ELBOW: Shape = [[44, 178], [62, 180], [60, 200], [41, 198]];
const FOREARM: Shape = [[41, 198], [60, 200], [54, 260], [34, 256]];
const HAND: Shape = [[34, 256], [54, 260], [56, 282], [50, 300], [38, 302], [30, 288]];
const THIGH: Shape = [[66, 264], [96, 268], [94, 340], [72, 340]];
const KNEE: Shape = [[72, 340], [94, 340], [94, 368], [73, 368]];
const LEG: Shape = [[73, 368], [94, 368], [90, 428], [77, 428]];
const FOOT: Shape = [[77, 428], [90, 428], [93, 446], [90, 456], [66, 456], [70, 442]];
const SCAPULA: Shape = [
  [88, 80], [66, 83], [52, 92], [46, 106], [48, 120], [60, 121], [70, 110], [72, 150], [92, 150], [92, 82],
];
const THORACIC: Shape = [[92, 82], [108, 82], [108, 150], [128, 150], [128, 186], [72, 186], [72, 150], [92, 150]];
const LUMBAR: Shape = [[72, 186], [128, 186], [130, 222], [70, 222]];
const SACRUM: Shape = [[86, 222], [114, 222], [108, 252], [100, 262], [92, 252]];
const BUTTOCK: Shape = [[70, 222], [86, 222], [92, 252], [100, 262], [100, 266], [96, 268], [66, 264], [66, 240]];
const HEEL: Shape = [[77, 428], [90, 428], [92, 444], [86, 456], [74, 456], [72, 444]];

function zone(code: string, label: string, view: BodyView, region: string, side: BodySide, points: Shape) {
  return { code, label, view, region, side, points } satisfies BodyZoneShape;
}

/** A pair of zones: on the front, the right one is drawn on the viewer's left; on the back, the left one is. */
function pair(
  base: string,
  view: BodyView,
  region: string,
  labels: [right: string, left: string],
  viewerLeft: Shape,
): BodyZoneShape[] {
  const right = view === 'FRONT' ? viewerLeft : mirror(viewerLeft);
  const left = view === 'FRONT' ? mirror(viewerLeft) : viewerLeft;
  return [
    zone(`${base}_RIGHT`, labels[0], view, region, 'RIGHT', right),
    zone(`${base}_LEFT`, labels[1], view, region, 'LEFT', left),
  ];
}

/** Every zone, in the order of the backend catalog. */
export const BODY_ZONES: readonly BodyZoneShape[] = [
  // Front
  zone('HEAD_FRONT', 'Cabeza y cara', 'FRONT', 'HEAD_NECK', 'NONE', HEAD),
  zone('NECK_FRONT', 'Cuello (anterior)', 'FRONT', 'HEAD_NECK', 'NONE', NECK),
  ...pair('SHOULDER_FRONT', 'FRONT', 'SHOULDER_ARM', ['Hombro derecho (anterior)', 'Hombro izquierdo (anterior)'], SHOULDER),
  ...pair('CHEST', 'FRONT', 'THORAX', ['Pecho derecho', 'Pecho izquierdo'], CHEST),
  zone('ABDOMEN_UPPER', 'Abdomen superior', 'FRONT', 'ABDOMEN', 'NONE', ABDOMEN_UPPER),
  zone('ABDOMEN_LOWER', 'Abdomen inferior', 'FRONT', 'ABDOMEN', 'NONE', ABDOMEN_LOWER),
  ...pair('ARM_FRONT', 'FRONT', 'SHOULDER_ARM', ['Brazo derecho (anterior)', 'Brazo izquierdo (anterior)'], ARM),
  ...pair('ELBOW_FRONT', 'FRONT', 'ELBOW_FOREARM', ['Pliegue del codo derecho', 'Pliegue del codo izquierdo'], ELBOW),
  ...pair('FOREARM_FRONT', 'FRONT', 'ELBOW_FOREARM', ['Antebrazo derecho (anterior)', 'Antebrazo izquierdo (anterior)'], FOREARM),
  ...pair('HAND_PALM', 'FRONT', 'WRIST_HAND', ['Muñeca y palma derechas', 'Muñeca y palma izquierdas'], HAND),
  ...pair('HIP_GROIN', 'FRONT', 'HIP_PELVIS', ['Cadera e ingle derechas', 'Cadera e ingle izquierdas'], HIP_GROIN),
  ...pair('THIGH_FRONT', 'FRONT', 'THIGH_KNEE', ['Muslo derecho (anterior)', 'Muslo izquierdo (anterior)'], THIGH),
  ...pair('KNEE_FRONT', 'FRONT', 'THIGH_KNEE', ['Rodilla derecha', 'Rodilla izquierda'], KNEE),
  ...pair('LEG_FRONT', 'FRONT', 'LEG_FOOT', ['Pierna derecha (anterior)', 'Pierna izquierda (anterior)'], LEG),
  ...pair('FOOT', 'FRONT', 'LEG_FOOT', ['Tobillo y pie derechos', 'Tobillo y pie izquierdos'], FOOT),
  // Back
  zone('HEAD_BACK', 'Cabeza (posterior)', 'BACK', 'HEAD_NECK', 'NONE', HEAD),
  zone('NECK_BACK', 'Columna cervical', 'BACK', 'SPINE', 'NONE', NECK),
  ...pair('SCAPULA', 'BACK', 'SHOULDER_ARM', ['Hombro y escápula derechos (posterior)', 'Hombro y escápula izquierdos (posterior)'], SCAPULA),
  zone('THORACIC_SPINE', 'Columna dorsal', 'BACK', 'SPINE', 'NONE', THORACIC),
  zone('LUMBAR_SPINE', 'Columna lumbar', 'BACK', 'SPINE', 'NONE', LUMBAR),
  zone('SACRUM', 'Sacro y cóccix', 'BACK', 'SPINE', 'NONE', SACRUM),
  ...pair('ARM_BACK', 'BACK', 'SHOULDER_ARM', ['Brazo derecho (posterior)', 'Brazo izquierdo (posterior)'], ARM),
  ...pair('ELBOW_BACK', 'BACK', 'ELBOW_FOREARM', ['Codo derecho (posterior)', 'Codo izquierdo (posterior)'], ELBOW),
  ...pair('FOREARM_BACK', 'BACK', 'ELBOW_FOREARM', ['Antebrazo derecho (posterior)', 'Antebrazo izquierdo (posterior)'], FOREARM),
  ...pair('HAND_BACK', 'BACK', 'WRIST_HAND', ['Muñeca y dorso de la mano derechos', 'Muñeca y dorso de la mano izquierdos'], HAND),
  ...pair('BUTTOCK', 'BACK', 'HIP_PELVIS', ['Glúteo derecho', 'Glúteo izquierdo'], BUTTOCK),
  ...pair('THIGH_BACK', 'BACK', 'THIGH_KNEE', ['Muslo derecho (posterior)', 'Muslo izquierdo (posterior)'], THIGH),
  ...pair('KNEE_BACK', 'BACK', 'THIGH_KNEE', ['Hueco poplíteo derecho', 'Hueco poplíteo izquierdo'], KNEE),
  ...pair('CALF', 'BACK', 'LEG_FOOT', ['Pantorrilla derecha', 'Pantorrilla izquierda'], LEG),
  ...pair('HEEL', 'BACK', 'LEG_FOOT', ['Talón y tendón de Aquiles derechos', 'Talón y tendón de Aquiles izquierdos'], HEEL),
];

export const BODY_ZONE_BY_CODE: ReadonlyMap<string, BodyZoneShape> = new Map(
  BODY_ZONES.map((zone) => [zone.code, zone]),
);

/** The label of a zone with its view, e.g. "Rodilla izquierda (frente)", as the backend writes it. */
export function zoneLabelWithView(code: string): string {
  const zone = BODY_ZONE_BY_CODE.get(code);
  return zone ? `${zone.label} (${VIEW_LABELS[zone.view].toLowerCase()})` : code;
}

/** The centre of a zone, in the coordinates of its view. */
export function centroidOf(zone: BodyZoneShape): [number, number] {
  const sum = zone.points.reduce(([x, y], [px, py]) => [x + px, y + py], [0, 0]);
  return [sum[0] / zone.points.length, sum[1] / zone.points.length];
}

/** The polygon as the `points` attribute of an SVG polygon. */
export function svgPoints(zone: BodyZoneShape): string {
  return zone.points.map(([x, y]) => `${x},${y}`).join(' ');
}

/** Text without accents and in lower case, to search zones. */
export function normalizeSearch(text: string): string {
  return text
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase()
    .trim();
}
