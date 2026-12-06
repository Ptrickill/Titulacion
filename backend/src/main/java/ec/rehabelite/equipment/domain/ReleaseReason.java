package ec.rehabelite.equipment.domain;

/** Why a reservation was released (MEJ-12, D75, D76). */
public enum ReleaseReason {

    PHYSIOTHERAPIST("Liberada por el fisioterapeuta"),
    APPOINTMENT_CANCELLED("La cita se canceló"),
    APPOINTMENT_RESCHEDULED("La cita se reprogramó"),
    MAINTENANCE("Mantenimiento del equipo"),
    UNIT_UNAVAILABLE("Equipo fuera de uso");

    private final String label;

    ReleaseReason(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

}
