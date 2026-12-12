package ru.feelo.calendar_integration_service.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

public record GoogleCalendarEventRequest(
        @NotBlank String summary,
        String description,
        String location,
        @NotNull @Valid GoogleCalendarEventDateTime start,
        @NotNull @Valid GoogleCalendarEventDateTime end
) {
    @AssertTrue(message = "Start and end must use the same date/dateTime representation and end must be after start")
    public boolean isIntervalValid() {
        if (start == null || end == null) return true; // @NotNull reports the missing values.
        boolean startTimed = start.dateTime() != null && !start.dateTime().isBlank();
        boolean endTimed = end.dateTime() != null && !end.dateTime().isBlank();
        boolean startDated = start.date() != null && !start.date().isBlank();
        boolean endDated = end.date() != null && !end.date().isBlank();
        if (startTimed != endTimed || startDated != endDated || startTimed == startDated) return false;
        try {
            if (startTimed) {
                return OffsetDateTime.parse(end.dateTime()).isAfter(OffsetDateTime.parse(start.dateTime()));
            }
            return LocalDate.parse(end.date()).isAfter(LocalDate.parse(start.date()));
        } catch (DateTimeParseException ex) {
            // The nested date-time validators report the more precise format error.
            return true;
        }
    }
}
