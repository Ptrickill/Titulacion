package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.ClinicalRecordLookup;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecordRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ClinicalRecordLookup} (MEJ-07). */
@Service
@RequiredArgsConstructor
class ClinicalRecordLookupService implements ClinicalRecordLookup {

    private final ClinicalRecordRepository recordRepository;

    @Override
    @Transactional(readOnly = true)
    public Set<Long> patientsWithRecord(Collection<Long> patientIds) {
        if (patientIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(recordRepository.findPatientIdsWithRecord(patientIds));
    }

}
