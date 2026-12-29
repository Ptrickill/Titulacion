package ec.rehabelite.auth.config;

import static org.springframework.security.config.Customizer.withDefaults;

import ec.rehabelite.auth.application.ActiveAccountTokenValidator;
import ec.rehabelite.auth.application.JwtClaims;
import ec.rehabelite.shared.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless security: every request needs a valid HS256 JWT (issued by POST /api/auth/login) except login, the
 * account links (activate, forgot-password, reset-password, confirm-email), the privacy notice (MEJ-06), health and the
 * OpenAPI documentation. The token's "role" claim becomes the ROLE_&lt;role&gt; authority and
 * {@link RoleAccessRules} decides which roles may use each API area. Failures answer a Spanish problem
 * response: 401 without a valid token (or with the token of an inactive account), 403 (audited as
 * ACCESS_DENIED) for a role outside the area.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    /** Login and the emailed account links (MEJ-01, MEJ-02, MEJ-22), which are used without a session. */
    private static final String[] PUBLIC_AUTH_ENDPOINTS = {
        "/api/auth/login", "/api/auth/activate", "/api/auth/forgot-password", "/api/auth/reset-password",
        "/api/auth/confirm-email", "/api/auth/activation/lookup"
    };

    private static final String[] PUBLIC_DOCUMENTATION = {
        "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**"
    };

    /** MEJ-06: the privacy notice is public, linked from the login page. */
    static final String PUBLIC_PRIVACY_NOTICE = "/api/legal/privacy-notice";

    /** MEJ-16: the texts of the consents are public, shown by the page of the emailed consent link. */
    static final String PUBLIC_CONSENT_TEXTS = "/api/legal/consents";

    /** MEJ-22: the terms of the staff are public, like the other legal texts. */
    static final String PUBLIC_STAFF_TERMS = "/api/legal/staff-terms";

    /** MEJ-16 (D21): the page of the emailed consent link reads it and accepts with it, without a session. */
    private static final String[] PUBLIC_CONSENT_LINK = {
        "/api/consent-requests/lookup", "/api/consent-requests/acceptance"
    };

    /**
     * MEJ-06: the API only answers JSON and files, so its content may load nothing and be framed by nobody. Swagger UI
     * is a page with its own scripts and styles.
     */
    static final String API_CONTENT_SECURITY_POLICY = "default-src 'none'; frame-ancestors 'none'";
    static final String DOCUMENTATION_CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-ancestors 'none'";
    /**
     * MEJ-11: an exam file is served as an opaque document: even opened directly, no script, form or plugin of it runs.
     */
    static final String FILE_CONTENT_SECURITY_POLICY = "sandbox; default-src 'none'; frame-ancestors 'none'";
    static final java.util.regex.Pattern EXAM_FILE =
            java.util.regex.Pattern.compile("^/api/patients/[^/]+/clinical-record/exams/[^/]+/files/[^/]+$");
    /** MEJ-21: the official reimbursement form is served like an exam file. */
    static final java.util.regex.Pattern REIMBURSEMENT_FORM =
            java.util.regex.Pattern.compile("^/api/patients/[^/]+/clinical-record/reimbursement-form$");
    static final String PERMISSIONS_POLICY = "camera=(), microphone=(), geolocation=()";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
            ProblemDetailAuthenticationEntryPoint authenticationEntryPoint,
            AuditingAccessDeniedHandler accessDeniedHandler) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // MEJ-06: X-Content-Type-Options, X-Frame-Options and HSTS (only on HTTPS requests: behind the
                // Render proxy, X-Forwarded-Proto) are Spring Security's defaults; the rest is set here
                .headers(h -> h
                        .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy", PERMISSIONS_POLICY))
                        .addHeaderWriter((request, response) -> response.setHeader("Content-Security-Policy",
                                contentSecurityPolicy(request.getRequestURI()))))
                .authorizeHttpRequests(a -> {
                    a.requestMatchers(HttpMethod.POST, PUBLIC_AUTH_ENDPOINTS).permitAll()
                            .requestMatchers(HttpMethod.GET, PUBLIC_PRIVACY_NOTICE, PUBLIC_CONSENT_TEXTS,
                                    PUBLIC_STAFF_TERMS).permitAll()
                            .requestMatchers(HttpMethod.POST, PUBLIC_CONSENT_LINK).permitAll()
                            .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                            .requestMatchers(PUBLIC_DOCUMENTATION).permitAll()
                            .requestMatchers("/error").permitAll();
                    for (RoleAccessRules.Rule rule : RoleAccessRules.RULES) {
                        var matcher = rule.method() == null
                                ? a.requestMatchers(rule.pathPattern())
                                : a.requestMatchers(rule.method(), rule.pathPattern());
                        matcher.hasAnyRole(rule.roleNames());
                    }
                    a.anyRequest().authenticated();
                })
                .oauth2ResourceServer(o -> o
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
        return http.build();
    }

    static boolean isDocumentation(String path) {
        return path.startsWith("/swagger-ui") || path.startsWith("/v3/api-docs");
    }

    static String contentSecurityPolicy(String path) {
        if (isDocumentation(path)) {
            return DOCUMENTATION_CONTENT_SECURITY_POLICY;
        }
        return EXAM_FILE.matcher(path).matches() || REIMBURSEMENT_FORM.matcher(path).matches()
                ? FILE_CONTENT_SECURITY_POLICY : API_CONTENT_SECURITY_POLICY;
    }

    private static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(JwtClaims.ROLE);
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    /** Signature, expiry and issuer first; only then the account lookup (HU-03: inactive accounts get 401). */
    @Bean
    JwtDecoder jwtDecoder(AppProperties properties, ActiveAccountTokenValidator activeAccountValidator) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey(properties))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        OAuth2TokenValidator<Jwt> standard = JwtValidators.createDefaultWithIssuer(JwtClaims.ISSUER);
        decoder.setJwtValidator(token -> {
            OAuth2TokenValidatorResult result = standard.validate(token);
            return result.hasErrors() ? result : activeAccountValidator.validate(token);
        });
        return decoder;
    }

    @Bean
    JwtEncoder jwtEncoder(AppProperties properties) {
        return NimbusJwtEncoder.withSecretKey(secretKey(properties)).algorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(properties.cors().allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    private static SecretKey secretKey(AppProperties properties) {
        return new SecretKeySpec(properties.jwt().secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

}
