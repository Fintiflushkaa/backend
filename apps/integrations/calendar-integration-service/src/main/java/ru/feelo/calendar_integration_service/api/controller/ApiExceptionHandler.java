package ru.feelo.calendar_integration_service.api.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import java.time.Instant;
import java.util.NoSuchElementException;

@RestControllerAdvice
public class ApiExceptionHandler {
    public record ApiError(String code, String message, Instant timestamp) {}

    @ExceptionHandler(NoSuchElementException.class)
    ResponseEntity<ApiError> notFound(NoSuchElementException ex) {
        return response(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", ex.getMessage());
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentNotValidException.class,
            HttpMessageNotReadableException.class})
    ResponseEntity<ApiError> badRequest(Exception ex) {
        String message = ex instanceof MethodArgumentNotValidException validation
                ? validation.getBindingResult().getFieldErrors().stream()
                    .map(error -> error.getField() + ": " + error.getDefaultMessage())
                    .distinct().findFirst().orElse("Request validation failed")
                : ex instanceof IllegalArgumentException ? ex.getMessage() : "Request body is malformed";
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", message);
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<ApiError> conflict(IllegalStateException ex) {
        return response(HttpStatus.CONFLICT, "INTEGRATION_STATE_ERROR", ex.getMessage());
    }

    @ExceptionHandler(HttpClientErrorException.class)
    ResponseEntity<ApiError> googleClientError(HttpClientErrorException ex) {
        int googleStatus = ex.getStatusCode().value();
        HttpStatus status = googleStatus == 404 ? HttpStatus.NOT_FOUND
                : googleStatus == 429 ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.BAD_GATEWAY;
        String code = googleStatus == 401 || googleStatus == 403
                ? "GOOGLE_AUTHORIZATION_ERROR" : googleStatus == 429
                ? "GOOGLE_RATE_LIMITED" : "GOOGLE_API_ERROR";
        return response(status, code, "Google Calendar rejected the request (HTTP " + googleStatus + ")");
    }

    @ExceptionHandler(HttpServerErrorException.class)
    ResponseEntity<ApiError> googleServerError(HttpServerErrorException ex) {
        return response(HttpStatus.BAD_GATEWAY, "GOOGLE_SERVICE_UNAVAILABLE", "Google Calendar is temporarily unavailable");
    }

    @ExceptionHandler(ResourceAccessException.class)
    ResponseEntity<ApiError> connectionError(ResourceAccessException ex) {
        return response(HttpStatus.GATEWAY_TIMEOUT, "GOOGLE_CONNECTION_ERROR", "Could not connect to Google Calendar");
    }

    private ResponseEntity<ApiError> response(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ApiError(code, message, Instant.now()));
    }
}
