package ru.feelo.calendar_integration_service.infrastructure.google;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.util.function.Supplier;

/** Bounded retry for idempotent Google Calendar requests only. */
@Component
public class GoogleApiRetry {
    private final int maxAttempts;

    public GoogleApiRetry(@Value("${google.api.retry.max-attempts:3}") int maxAttempts) {
        this.maxAttempts = Math.max(1, Math.min(maxAttempts, 5));
    }

    public <T> T execute(Supplier<T> operation) {
        int attempt = 1;
        while (true) {
            try {
                return operation.get();
            } catch (RestClientResponseException ex) {
                if (!isTransient(ex) || attempt >= maxAttempts) throw ex;
                pause(retryDelayMillis(ex, attempt));
            } catch (ResourceAccessException ex) {
                if (attempt >= maxAttempts) throw ex;
                pause(backoffMillis(attempt));
            }
            attempt++;
        }
    }

    public void executeVoid(Runnable operation) {
        execute(() -> { operation.run(); return null; });
    }

    private boolean isTransient(RestClientResponseException ex) {
        int status = ex.getStatusCode().value();
        return status == 429 || status >= 500;
    }

    private long retryDelayMillis(RestClientResponseException ex, int attempt) {
        String retryAfter = ex.getResponseHeaders() == null ? null
                : ex.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER);
        if (retryAfter != null) {
            try {
                return Math.max(0, Math.min(5_000, Long.parseLong(retryAfter.trim()) * 1_000));
            } catch (NumberFormatException ignored) {
                // Google may omit Retry-After or provide an HTTP date; use bounded backoff.
            }
        }
        return backoffMillis(attempt);
    }

    private long backoffMillis(int attempt) {
        return Math.min(2_000, 250L * (1L << Math.min(attempt - 1, 3)));
    }

    private void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to retry Google Calendar request", ex);
        }
    }
}
