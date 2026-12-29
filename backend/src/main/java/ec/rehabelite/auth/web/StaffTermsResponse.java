package ec.rehabelite.auth.web;

import ec.rehabelite.shared.legal.LegalDocument;
import io.swagger.v3.oas.annotations.media.Schema;

/** MEJ-22 (D159): the terms of use and confidentiality of the staff in force. */
@Schema(description = "Condiciones de uso y confidencialidad del personal vigentes")
record StaffTermsResponse(
        @Schema(example = "1.0") String version,
        @Schema(example = "Condiciones de uso y confidencialidad del personal") String title,
        @Schema(description = "Contenido en Markdown (encabezados, párrafos y listas)") String content) {

    static StaffTermsResponse of(LegalDocument terms) {
        return new StaffTermsResponse(terms.version(), terms.title(), terms.content());
    }

}
