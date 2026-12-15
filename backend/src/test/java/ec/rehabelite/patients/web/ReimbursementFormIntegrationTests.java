package ec.rehabelite.patients.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestPatients;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * MEJ-21 end to end: the physiotherapist prints the official blank reimbursement form of the patient's private insurer,
 * exactly as stored, inline and never cached; Saludsa, "Otra", no insurance, no insurer recorded and a blocked patient
 * have none (404); only the physiotherapist reads it.
 */
@AutoConfigureMockMvc
class ReimbursementFormIntegrationTests extends AbstractIntegrationTest {

    private static final String NO_FORM = "No hay una hoja de reembolso disponible para la aseguradora de este paciente.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private String physioToken;

    @BeforeEach
    void setUp() {
        physioToken = tokenOf(Role.PHYSIOTHERAPIST);
    }

    @Test
    void servesTheOfficialFormOfEachInsurerExactlyAsStored() throws Exception {
        expectForm(insured("CONFIAMED", null), "confiamed.pdf", "hoja-reembolso-confiamed.pdf");
        expectForm(insured("BMI_IGUALAS", "INDIVIDUAL"), "bmi-igualas-individual.pdf",
                "hoja-reembolso-bmi-igualas-individual.pdf");
        expectForm(insured("BMI_IGUALAS", "CORPORATE"), "bmi-igualas-corporate.pdf",
                "hoja-reembolso-bmi-igualas-corporativo.pdf");
        expectForm(insured("ECUASANITAS", null), "ecuasanitas.pdf", "hoja-reembolso-ecuasanitas.pdf");
        expectForm(insured("INMEDICAL", null), "inmedical.pdf", "hoja-reembolso-inmedical.pdf");
    }

    @Test
    void anInsurerWithoutFormOrAPatientWithoutInsurerHasNone() throws Exception {
        expectNoForm(insured("SALUDSA", null));

        Long other = TestPatients.insert(jdbc, "Lucía Fernanda", "Otra Vega");
        jdbc.update("""
                UPDATE patients SET has_health_insurance = true, health_insurer_code = 'OTHER',
                                    health_insurer_other = 'Aseguradora de Prueba'
                WHERE id = ?""", other);
        expectNoForm(other);

        // Without insurance, and with insurance but the insurer still to be recorded (before MEJ-17)
        Long uninsured = TestPatients.insert(jdbc, "Pedro Pablo", "Sin Seguro");
        jdbc.update("UPDATE patients SET has_health_insurance = false WHERE id = ?", uninsured);
        expectNoForm(uninsured);
        Long toRecord = TestPatients.insert(jdbc, "Sara Inés", "Por Registrar");
        jdbc.update("UPDATE patients SET has_health_insurance = true WHERE id = ?", toRecord);
        expectNoForm(toRecord);

        // An accepted erasure clears the insurer (MEJ-06): no form either
        Long blocked = insured("CONFIAMED", null);
        jdbc.update("""
                UPDATE patients SET blocked_at = now(), has_health_insurance = NULL, health_insurer_code = NULL
                WHERE id = ?""", blocked);
        expectNoForm(blocked);

        form(physioToken, 999_999_999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("El paciente no existe."));
    }

    @Test
    void onlyThePhysiotherapistReadsTheForm() throws Exception {
        Long patientId = insured("CONFIAMED", null);
        for (Role role : new Role[] {Role.ADMINISTRATOR, Role.OPERATIONS_DIRECTOR, Role.PATIENT}) {
            form(tokenOf(role), patientId).andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/patients/{id}/clinical-record/reimbursement-form", patientId))
                .andExpect(status().isUnauthorized());
    }

    private void expectForm(Long patientId, String resource, String fileName) throws Exception {
        byte[] body = form(physioToken, patientId)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + fileName + "\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy",
                        "sandbox; default-src 'none'; frame-ancestors 'none'"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(body).as(resource).isEqualTo(resource(resource));
    }

    private void expectNoForm(Long patientId) throws Exception {
        form(physioToken, patientId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value(NO_FORM));
    }

    private Long insured(String insurer, String planType) {
        Long patientId = TestPatients.insert(jdbc, "Lucía Fernanda", "Reembolso Vega");
        jdbc.update("""
                UPDATE patients SET has_health_insurance = true, health_insurer_code = ?, health_plan_type = ?
                WHERE id = ?""", insurer, planType, patientId);
        return patientId;
    }

    private ResultActions form(String token, Long patientId) throws Exception {
        return mockMvc.perform(get("/api/patients/{id}/clinical-record/reimbursement-form", patientId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private String tokenOf(Role role) {
        User user = userRepository.save(User.create("reembolso-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Usuario de prueba", role, null, Instant.now()));
        return tokenService.issue(user, Instant.now()).token();
    }

    private static byte[] resource(String file) throws IOException {
        try (InputStream in = new ClassPathResource("reimbursement-forms/" + file).getInputStream()) {
            return in.readAllBytes();
        }
    }

}
