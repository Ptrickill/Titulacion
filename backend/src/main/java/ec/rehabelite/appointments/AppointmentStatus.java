package ec.rehabelite.appointments;

/**
 * Status of an appointment (MEJ-07). Only {@code SCHEDULED} changes: the reception cancels it and the appointment's
 * physiotherapist records it as attended or as a no-show, from its start time. Cancelled and no-show appointments free
 * their time; scheduled and attended ones never overlap.
 */
public enum AppointmentStatus {
    SCHEDULED,
    ATTENDED,
    CANCELLED,
    NO_SHOW
}
