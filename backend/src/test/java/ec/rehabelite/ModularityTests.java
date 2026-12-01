package ec.rehabelite;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModuleDependencies;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.core.DependencyType;
import org.springframework.modulith.docs.Documenter;

/**
 * Verifies that modules only use each other through their public API and that there are no cycles.
 */
class ModularityTests {

    private final ApplicationModules modules = ApplicationModules.of(BackendApplication.class);

    @Test
    void verifiesModularStructure() {
        modules.verify();
    }

    /**
     * TEC-17: auth and patients tell appointments about a deactivated physiotherapist or a patient that can no
     * longer receive care with events, so neither of them (nor staff) depends on appointments.
     */
    @Test
    void theOrphanAppointmentsGoOneWayFromAuthAndPatientsToAppointments() {
        for (String module : List.of("auth", "patients", "staff")) {
            assertThat(module(module).getDirectDependencies(modules).containsModuleNamed("appointments"))
                    .as("%s must not depend on appointments", module)
                    .isFalse();
        }
        ApplicationModuleDependencies listened = module("appointments")
                .getDirectDependencies(modules, DependencyType.EVENT_LISTENER);
        assertThat(listened.containsModuleNamed("auth")).isTrue();
        assertThat(listened.containsModuleNamed("patients")).isTrue();
    }

    /**
     * MEJ-08: the assessment reads the EVA of the sessions through TreatmentSessionFacts, which clinicalrecords declares
     * and sessions implements, so clinicalrecords never depends on sessions; nobody but sessions, portal, reports,
     * assignments and appointments depends on clinicalrecords.
     */
    @Test
    void clinicalRecordsNeverDependsOnSessions() {
        assertThat(module("clinicalrecords").getDirectDependencies(modules).containsModuleNamed("sessions"))
                .isFalse();
        assertThat(module("sessions").getDirectDependencies(modules).containsModuleNamed("clinicalrecords"))
                .isTrue();
    }

    @Test
    void writesModuleDocumentation() {
        new Documenter(modules).writeDocumentation();
    }

    private ApplicationModule module(String name) {
        return modules.getModuleByName(name).orElseThrow();
    }

}
