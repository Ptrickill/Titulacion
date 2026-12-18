package ec.rehabelite.sessions.domain;

import ec.rehabelite.sessions.domain.SoapDetails.Measurement;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

/** A key measurement of a SOAP session (MEJ-10): range of motion or strength, by side. */
@Entity
@Table(name = "therapy_session_measurements")
@Audited
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TherapySessionMeasurement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "therapy_session_id", nullable = false)
    private TherapySession session;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MeasurementKind kind;

    @Column(nullable = false, length = 40)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private MeasurementSide side;

    @Column(name = "measured_value", nullable = false)
    private int measuredValue;

    TherapySessionMeasurement(TherapySession session, Measurement measurement) {
        this.session = session;
        this.kind = measurement.kind();
        this.code = measurement.code();
        this.side = measurement.side();
        this.measuredValue = measurement.value();
    }

    Measurement data() {
        return new Measurement(kind, code, side, measuredValue);
    }

}
