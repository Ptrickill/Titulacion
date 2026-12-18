package ec.rehabelite.clinicalrecords.domain;

/** Values of the treatments.status CHECK constraint; IN_ASSESSMENT since MEJ-13 (V18). */
public enum TreatmentStatus {
    IN_ASSESSMENT,
    ACTIVE,
    COMPLETED,
    ABANDONED;

    /** MEJ-13: the open statuses, a record has at most one treatment in them. */
    public static final java.util.Set<TreatmentStatus> OPEN = java.util.EnumSet.of(IN_ASSESSMENT, ACTIVE);
}
