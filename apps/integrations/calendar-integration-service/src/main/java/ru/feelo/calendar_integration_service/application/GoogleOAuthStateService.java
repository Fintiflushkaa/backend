package ru.feelo.calendar_integration_service.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.feelo.calendar_integration_service.infrastructure.persistence.GoogleOAuthStateEntity;
import ru.feelo.calendar_integration_service.infrastructure.persistence.GoogleOAuthStateRepository;

import java.time.Instant;
import java.util.UUID;

@Service
public class GoogleOAuthStateService {
    public record Consumption(UUID userId, boolean valid) {}

    private final GoogleOAuthStateRepository stateRepository;

    public GoogleOAuthStateService(GoogleOAuthStateRepository stateRepository) {
        this.stateRepository = stateRepository;
    }

    /** Atomically locks and consumes a state; even an expired state is committed as consumed. */
    @Transactional
    public Consumption consume(String state) {
        GoogleOAuthStateEntity entity = stateRepository.findByStateForUpdate(state).orElse(null);
        if (entity == null) return new Consumption(null, false);
        UUID userId = entity.getUserId();
        boolean valid = entity.getExpiresAt().isAfter(Instant.now());
        stateRepository.delete(entity);
        return new Consumption(userId, valid);
    }
}
