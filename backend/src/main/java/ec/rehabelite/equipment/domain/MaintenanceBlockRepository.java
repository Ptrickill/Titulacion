package ec.rehabelite.equipment.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MaintenanceBlockRepository extends JpaRepository<MaintenanceBlock, Long> {

    /** The planned (not cancelled) blocks of the days, of every unit, by day and hour. */
    @Query("""
            SELECT b FROM MaintenanceBlock b
            WHERE b.cancelledAt IS NULL AND b.blockDate BETWEEN :from AND :to
            ORDER BY b.blockDate, b.startTime, b.unitId""")
    List<MaintenanceBlock> findPlannedBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** The planned blocks from that day on, of every unit (the catalog shows the upcoming ones). */
    @Query("""
            SELECT b FROM MaintenanceBlock b
            WHERE b.cancelledAt IS NULL AND b.blockDate >= :from
            ORDER BY b.blockDate, b.startTime""")
    List<MaintenanceBlock> findPlannedFrom(@Param("from") LocalDate from);

    /** Whether a planned block of the unit overlaps the window of that day ({@code [start, end)}). */
    @Query("""
            SELECT count(b) > 0 FROM MaintenanceBlock b
            WHERE b.unitId = :unitId AND b.cancelledAt IS NULL AND b.blockDate = :date
              AND b.startTime < :end AND b.endTime > :start""")
    boolean existsPlannedOverlap(@Param("unitId") Long unitId, @Param("date") LocalDate date,
            @Param("start") LocalTime start, @Param("end") LocalTime end);

}
