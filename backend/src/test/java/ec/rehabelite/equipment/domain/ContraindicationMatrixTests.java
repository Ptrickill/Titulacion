package ec.rehabelite.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.shared.domain.EquipmentType;
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** MEJ-12 (D73): the matrix of contraindications by type of equipment and the normalized data of a unit. */
class ContraindicationMatrixTests {

    @Test
    void everyTypeHasItsRowAndTheUltrasoundIsAffectedByAllButTheNewOnesForWhichItWasNotValidated() {
        for (EquipmentType type : EquipmentType.values()) {
            assertThat(ContraindicationMatrix.affecting(type)).as(type.name()).isNotNull();
        }
        assertThat(ContraindicationMatrix.affecting(EquipmentType.ULTRASOUND))
                .isEqualTo(EnumSet.complementOf(EnumSet.of(Contraindication.ANTICOAGULATION,
                        Contraindication.EPILEPSY)));
        assertThat(ContraindicationMatrix.affecting(EquipmentType.CRYOTHERAPY))
                .containsExactly(Contraindication.IMPAIRED_SENSATION);
    }

    @Test
    void theNewTypesAndContraindicationsFollowTheMatrixToBeValidatedByTheClinic() {
        assertThat(ContraindicationMatrix.affecting(EquipmentType.PERCUSSION)).containsExactly(
                Contraindication.PREGNANCY, Contraindication.ACTIVE_CANCER, Contraindication.IMPAIRED_SENSATION,
                Contraindication.ANTICOAGULATION, Contraindication.DEEP_VEIN_THROMBOSIS);
        assertThat(ContraindicationMatrix.affecting(EquipmentType.MASSAGER)).containsExactly(
                Contraindication.ACTIVE_CANCER, Contraindication.IMPAIRED_SENSATION,
                Contraindication.ANTICOAGULATION, Contraindication.DEEP_VEIN_THROMBOSIS);
        assertThat(ContraindicationMatrix.affecting(EquipmentType.VIRTUAL_REALITY))
                .containsExactly(Contraindication.EPILEPSY);
        assertThat(ContraindicationMatrix.affecting(EquipmentType.ROCHER_CAGE)).isEmpty();
        assertThat(ContraindicationMatrix.affecting(EquipmentType.TREADMILL)).isEmpty();
        assertThat(ContraindicationMatrix.affecting(EquipmentType.STATIONARY_BIKE)).isEmpty();
        assertThat(ContraindicationMatrix.affecting(EquipmentType.ELECTROTHERAPY))
                .contains(Contraindication.DEEP_VEIN_THROMBOSIS, Contraindication.EPILEPSY)
                .doesNotContain(Contraindication.ANTICOAGULATION);
        assertThat(ContraindicationMatrix.affecting(EquipmentType.THERMOTHERAPY))
                .contains(Contraindication.DEEP_VEIN_THROMBOSIS);

        Set<Contraindication> patient = EnumSet.of(Contraindication.EPILEPSY, Contraindication.DEEP_VEIN_THROMBOSIS);
        assertThat(ContraindicationMatrix.warnings(EquipmentType.MASSAGER, patient))
                .containsExactly(Contraindication.DEEP_VEIN_THROMBOSIS);
        assertThat(ContraindicationMatrix.warnings(EquipmentType.TREADMILL, patient)).isEmpty();
    }

    @Test
    void theWarningsAreThePatientsContraindicationsThatAffectTheTypeInTheOrderOfTheCatalog() {
        Set<Contraindication> patient = EnumSet.of(Contraindication.IMPAIRED_SENSATION, Contraindication.PACEMAKER,
                Contraindication.METAL_IMPLANTS);

        assertThat(ContraindicationMatrix.warnings(EquipmentType.ELECTROTHERAPY, patient))
                .containsExactly(Contraindication.PACEMAKER, Contraindication.IMPAIRED_SENSATION);
        assertThat(ContraindicationMatrix.warnings(EquipmentType.LASER, patient)).isEmpty();
        assertThat(ContraindicationMatrix.warnings(EquipmentType.TRACTION, patient))
                .containsExactly(Contraindication.METAL_IMPLANTS);
        assertThat(ContraindicationMatrix.warnings(EquipmentType.MAGNETOTHERAPY, List.of())).isEmpty();
    }

    @Test
    void aUnitHasANameAndAnUpperCaseCode() {
        EquipmentUnitData data = new EquipmentUnitData("  Láser   de baja  potencia ", " las-01 ", EquipmentType.LASER);

        assertThat(data.name()).isEqualTo("Láser de baja potencia");
        assertThat(data.code()).isEqualTo("LAS-01");
        assertThatThrownBy(() -> new EquipmentUnitData(" ", "LAS-01", EquipmentType.LASER))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Indique el nombre del equipo, hasta 80 caracteres.");
        assertThatThrownBy(() -> new EquipmentUnitData("Láser", "L", EquipmentType.LASER))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> new EquipmentUnitData("Láser", "LAS 01", EquipmentType.LASER))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> new EquipmentUnitData("Láser", "LAS-01", null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Elija el tipo de equipo.");
    }

}
