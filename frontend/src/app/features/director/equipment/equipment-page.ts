import { Component, signal } from '@angular/core';
import { MatTabsModule } from '@angular/material/tabs';
import { OccupancyCalendar } from '../../../shared/equipment/occupancy-calendar';
import { PageHeader } from '../../../shared/ui/page-header';
import { EquipmentCatalog } from './equipment-catalog';
import { EquipmentUsage } from './equipment-usage';

/**
 * "Equipos" of the operations director (MEJ-12): the catalog with the status and the maintenance of each unit, the
 * occupancy calendar and the usage of the period. No patient data: the reservations show only the hour and the
 * physiotherapist.
 */
@Component({
  selector: 'app-equipment-page',
  imports: [MatTabsModule, OccupancyCalendar, PageHeader, EquipmentCatalog, EquipmentUsage],
  template: `
    <app-page-header
      title="Equipos"
      subtitle="Catálogo, mantenimiento, ocupación y uso de los equipos de la clínica"
    />
    <mat-tab-group
      mat-stretch-tabs="false"
      animationDuration="0ms"
      [selectedIndex]="selectedTab()"
      (selectedIndexChange)="selectedTab.set($event)"
    >
      <mat-tab label="Catálogo">
        <div class="tab"><app-equipment-catalog /></div>
      </mat-tab>
      <mat-tab label="Ocupación">
        <ng-template matTabContent>
          <div class="tab">
            <app-occupancy-calendar
              note="Cada reserva muestra la hora y el fisioterapeuta, nunca el paciente."
            />
          </div>
        </ng-template>
      </mat-tab>
      <mat-tab label="Uso">
        <ng-template matTabContent>
          <div class="tab"><app-equipment-usage /></div>
        </ng-template>
      </mat-tab>
    </mat-tab-group>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 16px;
    }
    .tab {
      padding-top: 16px;
    }
  `,
})
export class EquipmentPage {
  protected readonly selectedTab = signal(0);
}
