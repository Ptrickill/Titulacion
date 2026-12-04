/**
 * Equipment (MEJ-12).
 * <p>
 * The clinic's equipment and its schedule: the operations director keeps the catalog of the units (name, type, code and
 * status), plans their maintenance and reads their usage; a physiotherapist reserves a unit for a window of one of its
 * appointments, with a warning (never a block) when the patient has a contraindication for its type, which it confirms
 * and is audited; the reception, the physiotherapists and the director read the occupancy, never the patient. The
 * reservations follow the appointment's lifecycle (implements
 * {@link ec.rehabelite.appointments.AppointmentLifecycle}): a cancelled appointment releases them, a rescheduled one
 * moves or releases them. Uses appointments, clinicalrecords, staff, auth and audit only through their public
 * interfaces; sessions reads the units used in a SOAP session through {@link ec.rehabelite.equipment.EquipmentUnits}.
 * None of the modules it uses depends on equipment. Equipment is not clinical data: no Envers versions.
 * Only types in this root package are the module's public API; web, application and domain are internal.
 */
@ApplicationModule(displayName = "Equipment")
package ec.rehabelite.equipment;

import org.springframework.modulith.ApplicationModule;
