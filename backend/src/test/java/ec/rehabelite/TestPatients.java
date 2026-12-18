package ec.rehabelite;

import ec.rehabelite.patients.ConsentType;
import ec.rehabelite.patients.application.LegalTextCatalog;
import ec.rehabelite.shared.domain.ClinicCalendar;
import java.time.Clock;
import java.time.LocalDate;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Synthetic patients for integration tests, inserted with SQL (faster than POST /api/patients and without an
 * audit entry). As in HU-05, the medical record number is the national ID; national IDs are unique in the run (see
 * {@link #uniqueNationalId}) and carry a valid Ecuadorian check digit (modulo 10). MEJ-06: they get a valid DATA_PROCESSING consent, so they may receive
 * care, unless they are inserted with {@link #insertWithoutConsent}.
 */
public final class TestPatients {

    private static final LegalTextCatalog LEGAL_TEXTS = new LegalTextCatalog();
    /** Version in force of the consent texts, for the bodies of POST /api/patients and the consents. */
    public static final String DATA_PROCESSING_VERSION = LEGAL_TEXTS.currentVersion(ConsentType.DATA_PROCESSING);
    public static final String EMAIL_COMMUNICATIONS_VERSION =
            LEGAL_TEXTS.currentVersion(ConsentType.EMAIL_COMMUNICATIONS);

    /** Bases of nine digits: province 01–24, third digit 0–5 and six digits. */
    private static final long NATIONAL_ID_BASES = 24L * 6 * 1_000_000;
    /** Shared by the JVM, from a random offset: two calls never get the same base in a run. */
    private static final AtomicLong NEXT_NATIONAL_ID = new AtomicLong(
            ThreadLocalRandom.current().nextLong(NATIONAL_ID_BASES));
    /**
     * Coprime with {@link #NATIONAL_ID_BASES} (not a multiple of 2, 3 or 5), so multiplying by it modulo the bases is
     * a permutation: the IDs stay unique, and consecutive ones do not share their first digits (a search by the
     * beginning of the national ID finds the test's own patient on the first page).
     */
    private static final long NATIONAL_ID_SPREAD = 88_996_331L;

    private TestPatients() {
    }

    /** Inserts a patient with a valid DATA_PROCESSING consent and returns its id. */
    public static Long insert(JdbcTemplate jdbc, String firstName, String lastName) {
        Long patientId = insertWithoutConsent(jdbc, firstName, lastName);
        grantConsent(jdbc, patientId, "DATA_PROCESSING");
        return patientId;
    }

    /** Inserts a patient without consents ("Consentimiento pendiente", MEJ-06) and returns its id. */
    public static Long insertWithoutConsent(JdbcTemplate jdbc, String firstName, String lastName) {
        String nationalId = uniqueNationalId();
        return jdbc.queryForObject("""
                INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                      phone, email, province_code, canton_code, parish_code, main_street,
                                      cross_street, address_reference, occupation_code, education_level,
                                      has_health_insurance, admission_date)
                VALUES (?, ?, ?, ?, DATE '1985-04-12', 'FEMALE', '0990000000', 'paciente@rehabelite.test',
                        '17', '1701', '170156', 'Calle de prueba', 'Calle secundaria de prueba', 'Referencia de prueba',
                        'TEACHER', 'Superior', false, ?)
                RETURNING id""", Long.class, nationalId, nationalId, firstName, lastName, today());
    }

    /**
     * Today in the clinic (Quito), the admission date of the inserted patients: the database's CURRENT_DATE is the
     * date in UTC, a day later in the evening of Quito, and an admission date may be at most 5 days old (MEJ-14).
     */
    public static LocalDate today() {
        return ClinicCalendar.today(Clock.systemUTC());
    }

    /** A signed consent of the type in force (DATA_PROCESSING or EMAIL_COMMUNICATIONS), with SQL. */
    public static void grantConsent(JdbcTemplate jdbc, Long patientId, String type) {
        jdbc.update("""
                INSERT INTO patient_consents (patient_id, consent_type, text_version, channel)
                VALUES (?, ?, ?, 'PHYSICAL_SIGNATURE')""", patientId, type,
                LEGAL_TEXTS.currentVersion(ConsentType.valueOf(type)));
    }

    /** MEJ-16: a patient without email, whose paper signature and revocation the reception records. */
    public static void clearEmail(JdbcTemplate jdbc, Long patientId) {
        jdbc.update("UPDATE patients SET email = NULL WHERE id = ?", patientId);
    }

    public static String nationalIdOf(JdbcTemplate jdbc, Long patientId) {
        return jdbc.queryForObject("SELECT national_id FROM patients WHERE id = ?", String.class, patientId);
    }

    /**
     * A national ID that no other call returns in the same run, for patients and staff alike (the national ID is unique
     * among both): province 01–24, third digit 0–5 (natural person) and six digits taken from a counter of the JVM that
     * starts at a random offset and is spread by a permutation, plus the modulo 10 check digit. Random IDs could repeat
     * in the shared database.
     */
    public static String uniqueNationalId() {
        long counter = Math.floorMod(NEXT_NATIONAL_ID.getAndIncrement(), NATIONAL_ID_BASES);
        // Both factors are below 2^28: the product fits in a long
        long base = counter * NATIONAL_ID_SPREAD % NATIONAL_ID_BASES;
        String digits = "%02d%d%06d".formatted(base / 6_000_000 + 1, base / 1_000_000 % 6, base % 1_000_000);
        return digits + checkDigit(digits);
    }

    static int checkDigit(String firstNineDigits) {
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            int product = Character.digit(firstNineDigits.charAt(i), 10) * (i % 2 == 0 ? 2 : 1);
            sum += product > 9 ? product - 9 : product;
        }
        return (10 - sum % 10) % 10;
    }

}
