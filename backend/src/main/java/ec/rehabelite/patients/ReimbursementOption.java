package ec.rehabelite.patients;

/**
 * What the record offers for the reimbursement of the patient's private insurer (MEJ-21). Without an insurer (no
 * insurance, or still to be recorded by the reception) there is no option at all.
 */
public enum ReimbursementOption {

    /** The official blank form of the insurer can be printed (Confiamed, BMI Igualas Médicas, Ecuasanitas, Inmedical). */
    PRINTABLE_FORM,

    /** The insurer handles the reimbursement online (Saludsa): there is no form to print. */
    ONLINE,

    /** Another insurer ("Otra"): the patient asks the insurer for its form. */
    FROM_INSURER

}
