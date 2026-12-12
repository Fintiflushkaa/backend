package ru.feelo.calendar_integration_service.dto;

import jakarta.validation.constraints.AssertTrue;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

public record GoogleCalendarEventDateTime(
        String dateTime,
        String date,
        String timeZone
) {
    @AssertTrue(message = "Exactly one of dateTime or date must be provided")
    public boolean isExactlyOneDateRepresentation() {
        boolean hasDateTime = dateTime != null && !dateTime.isBlank();
        boolean hasDate = date != null && !date.isBlank();
        return hasDateTime ^ hasDate;
    }

    @AssertTrue(message = "dateTime must be an ISO-8601 timestamp with an offset")
    public boolean isDateTimeValid() {
        if (dateTime == null || dateTime.isBlank()) return true;
        try {
            OffsetDateTime.parse(dateTime);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    @AssertTrue(message = "date must be an ISO-8601 calendar date")
    public boolean isDateValid() {
        if (date == null || date.isBlank()) return true;
        try {
            LocalDate.parse(date);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    @AssertTrue(message = "timeZone must be a valid IANA time-zone ID")
    public boolean isTimeZoneValid() {
        if (timeZone == null || timeZone.isBlank()) return true;
        try {
            ZoneId.of(timeZone);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }
}
