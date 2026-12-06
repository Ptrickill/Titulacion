import { Component } from '@angular/core';
import { PageHeader } from '../ui/page-header';
import { OccupancyCalendar } from './occupancy-calendar';

/**
 * "Equipos" of the reception and the physiotherapists (MEJ-12): the occupancy calendar of the units, read only. The
 * physiotherapist reserves a unit from an appointment of "Mi agenda"; the director manages the catalog.
 */
@Component({
  selector: 'app-equipment-occupancy-page',
  imports: [OccupancyCalendar, PageHeader],
  template: `
    <app-page-header
      title="Equipos"
      subtitle="Ocupación de los equipos por día y por semana, de lunes a sábado"
    />
    <app-occupancy-calendar
      note="Muestra la hora y el fisioterapeuta de cada reserva, nunca el paciente. Las reservas se hacen desde una cita de Mi Agenda."
    />
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 16px;
    }
  `,
})
export class EquipmentOccupancyPage {}
