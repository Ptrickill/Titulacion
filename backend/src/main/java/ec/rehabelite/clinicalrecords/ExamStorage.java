package ec.rehabelite.clinicalrecords;

/**
 * The space the exam files take in the database (MEJ-11, adjustment 2), for the operations director's indicator. Only
 * totals: no exam, patient or file data.
 */
public interface ExamStorage {

    ExamStorageUsage usage();

    /**
     * @param usedBytes what the {@code exam_files} table takes, with its indexes and TOAST storage
     * @param files how many files are stored
     */
    record ExamStorageUsage(long usedBytes, long files) {
    }

}
