package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.PatientContraindications;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecordRepository;
import ec.rehabelite.clinicalrecords.domain.assessment.ClinicalBackground;
import ec.rehabelite.clinicalrecords.domain.assessment.ClinicalBackgroundRepository;
import java.util.EnumSet;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PatientContraindications} (MEJ-08, for MEJ-12): the contraindications answered Yes in the history. */
@Service
@RequiredArgsConstructor
class PatientContraindicationsService implements PatientContraindications {

    private final ClinicalRecordRepository recordRepository;
    private final ClinicalBackgroundRepository backgroundRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<PatientContraindicationView> of(Long patientId) {
        return recordRepository.findByPatientId(patientId).map(record -> new PatientContraindicationView(
                record.getId(), backgroundRepository.findByClinicalRecordId(record.getId())
                        .map(ClinicalBackground::data)
                        .map(data -> data.contraindications())
                        .orElse(EnumSet.noneOf(ec.rehabelite.clinicalrecords.Contraindication.class))));
    }

}
