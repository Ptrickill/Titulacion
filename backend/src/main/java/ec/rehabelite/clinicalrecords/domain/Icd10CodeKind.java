package ec.rehabelite.clinicalrecords.domain;

/** MEJ-23: the sheet of the DEIS ICD-10 list a code comes from. */
public enum Icd10CodeKind {
    /** Allowed as the principal diagnosis ("Códigos, más (cruz o daga)"). */
    PRINCIPAL,
    /** Asterisk codes, allowed only as a complementary diagnosis next to another code. */
    COMPLEMENTARY,
    /** External causes of morbidity (V01-Y98). */
    EXTERNAL_CAUSE
}
