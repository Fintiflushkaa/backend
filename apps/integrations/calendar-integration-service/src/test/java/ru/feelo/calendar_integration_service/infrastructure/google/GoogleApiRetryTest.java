package ru.feelo.calendar_integration_service.infrastructure.google;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpServerErrorException;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class GoogleApiRetryTest {
    @Test
    void retriesTransientServerErrorAndReturnsSuccess() {
        GoogleApiRetry retry = new GoogleApiRetry(2);
        AtomicInteger calls = new AtomicInteger();
        String result = retry.execute(() -> {
            if (calls.incrementAndGet() == 1) {
                throw new HttpServerErrorException(HttpStatus.BAD_GATEWAY);
            }
            return "ok";
        });
        assertEquals("ok", result);
        assertEquals(2, calls.get());
    }

    @Test
    void doesNotRetryClientErrors() {
        GoogleApiRetry retry = new GoogleApiRetry(3);
        AtomicInteger calls = new AtomicInteger();
        assertThrows(IllegalArgumentException.class, () -> retry.execute(() -> {
            calls.incrementAndGet();
            throw new IllegalArgumentException("invalid input");
        }));
        assertEquals(1, calls.get());
    }
}
