package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.ClinicalRecordLookup;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecordRepository;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository;
import ec.rehabelite.clinicalrecords.domain.TreatmentRepository.ActiveTreatmentId;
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
    public Map<Long, Long> activeTreatments(Collection<Long> patientIds) {
        if (patientIds.isEmpty()) {
            return Map.of();
        }
        return treatmentRepository.findActiveTreatmentIds(patientIds).stream()
                .collect(Collectors.toMap(ActiveTreatmentId::getPatientId, ActiveTreatmentId::getTreatmentId));
    }

}
