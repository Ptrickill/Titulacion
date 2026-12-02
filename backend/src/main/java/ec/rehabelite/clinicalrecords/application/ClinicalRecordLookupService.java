package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.ClinicalRecordLookup;
import ec.rehabelite.clinicalrecords.OpenTreatment;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecordRepository;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository.OpenTreatmentRow;
import ec.rehabelite.clinicalrecords.domain.TreatmentStatus;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ClinicalRecordLookup} (MEJ-07). */
@Service
@RequiredArgsConstructor
class ClinicalRecordLookupService implements ClinicalRecordLookup {

    private final ClinicalRecordRepository recordRepository;
    private final TreatmentRepository treatmentRepository;

    @Override
    @Transactional(readOnly = true)
    public Set<Long> patientsWithRecord(Collection<Long> patientIds) {
        if (patientIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(recordRepository.findPatientIdsWithRecord(patientIds));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, OpenTreatment> openTreatments(Collection<Long> patientIds) {
        if (patientIds.isEmpty()) {
            return Map.of();
        }
        return treatmentRepository.findOpenTreatments(patientIds).stream()
                .collect(Collectors.toMap(OpenTreatmentRow::getPatientId, row -> new OpenTreatment(
                        row.getTreatmentId(), row.getStatus() == TreatmentStatus.IN_ASSESSMENT,
                        row.getResponsibleId())));
    }

}
