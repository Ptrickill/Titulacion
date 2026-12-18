package ec.rehabelite.equipment.domain;

import ec.rehabelite.shared.domain.EquipmentType;
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The data of a unit of equipment (MEJ-12), normalized: the name without extra spaces (up to 80 characters) and the
 * code in upper case, 2 to 20 letters, digits or hyphens, starting with a letter or a digit (e.g. US-01). Anything else
 * is a 400 in Spanish.
 */
public record EquipmentUnitData(String name, String code, EquipmentType type) {

    private static final Pattern CODE = Pattern.compile("[A-Z0-9][A-Z0-9-]{1,19}");

    public EquipmentUnitData {
        name = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        code = code == null ? "" : code.strip().toUpperCase(Locale.ROOT);
        if (name.isEmpty() || name.length() > 80) {
            throw new InvalidRequestException("Indique el nombre del equipo, hasta 80 caracteres.");
        }
        if (!CODE.matcher(code).matches()) {
            throw new InvalidRequestException(
                    "El código admite de 2 a 20 letras, dígitos o guiones y empieza con una letra o un dígito "
                            + "(por ejemplo, US-01).");
        }
        if (type == null) {
            throw new InvalidRequestException("Elija el tipo de equipo.");
        }
    }

}
