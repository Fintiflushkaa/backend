package ru.feelo.calendar_integration_service.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.feelo.calendar_integration_service.infrastructure.persistence.GoogleOAuthStateEntity;
import ru.feelo.calendar_integration_service.infrastructure.persistence.GoogleOAuthStateRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GoogleOAuthStateServiceTest {
    @Mock GoogleOAuthStateRepository repository;

    @Test
    void consumesValidStateAndReturnsAssociatedUser() {
        UUID userId = UUID.randomUUID();
        GoogleOAuthStateEntity state = new GoogleOAuthStateEntity("state-value", userId, Instant.now().plusSeconds(60));
        when(repository.findByStateForUpdate("state-value")).thenReturn(Optional.of(state));

        var result = new GoogleOAuthStateService(repository).consume("state-value");

        assertTrue(result.valid());
        assertEquals(userId, result.userId());
        verify(repository).delete(state);
    }

    @Test
    void consumesExpiredStateSoItCannotBeReplayed() {
        GoogleOAuthStateEntity state = new GoogleOAuthStateEntity("expired-state", UUID.randomUUID(), Instant.now().minusSeconds(1));
        when(repository.findByStateForUpdate("expired-state")).thenReturn(Optional.of(state));

        var result = new GoogleOAuthStateService(repository).consume("expired-state");

        assertFalse(result.valid());
        verify(repository).delete(state);
    }
}
