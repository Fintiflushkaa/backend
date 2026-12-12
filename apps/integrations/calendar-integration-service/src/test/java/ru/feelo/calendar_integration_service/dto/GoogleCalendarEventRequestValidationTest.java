package ru.feelo.calendar_integration_service.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class GoogleCalendarEventRequestValidationTest {
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void acceptsValidTimedEvent() {
        var request = new GoogleCalendarEventRequest("Planning", null, null,
                new GoogleCalendarEventDateTime("2026-11-25T10:00:00Z", null, "UTC"),
                new GoogleCalendarEventDateTime("2026-11-25T11:00:00Z", null, "UTC"));
        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void rejectsEndBeforeStart() {
        var request = new GoogleCalendarEventRequest("Planning", null, null,
                new GoogleCalendarEventDateTime("2026-11-25T11:00:00Z", null, null),
                new GoogleCalendarEventDateTime("2026-11-25T10:00:00Z", null, null));
        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void rejectsMixedAllDayAndTimedValues() {
        var request = new GoogleCalendarEventRequest("Planning", null, null,
                new GoogleCalendarEventDateTime("2026-11-25T10:00:00Z", null, null),
                new GoogleCalendarEventDateTime(null, "2026-11-25", null));
        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void rejectsInvalidDateAndTimeZone() {
        var request = new GoogleCalendarEventRequest("Planning", null, null,
                new GoogleCalendarEventDateTime(null, "2026-02-30", "Not/AZone"),
                new GoogleCalendarEventDateTime(null, "2026-03-01", "UTC"));
        Set<String> messages = validator.validate(request).stream()
                .map(v -> v.getMessage()).collect(Collectors.toSet());
        assertTrue(messages.size() >= 1);
    }

    @Test
    void rejectsBothDateAndDateTimeOnOneEndpoint() {
        var request = new GoogleCalendarEventRequest("Planning", null, null,
                new GoogleCalendarEventDateTime("2026-11-25T10:00:00Z", "2026-11-25", null),
                new GoogleCalendarEventDateTime("2026-11-25T11:00:00Z", null, null));
        assertFalse(validator.validate(request).isEmpty());
    }
}
