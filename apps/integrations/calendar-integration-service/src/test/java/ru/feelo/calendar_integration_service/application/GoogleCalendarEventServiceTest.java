package ru.feelo.calendar_integration_service.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.feelo.calendar_integration_service.dto.GoogleCalendarEvent;
import ru.feelo.calendar_integration_service.dto.GoogleCalendarEventDateTime;
import ru.feelo.calendar_integration_service.dto.GoogleCalendarEventRequest;
import ru.feelo.calendar_integration_service.infrastructure.google.GoogleCalendarClient;
import ru.feelo.calendar_integration_service.infrastructure.persistence.TaskCalendarEventEntity;
import ru.feelo.calendar_integration_service.infrastructure.persistence.TaskCalendarEventRepository;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GoogleCalendarEventServiceTest {
    @Mock GoogleCalendarClient googleClient;
    @Mock GoogleOAuthService oauthService;
    @Mock TaskCalendarEventRepository repository;

    private GoogleCalendarEventService service() {
        return new GoogleCalendarEventService(googleClient, oauthService, repository);
    }

    private GoogleCalendarEventRequest request() {
        return new GoogleCalendarEventRequest("FEELO task", null, null,
                new GoogleCalendarEventDateTime("2026-11-25T10:00:00Z", null, "UTC"),
                new GoogleCalendarEventDateTime("2026-11-25T11:00:00Z", null, "UTC"));
    }

    @Test
    void createsGoogleEventAndPersistsTaskLink() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        when(oauthService.getValidAccessToken(userId)).thenReturn("access-token");
        when(repository.findByUserIdAndTaskId(userId, taskId)).thenReturn(Optional.empty());
        when(googleClient.createEvent("access-token", request()))
                .thenReturn(new GoogleCalendarEvent("google-1", "FEELO task", null, null, "https://calendar.google.com/event", "confirmed", null, null));
        when(repository.saveAndFlush(any(TaskCalendarEventEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var result = service().createOrUpdateTaskEvent(userId, taskId, request());

        assertEquals(taskId, result.taskId());
        assertEquals("google-1", result.googleEventId());
        verify(repository).saveAndFlush(any(TaskCalendarEventEntity.class));
        verify(googleClient, never()).deleteEvent(anyString(), anyString());
    }

    @Test
    void compensatesRemoteCreateWhenLocalPersistenceFails() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        when(oauthService.getValidAccessToken(userId)).thenReturn("access-token");
        when(repository.findByUserIdAndTaskId(userId, taskId)).thenReturn(Optional.empty());
        when(googleClient.createEvent("access-token", request()))
                .thenReturn(new GoogleCalendarEvent("google-orphan", "FEELO task", null, null, null, "confirmed", null, null));
        when(repository.saveAndFlush(any(TaskCalendarEventEntity.class)))
                .thenThrow(new IllegalStateException("database unavailable"));

        assertThrows(IllegalStateException.class,
                () -> service().createOrUpdateTaskEvent(userId, taskId, request()));
        verify(googleClient).deleteEvent("access-token", "google-orphan");
    }
}
