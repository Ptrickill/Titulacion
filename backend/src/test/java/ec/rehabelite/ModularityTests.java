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

    /**
     * MEJ-10: a session registered from an appointment marks it attended through AppointmentAttendance, and "Mi
     * agenda" asks sessions which appointments already have a session through AppointmentSessionLinks, which
     * appointments declares and sessions implements: sessions depends on appointments, never the other way round.
     */
    @Test
    void sessionsUsesAppointmentsOneWay() {
        assertThat(module("sessions").getDirectDependencies(modules).containsModuleNamed("appointments")).isTrue();
        assertThat(module("appointments").getDirectDependencies(modules).containsModuleNamed("sessions")).isFalse();
    }

    /**
     * MEJ-12: the equipment learns about cancelled and rescheduled appointments through AppointmentLifecycle, which
     * appointments declares and equipment implements, and reads the patient's contraindications and the plan through
     * clinicalrecords; sessions reads the units through EquipmentUnits. None of appointments, clinicalrecords, staff,
     * auth nor patients depends on equipment.
     */
    @Test
    void theEquipmentDependsOnTheAppointmentsNeverTheOtherWayRound() {
        assertThat(module("equipment").getDirectDependencies(modules).containsModuleNamed("appointments")).isTrue();
        assertThat(module("sessions").getDirectDependencies(modules).containsModuleNamed("equipment")).isTrue();
        for (String module : List.of("appointments", "clinicalrecords", "staff", "auth", "patients")) {
            assertThat(module(module).getDirectDependencies(modules).containsModuleNamed("equipment"))
                    .as("%s must not depend on equipment", module)
                    .isFalse();
        }
    }

    /**
     * HU-16 (D97): the AI summaries read the treatment, its sessions and the patient's consent through their public
     * ports; no module depends on aisummary (HU-17 will show the approved summaries in the clinical export through a
     * port that sessions declares and aisummary implements).
     */
    @Test
    void nobodyDependsOnTheAiSummaries() {
        for (String module : List.of("clinicalrecords", "sessions", "patients")) {
            assertThat(module("aisummary").getDirectDependencies(modules).containsModuleNamed(module))
                    .as("aisummary reads %s", module).isTrue();
        }
        modules.stream().filter(module -> !module.getIdentifier().toString().equals("aisummary")).forEach(module ->
                assertThat(module.getDirectDependencies(modules).containsModuleNamed("aisummary"))
                        .as("%s must not depend on aisummary", module.getIdentifier().toString())
                        .isFalse());
    }

    @Test
    void writesModuleDocumentation() {
        new Documenter(modules).writeDocumentation();
    }

    private ApplicationModule module(String name) {
        return modules.getModuleByName(name).orElseThrow();
    }

}
