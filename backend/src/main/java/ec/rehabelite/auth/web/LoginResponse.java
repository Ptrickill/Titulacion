package ec.rehabelite.auth.web;

import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.LoginResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Duration;
import java.time.Instant;

@Schema(description = "Token de acceso y datos del usuario autenticado")
record LoginResponse(
        @Schema(description = "JWT firmado con HS256; enviarlo en la cabecera Authorization: Bearer <token>")
        String token,

        @Schema(description = "Tipo de token", example = "Bearer")
        String tokenType,

        @Schema(description = "Fecha y hora de expiración del token (UTC)", example = "2026-10-28T15:30:00Z")
        Instant expiresAt,

        UserSummary user,

        @Schema(description = "MEJ-06: la sesión se cierra tras este tiempo sin actividad (segundos, "
                + "app.session.idle-timeout); el límite máximo sigue siendo expiresAt", example = "900")
        long idleTimeoutSeconds,

        @Schema(description = "MEJ-06: segundos antes del cierre por inactividad en que se avisa (app.session.idle-warning)",
                example = "120")
        long idleWarningSeconds,

        @Schema(description = "MEJ-22 (D160): la cuenta es del personal y no aceptó la versión vigente de las "
                + "condiciones de uso y confidencialidad; la interfaz las pide antes de seguir "
                + "(POST /api/users/me/staff-terms)", example = "false")
        boolean staffTermsPending) {

    static final String BEARER = "Bearer";

    static LoginResponse from(LoginResult result, Duration idleTimeout, Duration idleWarning,
            boolean staffTermsPending) {
        return new LoginResponse(result.token(), BEARER, result.expiresAt(),
                new UserSummary(result.userId(), result.email(), result.fullName(), result.role()),
                idleTimeout.toSeconds(), idleWarning.toSeconds(), staffTermsPending);
    }

    @Schema(description = "Usuario autenticado")
    record UserSummary(
            @Schema(example = "1") Long id,
            @Schema(example = "fisioterapeuta@rehabelite.ec") String email,
            @Schema(example = "María José Andrade Paz") String fullName,
            Role role) {
    }

}
