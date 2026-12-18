package ec.rehabelite.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * MEJ-18: the frontend names exactly the types of equipment of the backend, in the same order and with the same labels.
 * It reads {@code EQUIPMENT_TYPE_LABELS} of {@code frontend/src/app/shared/equipment/equipment-labels.ts}.
 */
class EquipmentTypeCatalogTests {

    private static final Path LABELS = Path.of("..", "frontend", "src", "app", "shared", "equipment",
            "equipment-labels.ts");
    private static final Pattern ENTRY = Pattern.compile("^\\s*([A-Z_]+): '([^']+)',$", Pattern.MULTILINE);

    @Test
    void theFrontendNamesEveryTypeOfTheBackend() throws IOException {
        String source = Files.readString(LABELS, StandardCharsets.UTF_8);
        int start = source.indexOf("EQUIPMENT_TYPE_LABELS");
        String block = source.substring(start, source.indexOf("};", start));

        List<String> declared = new ArrayList<>();
        Matcher matcher = ENTRY.matcher(block);
        while (matcher.find()) {
            declared.add(matcher.group(1) + "|" + matcher.group(2));
        }
        assertThat(declared).containsExactlyElementsOf(Arrays.stream(EquipmentType.values())
                .map(type -> type.name() + "|" + type.label()).toList());
    }

    @Test
    void theNewTypesOfTheClinicFollowTheOnesThatAlreadyExisted() {
        assertThat(Arrays.stream(EquipmentType.values()).map(Enum::name)).containsExactly("ELECTROTHERAPY",
                "ULTRASOUND", "LASER", "MAGNETOTHERAPY", "THERMOTHERAPY", "CRYOTHERAPY", "TRACTION", "PERCUSSION",
                "MASSAGER", "VIRTUAL_REALITY", "ROCHER_CAGE", "TREADMILL", "STATIONARY_BIKE");
    }

}
