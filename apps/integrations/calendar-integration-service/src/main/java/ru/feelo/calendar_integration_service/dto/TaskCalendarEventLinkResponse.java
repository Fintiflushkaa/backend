package ru.feelo.calendar_integration_service.dto;

import java.time.Instant;
import java.util.UUID;

public record TaskCalendarEventLinkResponse(
        UUID taskId, String googleEventId, String calendarId, String htmlLink, String syncStatus, Instant updatedAt
) {}
