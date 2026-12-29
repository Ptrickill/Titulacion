package ec.rehabelite.auth.application;

import ec.rehabelite.shared.legal.LegalDocument;
import org.springframework.stereotype.Component;

/**
 * MEJ-22 (D159): the terms of use and confidentiality of the staff in force, {@code resources/legal/staff-terms.md},
 * read once at startup like the other legal texts; a missing or malformed file stops the application. Publishing a new
 * version means editing the file and its version: every staff account is asked to accept it at its next login.
 */
@Component
public class StaffTermsCatalog {

    static final String STAFF_TERMS = "staff-terms";

    private final LegalDocument terms;

    public StaffTermsCatalog() {
        terms = LegalDocument.read(STAFF_TERMS);
    }

    public LegalDocument current() {
        return terms;
    }

}
