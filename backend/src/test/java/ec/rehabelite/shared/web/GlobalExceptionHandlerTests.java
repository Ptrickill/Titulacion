package ec.rehabelite.shared.web;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ConflictException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import jakarta.servlet.ServletException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.apache.catalina.connector.ClientAbortException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.apache.tomcat.util.http.fileupload.FileUploadException;
import org.apache.tomcat.util.http.fileupload.MultipartStream;
import org.apache.tomcat.util.http.fileupload.impl.IOFileUploadException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartException;

class GlobalExceptionHandlerTests {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new SampleController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void notFoundReturnsSpanishProblemDetail() throws Exception {
        mockMvc.perform(get("/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Recurso no encontrado"))
                .andExpect(jsonPath("$.detail").value("El paciente no existe."));
    }

    @Test
    void businessRuleReturns422() throws Exception {
        mockMvc.perform(get("/business-rule"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Regla de negocio incumplida"));
    }

    @Test
    void invalidRequestReturns400WithItsOwnMessage() throws Exception {
        mockMvc.perform(get("/invalid-request"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Solicitud no válida"))
                .andExpect(jsonPath("$.detail").value("La fecha inicial no puede ser posterior a la fecha final."));
    }

    @Test
    void conflictReturns409WithItsProperties() throws Exception {
        mockMvc.perform(get("/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflicto"))
                .andExpect(jsonPath("$.detail").value("Ya existe un paciente registrado con esta cédula."))
                .andExpect(jsonPath("$.existingPatientId").value(12));
    }

    @Test
    void validationErrorListsFields() throws Exception {
        mockMvc.perform(post("/validated").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Datos no válidos"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void unreadableBodyIsTranslated() throws Exception {
        mockMvc.perform(post("/validated").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Solicitud no válida"));
    }

    @Test
    void unexpectedErrorHidesDetailsAndReturnsErrorId() throws Exception {
        mockMvc.perform(get("/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.title").value("Error interno"))
                .andExpect(jsonPath("$.errorId").isNotEmpty());
    }

    @Test
    void anUnreadableParameterKeepsItsOwn4xxStatus() throws Exception {
        mockMvc.perform(get("/invalid-parameter").param("status", "400"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La solicitud no tiene un formato válido."));
        mockMvc.perform(get("/invalid-parameter").param("status", "413"))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.title").value("Solicitud demasiado grande"));
        mockMvc.perform(get("/invalid-parameter").param("status", "500"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.errorId").isNotEmpty());
    }

    @Test
    void aMultipartFailureIsA400OnlyWhenTheRequestCausedIt() throws Exception {
        for (String cause : List.of("malformed", "no-boundary", "client-gone")) {
            mockMvc.perform(get("/multipart").param("cause", cause))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("La solicitud no tiene un formato válido."));
        }
        mockMvc.perform(get("/multipart").param("cause", "too-many-parts"))
                .andExpect(status().isContentTooLarge());
        for (String cause : List.of("disk", "configuration", "none")) {
            mockMvc.perform(get("/multipart").param("cause", cause))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.errorId").isNotEmpty());
        }
    }

    @Test
    void anIntegrityErrorIsA400OnlyForACharacterThatCannotBeStored() throws Exception {
        mockMvc.perform(get("/integrity").param("sqlState", "22021"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La solicitud no tiene un formato válido."));
        // Unique, foreign key, check, exclusion and a value that is too long
        for (String sqlState : List.of("23505", "23503", "23514", "23P01", "22001")) {
            mockMvc.perform(get("/integrity").param("sqlState", sqlState))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail")
                            .value("La operación viola una restricción de integridad de los datos."));
        }
    }

    @Test
    void accessDeniedIsLeftToTheSecurityFilterChain() {
        // Propagates out of MVC (instead of becoming a 500) so the AccessDeniedHandler answers 403 and audits it
        assertThatThrownBy(() -> mockMvc.perform(get("/access-denied")))
                .rootCause()
                .isInstanceOf(AccessDeniedException.class);
    }

    record SampleRequest(@NotBlank String name) {
    }

    @RestController
    static class SampleController {

        @GetMapping("/not-found")
        void notFound() {
            throw new ResourceNotFoundException("El paciente no existe.");
        }

        @GetMapping("/business-rule")
        void businessRule() {
            throw new BusinessRuleException("El tratamiento ya fue finalizado.");
        }

        @GetMapping("/invalid-request")
        void invalidRequest() {
            throw new InvalidRequestException("La fecha inicial no puede ser posterior a la fecha final.");
        }

        @GetMapping("/invalid-parameter")
        void invalidParameter(@RequestParam int status) {
            throw new InvalidParameterException("Tomcat message", status);
        }

        @GetMapping("/multipart")
        void multipart(@RequestParam String cause) {
            throw new MultipartException("Failed to parse multipart servlet request", switch (cause) {
                case "malformed" -> new IOFileUploadException("Processing failed",
                        new MultipartStream.MalformedStreamException("Stream ended unexpectedly"));
                case "no-boundary" -> new ServletException(new FileUploadException("No multipart boundary was found"));
                case "client-gone" -> new FileUploadException("Closed", new ClientAbortException(new IOException()));
                case "too-many-parts" -> new InvalidParameterException("Too many", 413);
                case "disk" -> new IOFileUploadException("Processing failed", new IOException("No space left"));
                case "configuration" -> new IllegalStateException("No multipart configuration");
                default -> null;
            });
        }

        @GetMapping("/integrity")
        void integrity(@RequestParam String sqlState) {
            throw new DataIntegrityViolationException("Could not execute statement",
                    new SQLException("Driver message", sqlState));
        }

        @GetMapping("/conflict")
        void conflict() {
            throw new ConflictException("Ya existe un paciente registrado con esta cédula.",
                    Map.of("existingPatientId", 12L));
        }

        @PostMapping("/validated")
        void validated(@Valid @RequestBody SampleRequest request) {
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new IllegalStateException("internal detail that must not leak");
        }

        @GetMapping("/access-denied")
        void accessDenied() {
            throw new AccessDeniedException("method security denial");
        }

    }

}
