package ec.rehabelite.clinicalrecords.domain.assessment;

/**
 * An option of a clinical catalog (MEJ-08): its code, which is what the database keeps, and its Spanish label, which
 * the screens and the export show. Every catalog enum implements it; {@code GET /api/clinical-catalogs} serves them.
 */
public interface CatalogOption {

    /** The code stored in the database (the enum constant). */
    String name();

    String label();

}
