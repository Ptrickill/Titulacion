import {
  EquipmentReservation,
  EquipmentUnit,
  EquipmentUnitSummary,
  MaintenanceBlock,
  Occupancy,
  ReservationOptions,
  Usage,
} from './equipment-api';

/** Synthetic data of the equipment for the tests (MEJ-12). */
export function fakeUnitSummary(
  overrides: Partial<EquipmentUnitSummary> = {},
): EquipmentUnitSummary {
  return {
    id: 1,
    name: 'Electroestimulador TENS',
    code: 'TENS-01',
    type: 'ELECTROTHERAPY',
    typeLabel: 'Electroterapia (corrientes analgésicas y de estimulación)',
    status: 'AVAILABLE',
    statusLabel: 'Disponible',
    ...overrides,
  };
}

export function fakeUnit(overrides: Partial<EquipmentUnit> = {}): EquipmentUnit {
  return { ...fakeUnitSummary(), upcomingReservations: 0, upcomingBlocks: [], ...overrides };
}

export function fakeBlock(overrides: Partial<MaintenanceBlock> = {}): MaintenanceBlock {
  return {
    id: 7,
    unitId: 1,
    date: '2026-12-02',
    start: '13:00',
    end: '15:00',
    reason: 'Calibración preventiva',
    cancelled: false,
    ...overrides,
  };
}

export function fakeReservation(
  overrides: Partial<EquipmentReservation> = {},
): EquipmentReservation {
  return {
    id: 30,
    appointmentId: 11,
    unitId: 1,
    unitName: 'Electroestimulador TENS',
    unitCode: 'TENS-01',
    type: 'ELECTROTHERAPY',
    typeLabel: 'Electroterapia (corrientes analgésicas y de estimulación)',
    date: '2026-12-02',
    start: '08:00',
    end: '08:20',
    status: 'ACTIVE',
    releaseReason: null,
    releaseReasonLabel: null,
    contraindicationConfirmed: false,
    ...overrides,
  };
}

export function fakeOccupancy(overrides: Partial<Occupancy> = {}): Occupancy {
  return {
    from: '2026-12-02',
    to: '2026-12-02',
    openingTime: '07:00',
    closingTime: '20:00',
    units: [
      fakeUnitSummary(),
      fakeUnitSummary({
        id: 2,
        name: 'Ultrasonido terapéutico',
        code: 'US-01',
        type: 'ULTRASOUND',
        typeLabel: 'Ultrasonido',
        status: 'MAINTENANCE',
        statusLabel: 'En mantenimiento',
      }),
    ],
    reservations: [
      {
        id: 30,
        unitId: 1,
        date: '2026-12-02',
        start: '08:00',
        end: '08:20',
        physiotherapistName: 'Lucía Andrade',
      },
    ],
    blocks: [fakeBlock({ unitId: 2 })],
    ...overrides,
  };
}

export function fakeOptions(overrides: Partial<ReservationOptions> = {}): ReservationOptions {
  return {
    appointmentId: 11,
    date: '2026-12-02',
    appointmentStart: '08:00',
    appointmentEnd: '08:45',
    start: '08:00',
    end: '08:45',
    suggestedTypes: ['ELECTROTHERAPY'],
    contraindications: [],
    warnings: [],
    units: [
      {
        id: 1,
        name: 'Electroestimulador TENS',
        code: 'TENS-01',
        type: 'ELECTROTHERAPY',
        typeLabel: 'Electroterapia (corrientes analgésicas y de estimulación)',
        status: 'AVAILABLE',
        available: true,
        unavailableReason: null,
      },
      {
        id: 3,
        name: 'Electroestimulador portátil',
        code: 'TENS-02',
        type: 'ELECTROTHERAPY',
        typeLabel: 'Electroterapia (corrientes analgésicas y de estimulación)',
        status: 'AVAILABLE',
        available: false,
        unavailableReason: 'Reservado de 08:00 a 08:30',
      },
      {
        id: 2,
        name: 'Ultrasonido terapéutico',
        code: 'US-01',
        type: 'ULTRASOUND',
        typeLabel: 'Ultrasonido',
        status: 'AVAILABLE',
        available: true,
        unavailableReason: null,
      },
    ],
    reservations: [],
    ...overrides,
  };
}

export function fakeUsage(overrides: Partial<Usage> = {}): Usage {
  return {
    from: '2026-12-01',
    to: '2026-12-02',
    clinicDays: 2,
    units: [
      {
        unitId: 1,
        name: 'Electroestimulador TENS',
        code: 'TENS-01',
        type: 'ELECTROTHERAPY',
        typeLabel: 'Electroterapia (corrientes analgésicas y de estimulación)',
        status: 'AVAILABLE',
        usedMinutes: 90,
        usedHours: 1.5,
        reservations: 3,
        availableMinutes: 1560,
        occupancyPercent: 5.8,
      },
      {
        unitId: 2,
        name: 'Ultrasonido terapéutico',
        code: 'US-01',
        type: 'ULTRASOUND',
        typeLabel: 'Ultrasonido',
        status: 'MAINTENANCE',
        usedMinutes: 0,
        usedHours: 0,
        reservations: 0,
        availableMinutes: 1560,
        occupancyPercent: 0,
      },
    ],
    ...overrides,
  };
}
