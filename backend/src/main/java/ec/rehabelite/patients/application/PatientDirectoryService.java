package ec.rehabelite.patients.application;

import ec.rehabelite.catalogs.AddressFormatter;
import ec.rehabelite.catalogs.AddressView;
import ec.rehabelite.patients.ConsentType;
import ec.rehabelite.patients.PatientCard;
import ec.rehabelite.patients.PatientDirectory;
import ec.rehabelite.patients.PatientProfile;
import ec.rehabelite.patients.PatientRegistryCounts;
import ec.rehabelite.patients.PatientRegistryEntry;
import ec.rehabelite.patients.PatientRegistrySlice;
import ec.rehabelite.patients.PortalAccountFilter;
import ec.rehabelite.patients.domain.Passport;
import ec.rehabelite.patients.domain.Patient;
import ec.rehabelite.patients.domain.PatientConsentRepository;
import ec.rehabelite.patients.domain.PatientName;
import ec.rehabelite.patients.domain.PatientRepository;
import ec.rehabelite.patients.domain.ReimbursementForm;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.EmailAddress;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PatientDirectory} for the other modules, backed by the patient repository. */
@Service
@RequiredArgsConstructor
class PatientDirectoryService implements PatientDirectory {

    private final PatientRepository patientRepository;
    private final PatientConsentRepository consentRepository;
    private final AddressFormatter addressFormatter;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public Optional<PatientCard> find(Long patientId) {
        return patientRepository.findById(patientId).map(PatientDirectoryService::toCard);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PatientCard> findByPortalUser(Long userId) {
        return patientRepository.findByPortalUserId(userId).map(PatientDirectoryService::toCard);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PatientProfile> findProfile(Long patientId) {
        return patientRepository.findById(patientId).map(this::toProfile);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PatientCard> search(String query, Pageable pageable) {
        return patientRepository.search(query, pageable).map(PatientDirectoryService::toCard);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PatientCard> searchAmong(String query, Collection<Long> patientIds, Pageable pageable) {
        return patientRepository.searchAmong(query, patientIds, pageable).map(PatientDirectoryService::toCard);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, String> fullNames(Collection<Long> patientIds) {
        if (patientIds.isEmpty()) {
            return Map.of();
        }
        return patientRepository.findNamesByIdIn(patientIds).stream()
                .collect(Collectors.toMap(PatientName::getId,
                        name -> name.getFirstName() + " " + name.getLastName()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> findIdByNationalId(String nationalId) {
        return patientRepository.findByNationalId(nationalId).map(Patient::getId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> findIdByPassport(String country, String number) {
        if (country == null || number == null || country.isBlank() || number.isBlank()) {
            return Optional.empty();
        }
        return patientRepository.findByPassportCountryAndPassportNumber(Passport.normalizeCountry(country),
                Passport.normalizeNumber(number)).map(Patient::getId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> idsWithEmail(String email) {
        return email == null ? List.of() : patientRepository.findIdsByEmail(EmailAddress.normalize(email));
    }

    @Override
    @Transactional(readOnly = true)
    public PatientRegistrySlice registry(String query, PortalAccountFilter accounts, long offset, int limit) {
        long total = patientRepository.countSearch(query, accounts.withoutAccount(), accounts.accountIds());
        if (limit <= 0 || offset >= total) {
            return new PatientRegistrySlice(List.of(), total);
        }
        List<Patient> patients = patientRepository.searchSlice(query, accounts.withoutAccount(),
                accounts.accountIds(), offset, limit);
        // MEJ-16: the patients of the page that ever gave DATA_PROCESSING, in one statement
        Set<Long> gave = patients.isEmpty() ? Set.of() : consentRepository.patientsThatEverGave(
                patients.stream().map(Patient::getId).toList(), ConsentType.DATA_PROCESSING);
        LocalDate today = ClinicCalendar.today(clock);
        return new PatientRegistrySlice(patients.stream()
                .map(patient -> toRegistryEntry(patient, today, !gave.contains(patient.getId())))
                .toList(), total);
    }

    @Override
    @Transactional(readOnly = true)
    public PatientRegistryCounts registryCounts() {
        PatientRepository.RegistryCounts counts = patientRepository.countRegistry();
        return new PatientRegistryCounts(counts.getPatients(), counts.getWithoutPortal());
    }

    private static PatientCard toCard(Patient patient) {
        return new PatientCard(patient.getId(), patient.getNationalId(), patient.identification().label(),
                patient.getMedicalRecordNumber(), patient.getFirstName(), patient.getLastName(),
                patient.getBirthDate());
    }

    private static PatientRegistryEntry toRegistryEntry(Patient patient, LocalDate today, boolean neverGave) {
        LocalDate pendingSince = neverGave && !patient.isBlocked() ? ConsentService.registrationDay(patient) : null;
        return new PatientRegistryEntry(patient.getId(), patient.getNationalId(), patient.identification().label(),
                patient.getFirstName(), patient.getLastName(), patient.getEmail(), patient.getPhone(),
                !patient.isBlocked() && patient.needsCompletion(today),
                patient.getPortalUserId(), patient.isBlocked(), pendingSince,
                pendingSince == null ? null : ChronoUnit.DAYS.between(pendingSince, today));
    }

    private PatientProfile toProfile(Patient patient) {
        AddressView address = addressFormatter.view(patient.getAddress());
        return new PatientProfile(patient.getId(), patient.getNationalId(), patient.identification().label(),
                patient.getMedicalRecordNumber(),
                patient.getFirstName(), patient.getLastName(), patient.getBirthDate(), patient.getSex().name(),
                patient.getPhone(), patient.getEmail(), address.formatted(), address.complete(),
                patient.occupationText(), patient.getEducationLevel(), patient.getHasHealthInsurance(),
                patient.healthInsurerText(), ReimbursementForm.optionOf(patient.insurer()),
                patient.getAdmissionDate());
    }

}
