package ru.feelo.calendar_integration_service.application;

import org.springframework.stereotype.Service;

import ru.feelo.calendar_integration_service.dto.GoogleCalendarEventsResponse;
import ru.feelo.calendar_integration_service.infrastructure.google.GoogleCalendarClient;
import ru.feelo.calendar_integration_service.dto.GoogleCalendarEvent;
import ru.feelo.calendar_integration_service.dto.GoogleCalendarEventRequest;
import ru.feelo.calendar_integration_service.dto.TaskCalendarEventLinkResponse;
import ru.feelo.calendar_integration_service.infrastructure.persistence.TaskCalendarEventEntity;
import ru.feelo.calendar_integration_service.infrastructure.persistence.TaskCalendarEventRepository;
import org.springframework.transaction.annotation.Transactional;
import java.util.NoSuchElementException;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.util.UUID;

@Service
public class GoogleCalendarEventService {

    private final GoogleCalendarClient googleCalendarClient;
    private final GoogleOAuthService googleOAuthService;
    private final TaskCalendarEventRepository taskEventRepository;

    public GoogleCalendarEventService(
            GoogleCalendarClient googleCalendarClient,
            GoogleOAuthService googleOAuthService,
            TaskCalendarEventRepository taskEventRepository
    ) {
        this.googleCalendarClient = googleCalendarClient;
        this.googleOAuthService = googleOAuthService;
        this.taskEventRepository = taskEventRepository;
    }

    public GoogleCalendarEventsResponse getEvents(
            UUID userId,
            Instant timeMin,
            Instant timeMax
    ) {
        // Получаем действующий токен пользователя
        String accessToken =
                googleOAuthService.getValidAccessToken(userId);

        // Получаем события из Google Calendar
        return googleCalendarClient.listEvents(
                accessToken,
                timeMin,
                timeMax
        );
    }
    public GoogleCalendarEvent createEvent(
            UUID userId,
            GoogleCalendarEventRequest event
    ) {
        String accessToken =
                googleOAuthService.getValidAccessToken(userId);

        return googleCalendarClient.createEvent(
                accessToken,
                event
        );
    }
    public GoogleCalendarEvent updateEvent(
            UUID userId,
            String eventId,
            GoogleCalendarEventRequest event
    ) {
        String accessToken =
                googleOAuthService.getValidAccessToken(userId);

        return googleCalendarClient.updateEvent(
                accessToken,
                eventId,
                event
        );
    }
    public void deleteEvent(
            UUID userId,
            String eventId
    ) {
        String accessToken =
                googleOAuthService.getValidAccessToken(userId);

        googleCalendarClient.deleteEvent(
                accessToken,
                eventId
        );
    }
    /** Creates one Google event per FEELO task; repeated calls update the linked event. */
    @Transactional
    public TaskCalendarEventLinkResponse createOrUpdateTaskEvent(
            UUID userId, UUID taskId, GoogleCalendarEventRequest event
    ) {
        String accessToken = googleOAuthService.getValidAccessToken(userId);
        TaskCalendarEventEntity link = taskEventRepository.findByUserIdAndTaskId(userId, taskId).orElse(null);

        if (link == null) {
            GoogleCalendarEvent created = googleCalendarClient.createEvent(accessToken, event);
            requireGoogleEventId(created);
            try {
                link = taskEventRepository.saveAndFlush(new TaskCalendarEventEntity(
                        userId, taskId, created.id(), created.htmlLink()));
            } catch (RuntimeException persistenceFailure) {
                // Compensate if Google accepted the create but the local transaction could not persist the link.
                try {
                    googleCalendarClient.deleteEvent(accessToken, created.id());
                } catch (RuntimeException cleanupFailure) {
                    persistenceFailure.addSuppressed(cleanupFailure);
                }
                throw persistenceFailure;
            }
        } else {
            try {
                GoogleCalendarEvent updated = googleCalendarClient.updateEvent(
                        accessToken, link.getGoogleEventId(), event);
                requireGoogleEventId(updated);
                link.updateGoogleEvent(updated.id(), updated.htmlLink());
                link = taskEventRepository.saveAndFlush(link);
            } catch (HttpClientErrorException.NotFound ex) {
                // The event may have been deleted directly in Google Calendar; recreate it and repair the link.
                GoogleCalendarEvent recreated = googleCalendarClient.createEvent(accessToken, event);
                requireGoogleEventId(recreated);
                link.updateGoogleEvent(recreated.id(), recreated.htmlLink());
                try {
                    link = taskEventRepository.saveAndFlush(link);
                } catch (RuntimeException persistenceFailure) {
                    try {
                        googleCalendarClient.deleteEvent(accessToken, recreated.id());
                    } catch (RuntimeException cleanupFailure) {
                        persistenceFailure.addSuppressed(cleanupFailure);
                    }
                    throw persistenceFailure;
                }
            }
        }
        return toLinkResponse(link);
    }

    private void requireGoogleEventId(GoogleCalendarEvent event) {
        if (event == null || event.id() == null || event.id().isBlank()) {
            throw new IllegalStateException("Google Calendar did not return an event ID");
        }
    }

    @Transactional(readOnly = true)
    public TaskCalendarEventLinkResponse getTaskEventLink(UUID userId, UUID taskId) {
        return taskEventRepository.findByUserIdAndTaskId(userId, taskId)
                .map(this::toLinkResponse)
                .orElseThrow(() -> new NoSuchElementException("No Google Calendar event is linked to this FEELO task"));
    }

    @Transactional
    public void deleteTaskEvent(UUID userId, UUID taskId) {
        TaskCalendarEventEntity link = taskEventRepository.findByUserIdAndTaskId(userId, taskId)
                .orElseThrow(() -> new NoSuchElementException("No Google Calendar event is linked to this FEELO task"));
        String accessToken = googleOAuthService.getValidAccessToken(userId);
        try {
            googleCalendarClient.deleteEvent(accessToken, link.getGoogleEventId());
        } catch (HttpClientErrorException.NotFound ignored) {
            // Already removed in Google Calendar; remove the stale local link too.
        }
        taskEventRepository.delete(link);
    }

    private TaskCalendarEventLinkResponse toLinkResponse(TaskCalendarEventEntity link) {
        return new TaskCalendarEventLinkResponse(link.getTaskId(), link.getGoogleEventId(),
                link.getCalendarId(), link.getHtmlLink(), link.getSyncStatus(), link.getUpdatedAt());
    }

}