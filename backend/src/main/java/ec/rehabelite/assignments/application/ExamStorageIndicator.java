package ec.rehabelite.assignments.application;

import ec.rehabelite.clinicalrecords.ExamStorage;
import ec.rehabelite.clinicalrecords.ExamStorage.ExamStorageUsage;
import ec.rehabelite.shared.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The storage the exam files take against their budget (MEJ-11, adjustment 2), for the operations director: only
 * totals, never exam or patient data, so it is not audited.
 */
@Service
@RequiredArgsConstructor
public class ExamStorageIndicator {

    private final ExamStorage examStorage;
    private final AppProperties properties;

    /**
     * @param usedPercent the used space over the budget, rounded down (it may go over 100)
     * @param alert the used space reached {@code app.exams.storage-alert-percent} of the budget
     */
    public record StorageStatus(long usedBytes, long files, long budgetBytes, int alertPercent, int usedPercent,
            boolean alert) {
    }

    public StorageStatus status() {
        ExamStorageUsage usage = examStorage.usage();
        long budget = properties.exams().storageBudget().toBytes();
        int alertPercent = properties.exams().storageAlertPercent();
        int usedPercent = (int) Math.min(Integer.MAX_VALUE, usage.usedBytes() * 100 / budget);
        return new StorageStatus(usage.usedBytes(), usage.files(), budget, alertPercent, usedPercent,
                usage.usedBytes() * 100 >= (long) alertPercent * budget);
    }

}
