package ec.rehabelite.patients.domain;

import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.EmailAddress;
import ec.rehabelite.shared.domain.PersonAge;
import ec.rehabelite.shared.domain.PersonName;
import ec.rehabelite.shared.domain.PhoneNumber;
import ec.rehabelite.shared.domain.PostalAddress;
import ec.rehabelite.shared.domain.Sex;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Registered patient: admission and personal data only, never clinical data. The age is not stored; it is
 * calculated from the birth date ({@link #ageOn(LocalDate)}).
 */
@Entity
@Table(name = "patients")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Patient {

    public static final String ALREADY_LINKED = "El paciente ya tiene una cuenta de acceso al portal.";
    public static final String BORN_AFTER_ADMISSION =
            "La fecha de nacimiento no puede ser posterior a la fecha de ingreso.";
    public static final String NATIONAL_ID_FIXED = "La cédula registrada no se puede modificar.";
    public static final String NO_PASSPORT_AFTER_NATIONAL_ID =
            "Un paciente registrado con cédula no puede cambiar a pasaporte.";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Fixed-length char(10) column: the national ID always has exactly 10 digits. Null for a patient identified by a
     * passport (MEJ-15).
     */
    @Column(name = "national_id", length = 10)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String nationalId;

    /** MEJ-15: the national ID or a passport; exactly one of them is filled (ck_patients_identification). */
    @Enumerated(EnumType.STRING)
    @Column(name = "identification_type", nullable = false, length = 15)
    private IdentificationType identificationType;

    /** ISO 3166-1 alpha-3 code of the country that issued the passport; null with a national ID. */
    @Column(name = "passport_country", length = 3)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String passportCountry;

    /** 5 to 20 capital letters or digits; null with a national ID. */
    @Column(name = "passport_number", length = 20)
    private String passportNumber;

    @Column(name = "medical_record_number", nullable = false, length = 20)
    private String medicalRecordNumber;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Sex sex;

    /** Null only after an accepted erasure request (MEJ-06). */
    @Column(length = 20)
    private String phone;

    /**
     * Null after an accepted erasure request (MEJ-06) and, since MEJ-16, for a patient registered without email: the
     * consent is then the exception signed on paper, and the patient has no portal.
     */
    @Column(length = 254)
    private String email;

    /** Structured address (MEJ-03); only the reference for a patient registered before it. */
    @Embedded
    private PostalAddress address;

    /**
     * The free-text occupation registered before MEJ-14, kept as it was (V22 coded it into {@link #occupationCode}).
     * New patients leave it null; an accepted erasure request clears it.
     */
    @Column(length = 100)
    private String occupation;

    /** MEJ-14: null only after an accepted erasure request, or for a former text V22 could not code. */
    @Enumerated(EnumType.STRING)
    @Column(name = "occupation_code", length = 40)
    private Occupation occupationCode;

    /** The short text of {@link Occupation#OTHER} (MEJ-14); null with any other code. */
    @Column(name = "occupation_other", length = 60)
    private String occupationOther;

    /** Null only after an accepted erasure request (MEJ-06, V13). */
    @Column(name = "education_level", length = 50)
    private String educationLevel;

    /** "¿Tiene seguro de salud?" (MEJ-03); null only after an accepted erasure request (MEJ-06, V13). */
    @Column(name = "has_health_insurance")
    private Boolean hasHealthInsurance;

    /**
     * MEJ-17: the private insurer, only with health insurance; null without it, after an accepted erasure, or for a
     * patient with insurance registered before MEJ-17 ("Datos por completar" until the reception records it).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "health_insurer_code", length = 20)
    private HealthInsurer healthInsurerCode;

    /** The short text of {@link HealthInsurer#OTHER} (MEJ-17); null with any other insurer. */
    @Column(name = "health_insurer_other", length = 60)
    private String healthInsurerOther;

    /** The plan of {@link HealthInsurer#BMI_IGUALAS} (MEJ-17); null with any other insurer. */
    @Enumerated(EnumType.STRING)
    @Column(name = "health_plan_type", length = 15)
    private HealthPlanType healthPlanType;

    @Column(name = "ethnic_self_identification", length = 50)
    private String ethnicSelfIdentification;

    @Column(length = 50)
    private String religion;

    @Column(name = "admission_date", nullable = false)
    private LocalDate admissionDate;

    @Column(name = "portal_user_id")
    private Long portalUserId;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /**
     * When an accepted erasure request blocked the patient (MEJ-06): nobody edits it nor gives it new care or portal
     * access, and its contact data was cleared. The clinical record is kept. Null while not blocked.
     */
    @Column(name = "blocked_at")
    private Instant blockedAt;

    @Column(name = "blocked_by")
    private Long blockedBy;

    /** MEJ-20: when the patient last reviewed its own personal data in the portal; null until it does. */
    @Column(name = "personal_data_reviewed_at")
    private Instant personalDataReviewedAt;

    /**
     * MEJ-16: the legal representative, required for a patient under 15, who gives and revokes its consents (LOPDP art.
     * 21 and 24); null when the patient has none. Kept when an erasure request is accepted.
     */
    @Embedded
    private LegalRepresentative representative;

    /**
     * New patient identified by its national ID; the medical record number is the national ID, assigned here and
     * never by the client.
     *
     * @throws BusinessRuleException if the birth date is after the admission date
     */
    public static Patient register(String nationalId, LocalDate admissionDate, PersonalData data, Long createdBy,
            Instant now) {
        return register(PatientIdentification.nationalId(nationalId), nationalId, admissionDate, data, createdBy, now);
    }

    /**
     * New patient (MEJ-15) with its identification and the medical record number the server assigned: the national
     * ID, or EXT and a sequence for a passport.
     *
     * @throws BusinessRuleException if the birth date is after the admission date
     */
    public static Patient register(PatientIdentification identification, String medicalRecordNumber,
            LocalDate admissionDate, PersonalData data, Long createdBy, Instant now) {
        Patient patient = new Patient();
        patient.applyIdentification(identification);
        patient.medicalRecordNumber = medicalRecordNumber;
        patient.apply(admissionDate, data);
        patient.createdBy = createdBy;
        patient.createdAt = now;
        return patient;
    }

    /**
     * Replaces the admission date and the personal data (HU-06). The national ID and the medical record number
     * never change. Nothing is touched when the data is the same.
     *
     * @return whether something changed (and updatedBy/updatedAt were set)
     * @throws BusinessRuleException if the birth date is after the admission date
     */
    public boolean update(LocalDate admissionDate, PersonalData data, Long updatedBy, Instant now) {
        return update(null, admissionDate, data, updatedBy, now);
    }

    /**
     * Same as {@link #update(LocalDate, PersonalData, Long, Instant)}, and MEJ-15: a patient identified by a passport
     * may renew its passport or, once, take a national ID instead. Whether that change is allowed and unique is
     * decided by the caller ({@link #acceptsIdentification}); the medical record number never changes.
     *
     * @param identification the new identification, or null to keep it
     * @return whether something changed (and updatedBy/updatedAt were set)
     */
    public boolean update(PatientIdentification identification, LocalDate admissionDate, PersonalData data,
            Long updatedBy, Instant now) {
        boolean identificationChanged = identification != null && !identification.equals(identification());
        // personalData() capitalizes the stored names again: a name stored before MEJ-03 must still count as a change
        if (!identificationChanged && admissionDate.equals(this.admissionDate) && data.equals(personalData())
                && data.firstName().equals(firstName) && data.lastName().equals(lastName)) {
            return false;
        }
        if (identificationChanged) {
            if (!acceptsIdentification(identification)) {
                throw new BusinessRuleException(identificationChangeDenied(identification));
            }
            applyIdentification(identification);
        }
        apply(admissionDate, data);
        this.updatedBy = updatedBy;
        this.updatedAt = now;
        return true;
    }

    /**
     * Whether the identification may replace the current one (MEJ-15): the same one always; a patient with a national
     * ID never changes it; a patient with a passport may renew it or take a national ID.
     */
    public boolean acceptsIdentification(PatientIdentification identification) {
        return identification.equals(identification()) || identificationType == IdentificationType.PASSPORT;
    }

    private String identificationChangeDenied(PatientIdentification identification) {
        return identification.isPassport() ? NO_PASSPORT_AFTER_NATIONAL_ID : NATIONAL_ID_FIXED;
    }

    /** The message of why the identification cannot replace the current one, or null if it can (MEJ-15). */
    public String identificationProblem(PatientIdentification identification) {
        return acceptsIdentification(identification) ? null : identificationChangeDenied(identification);
    }

    public PatientIdentification identification() {
        return new PatientIdentification(identificationType, nationalId, passportCountry, passportNumber);
    }

    private void applyIdentification(PatientIdentification identification) {
        identificationType = identification.type();
        nationalId = identification.isPassport() ? null : identification.nationalId();
        passportCountry = identification.isPassport() ? identification.passportCountry() : null;
        passportNumber = identification.isPassport() ? identification.passportNumber() : null;
    }

    public PersonalData personalData() {
        return new PersonalData(firstName, lastName, birthDate, sex, phone, email, address, occupationCode,
                occupationOther, educationLevel, Boolean.TRUE.equals(hasHealthInsurance), insurer(),
                ethnicSelfIdentification, religion);
    }

    /** The private insurer (MEJ-17), or null without one. */
    public PatientInsurer insurer() {
        return PatientInsurer.of(healthInsurerCode, healthInsurerOther, healthPlanType);
    }

    /**
     * The insurer as shown (MEJ-17): its name, with the plan for BMI, or the text of "Otra"; null without one.
     */
    public String healthInsurerText() {
        PatientInsurer insurer = insurer();
        return insurer == null ? null : insurer.label();
    }

    private void apply(LocalDate admissionDate, PersonalData data) {
        if (data.birthDate().isAfter(admissionDate)) {
            throw new BusinessRuleException(BORN_AFTER_ADMISSION);
        }
        this.admissionDate = admissionDate;
        firstName = data.firstName();
        lastName = data.lastName();
        birthDate = data.birthDate();
        sex = data.sex();
        phone = data.phone();
        email = data.email();
        address = data.address();
        occupationCode = data.occupation();
        occupationOther = data.occupationOther();
        educationLevel = data.educationLevel();
        hasHealthInsurance = data.hasHealthInsurance();
        PatientInsurer insurer = data.insurer();
        healthInsurerCode = insurer == null ? null : insurer.insurer();
        healthInsurerOther = insurer == null ? null : insurer.other();
        healthPlanType = insurer == null ? null : insurer.planType();
        ethnicSelfIdentification = data.ethnicSelfIdentification();
        religion = data.religion();
    }

    /**
     * Data to complete, required when the patient is edited: an address registered before the structured address or
     * outside the lengths of MEJ-14 ({@link PostalAddress#followsRules}), a phone outside the rule of
     * {@link PhoneNumber} (MEJ-03) and, since MEJ-14, names, email or age (on the given day, today in the clinic)
     * outside their rules, or an occupation without a code or without the text of "Otra" and, since MEJ-17, a patient
     * with health insurance and no insurer.
     */
    public boolean needsCompletion(LocalDate today) {
        return !PostalAddress.followsRules(address) || !PhoneNumber.isValid(phone)
                || !PersonName.isValid(firstName) || !PersonName.isValid(lastName)
                || email != null && !EmailAddress.isValid(email)
                || !PersonAge.isWithin(birthDate, today, PersonAge.PATIENT_MIN_AGE)
                || occupationCode == null || !occupationCode.acceptsOther(occupationOther)
                || needsInsurer()
                || needsRepresentative(today) && representative == null;
    }

    /**
     * MEJ-20: the patient's own data that it can complete in the portal ({@link OwnPatientData}), as they stand now.
     */
    public OwnPatientData ownData() {
        return new OwnPatientData(phone, email, address, occupationCode, occupationOther, educationLevel,
                ethnicSelfIdentification, religion);
    }

    /**
     * MEJ-20: replaces only the data the patient completes by itself; nothing else of the patient changes. Nothing is
     * touched when it is the same.
     *
     * @return whether something changed (and updatedBy/updatedAt were set)
     */
    public boolean updateOwnData(OwnPatientData data, Long updatedBy, Instant now) {
        if (data.equals(ownData())) {
            return false;
        }
        phone = data.phone();
        email = data.email();
        address = data.address();
        occupationCode = data.occupation();
        occupationOther = data.occupationOther();
        educationLevel = data.educationLevel();
        ethnicSelfIdentification = data.ethnicSelfIdentification();
        religion = data.religion();
        this.updatedBy = updatedBy;
        this.updatedAt = now;
        return true;
    }

    /** MEJ-20: the patient reviewed its own data now, with or without changes. */
    public void markPersonalDataReviewed(Instant now) {
        personalDataReviewedAt = now;
    }

    /**
     * MEJ-20: whether the portal offers the review at login: never reviewed, or some data the patient can complete by
     * itself is missing or outside its rules (the rest of {@link #needsCompletion} is for the reception). A blocked
     * patient is never offered it: nothing of it can be edited.
     */
    public boolean ownDataReviewPending() {
        if (isBlocked()) {
            return false;
        }
        return personalDataReviewedAt == null || !PhoneNumber.isValid(phone) || !PostalAddress.followsRules(address)
                || email != null && !EmailAddress.isValid(email)
                || occupationCode == null || !occupationCode.acceptsOther(occupationOther)
                || educationLevel == null || educationLevel.isBlank();
    }

    /** MEJ-17: with health insurance, the insurer is required (patients registered before MEJ-17 have none). */
    private boolean needsInsurer() {
        PatientInsurer insurer = insurer();
        return Boolean.TRUE.equals(hasHealthInsurance) && (insurer == null || !insurer.isComplete());
    }

    /** MEJ-16: under 15 on the given day, its legal representative gives and revokes its consents (LOPDP art. 21). */
    public boolean needsRepresentative(LocalDate today) {
        return ageOn(today) < LegalRepresentative.CONSENT_AGE;
    }

    /**
     * Replaces the legal representative (MEJ-16), or removes it with null. Nothing is touched when it is the same.
     *
     * @return whether it changed (and updatedBy/updatedAt were set)
     */
    public boolean replaceRepresentative(LegalRepresentative representative, Long updatedBy, Instant now) {
        if (Objects.equals(representative, this.representative)) {
            return false;
        }
        this.representative = representative;
        if (id != null) {
            this.updatedBy = updatedBy;
            this.updatedAt = now;
        }
        return true;
    }

    /**
     * The occupation as shown: the label of its code, the text of "Otra" or, without a code (or "Otra" without its
     * text), the free text registered before MEJ-14; null after an accepted erasure request.
     */
    public String occupationText() {
        if (occupationCode == null || occupationCode == Occupation.OTHER && occupationOther == null) {
            return occupation;
        }
        return occupationCode == Occupation.OTHER ? occupationOther : occupationCode.label();
    }

    /** "First names last names", the name of the patient's portal account (MEJ-02: always derived from here). */
    public String fullName() {
        return firstName + " " + lastName;
    }

    /** Completed years on the given date. */
    public int ageOn(LocalDate date) {
        return Period.between(birthDate, date).getYears();
    }

    public boolean isBlocked() {
        return blockedAt != null;
    }

    /**
     * Accepted erasure request (MEJ-06): blocks the patient and clears its email, phone and address and, since the
     * adjustment delivered with MEJ-07, its occupation, education level, health insurance (since MEJ-17 with its
     * insurer, plan and text of "Otra"), ethnic self-identification and religion. Names, national ID, medical record
     * number, birth date, sex and admission date stay: they identify the clinical record the law requires to keep.
     * Irreversible.
     */
    public void blockAndClearPersonalData(Long blockedBy, Instant now) {
        email = null;
        phone = null;
        address = null;
        occupation = null;
        occupationCode = null;
        occupationOther = null;
        educationLevel = null;
        hasHealthInsurance = null;
        healthInsurerCode = null;
        healthInsurerOther = null;
        healthPlanType = null;
        ethnicSelfIdentification = null;
        religion = null;
        this.blockedBy = blockedBy;
        this.blockedAt = now;
        this.updatedBy = blockedBy;
        this.updatedAt = now;
    }

    /** Links the patient portal account; a patient has at most one. */
    public void linkPortalAccount(Long userId) {
        if (portalUserId != null) {
            throw new BusinessRuleException(ALREADY_LINKED);
        }
        portalUserId = userId;
    }

}
