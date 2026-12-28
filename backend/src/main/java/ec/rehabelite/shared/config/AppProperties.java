package ec.rehabelite.shared.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Application-specific settings under {@code app.*}, populated from the root .env file.
 * The application refuses to start if any constraint is violated.
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull InitialDirector initialDirector,
        @Valid @NotNull Cors cors,
        @Valid @NotNull Ai ai,
        DevSeed devSeed,
        @NotBlank String frontendUrl,
        @Valid @NotNull Mail mail,
        @Valid @DefaultValue Tokens tokens,
        @Valid @DefaultValue Clinic clinic,
        @Valid @NotNull ClinicalData clinicalData,
        @Valid @DefaultValue Session session,
        @Valid @DefaultValue Compliance compliance,
        @Valid @DefaultValue Appointments appointments,
        @Valid @DefaultValue Assessments assessments,
        @Valid @DefaultValue Exams exams,
        @Valid @DefaultValue Consents consents,
        @Valid @DefaultValue Proxies proxies) {

    /**
     * Base URL of the Angular application (APP_FRONTEND_URL), without the trailing slash: the emailed links
     * (MEJ-01) point to its public pages.
     */
    public String frontendBaseUrl() {
        return frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
    }

    public record Jwt(
            @NotBlank @Size(min = 32, message = "JWT_SECRET must be at least 32 characters long") String secret,
            @Positive long expirationMinutes) {
    }

    /**
     * Initial operations director (MEJ-05: INITIAL_DIRECTOR_EMAIL / INITIAL_DIRECTOR_PASSWORD), created at startup when
     * no active operations director exists. Both may be blank when one already exists.
     */
    public record InitialDirector(@Email String email, String password) {

        /** Never print the password, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "InitialDirector[email=" + (email == null || email.isBlank() ? "<blank>" : "<set>") + ", password="
                    + (password == null || password.isBlank() ? "<blank>" : "<set>") + "]";
        }

    }

    public record Cors(@NotEmpty List<String> allowedOrigins) {
    }

    /**
     * The AI summaries (HU-16): the Claude API key (ANTHROPIC_API_KEY; blank: the assistant answers that it is not
     * available, the rest of the application works), the model, the base URL, the timeout of a request, the output
     * limit (over 16000 tokens the request streams, so a long answer never hits the HTTP timeout) and the effort, sent
     * explicitly ({@code low}, {@code medium}, {@code high}, {@code xhigh} or {@code max}).
     */
    public record Ai(
            String anthropicApiKey,
            @DefaultValue("claude-opus-5-5") @NotBlank String model,
            @DefaultValue("https://api.anthropic.com") @NotBlank String baseUrl,
            @DefaultValue("150s") @NotNull Duration timeout,
            @DefaultValue("16000") @Min(1024) @Max(128000) int maxTokens,
            @DefaultValue("medium") @NotNull @Pattern(regexp = "low|medium|high|xhigh|max") String effort) {

        /** Whether there is a key: without it no request is ever sent. */
        public boolean configured() {
            return anthropicApiKey != null && !anthropicApiKey.isBlank();
        }

        /** Never print the key, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "Ai[anthropicApiKey=" + (configured() ? "<set>" : "<blank>") + ", model=" + model + ", baseUrl="
                    + baseUrl + ", timeout=" + timeout + ", maxTokens=" + maxTokens + ", effort=" + effort + "]";
        }

    }

    /**
     * Account emails (MEJ-01, TEC-16): the sender (MAIL_FROM) and how they leave. {@code transport} is
     * {@link MailTransport#SMTP} by default (MAIL_TRANSPORT empty or missing), with the server under spring.mail, or
     * {@link MailTransport#API} through the Resend HTTP API, which then needs RESEND_API_KEY.
     */
    public record Mail(
            @NotBlank @Email String from,
            MailTransport transport,
            @Valid @DefaultValue Resend resend) {

        public Mail {
            if (transport == null) {
                transport = MailTransport.SMTP;
            }
        }

        @AssertTrue(message = "MAIL_TRANSPORT=api needs RESEND_API_KEY")
        public boolean isApiKeyPresentForApi() {
            return transport != MailTransport.API || (resend != null && resend.apiKey() != null
                    && !resend.apiKey().isBlank());
        }

    }

    /** How the account emails leave (TEC-16). */
    public enum MailTransport {
        /** JavaMailSender and the SMTP server of spring.mail (Mailpit in development). */
        SMTP,
        /** Resend's HTTP API: Render's free plan blocks outbound SMTP ports. */
        API
    }

    /**
     * Resend email API (TEC-16), used only with {@code app.mail.transport=api}. The key comes from
     * RESEND_API_KEY; the base URL and the timeouts have defaults in application.yml.
     */
    public record Resend(
            String apiKey,
            @DefaultValue("https://api.resend.com") @NotBlank String baseUrl,
            @DefaultValue("5s") @NotNull Duration connectTimeout,
            @DefaultValue("10s") @NotNull Duration readTimeout) {

        /** Never print the key, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "Resend[apiKey=" + (apiKey == null || apiKey.isBlank() ? "<blank>" : "<set>") + ", baseUrl="
                    + baseUrl + ", connectTimeout=" + connectTimeout + ", readTimeout=" + readTimeout + "]";
        }

    }

    /**
     * Lifetime of the one-time account links (MEJ-01): 48 hours to activate an account, 1 hour to reset a password.
     */
    public record Tokens(
            @DefaultValue("48h") @NotNull Duration activationTtl,
            @DefaultValue("1h") @NotNull Duration resetTtl) {
    }

    /**
     * Clinic hours (MEJ-04): every slot of a physiotherapist's schedule lies between them. V8 fixes the widest hours,
     * 07:00 to 20:00 (ck_staff_schedule_slots_clinic_hours): these properties may narrow them, never widen them
     * (that needs a new migration), and the application does not start otherwise.
     */
    public record Clinic(
            @DefaultValue("07:00") @DateTimeFormat(pattern = "HH:mm") @NotNull LocalTime openingTime,
            @DefaultValue("20:00") @DateTimeFormat(pattern = "HH:mm") @NotNull LocalTime closingTime) {

        /** The bounds of ck_staff_schedule_slots_clinic_hours (V8). */
        public static final LocalTime EARLIEST_OPENING = LocalTime.of(7, 0);
        public static final LocalTime LATEST_CLOSING = LocalTime.of(20, 0);

        @AssertTrue(message = "app.clinic.opening-time must be before closing-time, both within 07:00 and 20:00")
        public boolean isWithinDatabaseBounds() {
            return openingTime == null || closingTime == null
                    || (!openingTime.isBefore(EARLIEST_OPENING) && !closingTime.isAfter(LATEST_CLOSING)
                            && openingTime.isBefore(closingTime));
        }

    }

    /**
     * Key of the clinical text encryption (MEJ-06): CLINICAL_DATA_KEY, 32 random bytes in Base64 (AES-256), and the
     * optional CLINICAL_DATA_PREVIOUS_KEYS, the keys used before a rotation, separated by commas, only to read what they
     * encrypted. The application does not start without a valid key. See docs/deployment/cifrado.md.
     */
    public record ClinicalData(
            @NotBlank(message = "CLINICAL_DATA_KEY is required: 32 random bytes in Base64") String key,
            String previousKeys) {

        public static final int KEY_BYTES = 32;

        @AssertTrue(message = "CLINICAL_DATA_KEY must be 32 bytes (AES-256) encoded in Base64")
        public boolean isKeyValid() {
            return key == null || key.isBlank() || isValidKey(key);
        }

        @AssertTrue(message = "Each key of CLINICAL_DATA_PREVIOUS_KEYS must be 32 bytes (AES-256) encoded in Base64")
        public boolean isPreviousKeysValid() {
            return previousKeyList().stream().allMatch(ClinicalData::isValidKey);
        }

        /** The previous keys, without blanks; none when the variable is empty. */
        public List<String> previousKeyList() {
            if (previousKeys == null || previousKeys.isBlank()) {
                return List.of();
            }
            return Arrays.stream(previousKeys.split(",")).map(String::strip).filter(k -> !k.isEmpty())
                    .toList();
        }

        public static boolean isValidKey(String key) {
            try {
                return Base64.getDecoder().decode(key.strip()).length == KEY_BYTES;
            } catch (IllegalArgumentException e) {
                return false;
            }
        }

        /** Never print a key, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "ClinicalData[key=" + (key == null || key.isBlank() ? "<blank>" : "<set>") + ", previousKeys="
                    + previousKeyList().size() + "]";
        }

    }

    /**
     * Session security (MEJ-06): the frontend closes a session after {@code idleTimeout} without activity, warning
     * {@code idleWarning} before. The hard limit is still the expiration of the JWT.
     */
    public record Session(
            @DefaultValue("15m") @NotNull Duration idleTimeout,
            @DefaultValue("2m") @NotNull Duration idleWarning) {

        @AssertTrue(message = "app.session.idle-warning must be shorter than app.session.idle-timeout")
        public boolean isWarningBeforeTimeout() {
            return idleTimeout == null || idleWarning == null
                    || (idleWarning.isPositive() && idleWarning.compareTo(idleTimeout) < 0);
        }

    }

    /**
     * The proxies in front of the application (TEC-21), as addresses or CIDR ranges: {@code trustedRanges}, the known
     * ones, and {@code extraRanges} (TRUSTED_PROXY_RANGES), those of a deployment. An address in them is never taken as
     * the client's. An invalid range stops the application at startup.
     */
    public record Proxies(@DefaultValue List<String> trustedRanges, @DefaultValue List<String> extraRanges) {

        List<String> allRanges() {
            return Stream.concat(trustedRanges.stream(), extraRanges.stream()).map(String::strip)
                    .filter(range -> !range.isEmpty()).toList();
        }

    }

    /**
     * Consents given by the patient (MEJ-16): a request emailed to the patient carries a code of 6 digits, typed at the
     * reception desk ({@code codeTtl}, 10 minutes, and {@code maxAttempts} wrong codes, 5), and a link
     * ({@code linkTtl}, 48 hours); at most {@code maxSendsPerHour} requests per patient and hour (3). The public link
     * pages stop answering an address after {@code maxInvalidLinks} unknown links (10) in {@code invalidLinkWindow}
     * (15 minutes).
     */
    public record Consents(
            @DefaultValue("10m") @NotNull Duration codeTtl,
            @DefaultValue("48h") @NotNull Duration linkTtl,
            @DefaultValue("5") @Positive int maxAttempts,
            @DefaultValue("3") @Positive int maxSendsPerHour,
            @DefaultValue("10") @Positive int maxInvalidLinks,
            @DefaultValue("15m") @NotNull Duration invalidLinkWindow) {
    }

    /**
     * Data protection (MEJ-06): days to answer a request of the data subject, shown as its due date. The legal term
     * is to be confirmed by the clinic (docs/compliance/lopdp.md).
     */
    public record Compliance(@DefaultValue("15") @Positive int requestResponseDays) {
    }

    /**
     * Appointments (MEJ-07): every appointment lasts {@code defaultDuration} (45 minutes), and the free slots of the
     * agenda start at the beginning of each schedule slot, in steps of that duration.
     */
    public record Appointments(@DefaultValue("45m") @NotNull Duration defaultDuration) {

        @AssertTrue(message = "app.appointments.default-duration must be between 5 minutes and 4 hours, in whole minutes")
        public boolean isDurationValid() {
            return defaultDuration == null || (defaultDuration.toMinutes() >= 5 && defaultDuration.toMinutes() <= 240
                    && defaultDuration.toSeconds() % 60 == 0);
        }

    }

    /**
     * The structured assessment (MEJ-08): the minimal important change of the scales without interpretation bands,
     * QuickDASH (8 points, Mintken et al. 2009) and LEFS (9 points, Binkley et al. 1999). Reference values to be
     * validated by the clinic ({@code docs/clinical/validacion-clinica.md}). Since MEJ-10, every how many completed
     * sessions to reassess when the plan of the treatment does not say it (6, from 1 to 30).
     */
    public record Assessments(
            @DefaultValue("8") @Positive BigDecimal quickDashMinimalImportantChange,
            @DefaultValue("9") @Positive BigDecimal lefsMinimalImportantChange,
            @DefaultValue("6") @Min(1) @Max(30) int reassessmentEvery) {
    }

    /**
     * The complementary exams (MEJ-11): the largest file accepted (8 MB), the longest side of an image after reducing it
     * (2000 px, JPEG quality 0.85), and the storage the clinic budgets for the files in the database (800 MB, the free
     * PostgreSQL of Render has 1 GB), with the share that raises the alert (80 %). Since TEC-20, images are decoded one
     * at a time and an upload waits at most {@code processingWait} (2 minutes) for its turn.
     */
    public record Exams(
            @DefaultValue("8MB") @NotNull DataSize maxFileSize,
            @DefaultValue("2000") @Min(200) @Max(10000) int maxImageSide,
            @DefaultValue("0.85") @DecimalMin("0.5") @DecimalMax("1.0") float jpegQuality,
            @DefaultValue("800MB") @NotNull DataSize storageBudget,
            @DefaultValue("80") @Min(1) @Max(100) int storageAlertPercent,
            @DefaultValue("2m") @NotNull Duration processingWait) {

        public Exams {
            if (processingWait != null && (processingWait.isNegative() || processingWait.isZero())) {
                throw new IllegalArgumentException("app.exams.processing-wait must be positive");
            }
        }
    }

    /** Synthetic development data (dev profile only, otherwise null): password of the seed accounts. */
    public record DevSeed(String password) {

        /** Never print the password, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "DevSeed[password=" + (password == null || password.isBlank() ? "<blank>" : "<set>") + "]";
        }

    }

}
