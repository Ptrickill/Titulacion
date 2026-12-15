package ec.rehabelite.staff.web;

import ec.rehabelite.auth.AccountStatus;
import ec.rehabelite.auth.AccountSummary;
import ec.rehabelite.auth.Role;
import ec.rehabelite.catalogs.AddressFormatter;
import ec.rehabelite.catalogs.AddressView;
import ec.rehabelite.shared.domain.Sex;
import ec.rehabelite.staff.domain.StaffRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;

/**
 * MEJ-20: the staff member's own data. The editable part (phone, email and address) next to what only the operations
 * director changes, read-only here: national ID, names, birth date, sex, role and the status of the account.
 */
@Schema(description = "Datos personales del propio miembro del personal (MEJ-20)")
record OwnStaffDataResponse(
        @Schema(description = "Cédula (solo lectura; null si aún no se registró)", example = "1710034065")
        String nationalId,
        @Schema(description = "Nombres (solo lectura)") String firstName,
        @Schema(description = "Apellidos (solo lectura)") String lastName,
        @Schema(description = "Fecha de nacimiento (solo lectura)") LocalDate birthDate,
        @Schema(description = "Sexo (solo lectura)") Sex sex,
        @Schema(description = "Rol (solo lectura)") Role role,
        @Schema(description = "Estado de la cuenta (solo lectura)") AccountStatus accountStatus,
        @Schema(description = "Hay un correo nuevo esperando su confirmación") boolean emailChangePending,
        String phone,
        String email,
        AddressView address,
        @Schema(description = "Última revisión de los datos por la persona, o null") Instant reviewedAt,
        @Schema(description = "Se ofrece revisar los datos al ingresar: nunca se revisaron o falta el teléfono, el "
                + "correo o la dirección") boolean reviewPending) {

    static OwnStaffDataResponse of(StaffRecord record, AccountSummary account, AddressFormatter addressFormatter) {
        return new OwnStaffDataResponse(record.getNationalId(), record.getFirstName(), record.getLastName(),
                record.getBirthDate(), record.getSex(), account == null ? null : account.role(),
                account == null ? null : account.status(), account != null && account.emailChangePending(),
                record.getPhone(), record.getEmail(), addressFormatter.view(record.getAddress()),
                record.getPersonalDataReviewedAt(), record.ownDataReviewPending());
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "OwnStaffDataResponse[...]";
    }

}
