package ec.rehabelite.sessions.domain;

import ec.rehabelite.sessions.domain.SoapDetails.HomeExercisePrescription;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.envers.Audited;

/** A home exercise of a SOAP session (MEJ-10), from its template, with its dose. */
@Entity
@Table(name = "therapy_session_home_exercises")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TherapySessionHomeExercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "therapy_session_id", nullable = false)
    private TherapySession session;

    @Column(name = "exercise_code", nullable = false, length = 40)
    private String exerciseCode;

    @Column(nullable = false)
    private int sets;

    @Column(nullable = false)
    private int repetitions;

    @Column(name = "times_per_day", nullable = false)
    private int timesPerDay;

    TherapySessionHomeExercise(TherapySession session, HomeExercisePrescription exercise) {
        this.session = session;
        this.exerciseCode = exercise.code();
        this.sets = exercise.sets();
        this.repetitions = exercise.repetitions();
        this.timesPerDay = exercise.timesPerDay();
    }

    HomeExercisePrescription data() {
        return new HomeExercisePrescription(exerciseCode, sets, repetitions, timesPerDay);
    }

}
