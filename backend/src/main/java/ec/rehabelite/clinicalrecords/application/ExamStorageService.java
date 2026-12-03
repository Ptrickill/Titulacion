package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.ExamStorage;
import ec.rehabelite.clinicalrecords.domain.exam.ExamFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ExamStorage}: two statements, the size of the table and the number of files. */
@Service
@RequiredArgsConstructor
class ExamStorageService implements ExamStorage {

    private final ExamFileRepository fileRepository;

    @Override
    @Transactional(readOnly = true)
    public ExamStorageUsage usage() {
        return new ExamStorageUsage(fileRepository.storageBytes(), fileRepository.countFiles());
    }

}
