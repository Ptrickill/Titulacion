package ec.rehabelite.patients.application;

import ec.rehabelite.patients.domain.ConsentRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records a wrong consent code in a transaction of its own (MEJ-16): the acceptance that typed it answers 422 and
 * rolls back, but the attempt must stay counted.
 */
@Component
@RequiredArgsConstructor
class ConsentCodeAttempts {

    private final ConsentRequestRepository repository;

    /** @return the wrong codes typed for the request so far, this one included */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int recordFailure(Long requestId) {
        repository.incrementFailedAttempts(requestId);
        return repository.failedAttemptsOf(requestId);
    }

}
