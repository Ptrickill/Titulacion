package ec.rehabelite.appointments;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Test extension of the appointments' lifecycle (TEC-17): records what it hears, so the tests check that every
 * cancellation (by the reception or by the system) and every rescheduling reaches the extensions. Registered with
 * {@code @Import} from {@code AbstractIntegrationTest}, never as a scanned component (the throwaway backend of the
 * screenshots runs with the test classpath). It records the appointments of every test: each test looks only for its
 * own ids.
 */
public class RecordingAppointmentLifecycle implements AppointmentLifecycle {

    private final List<Long> cancelled = new CopyOnWriteArrayList<>();
    private final List<RescheduledAppointment> rescheduled = new CopyOnWriteArrayList<>();

    @Override
    public void cancelled(Collection<Long> appointmentIds) {
        cancelled.addAll(appointmentIds);
    }

    @Override
    public int rescheduled(RescheduledAppointment change) {
        rescheduled.add(change);
        return 0;
    }

    public List<Long> cancelled() {
        return List.copyOf(cancelled);
    }

    public List<RescheduledAppointment> rescheduled() {
        return List.copyOf(rescheduled);
    }

}
