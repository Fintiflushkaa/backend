package ru.feelo.calendar_integration_service.infrastructure.google;

import org.junit.jupiter.api.Test;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;

class GoogleTokenEncryptorTest {
    private final GoogleTokenEncryptor encryptor = new GoogleTokenEncryptor(
            Base64.getEncoder().encodeToString("01234567890123456789012345678901".getBytes()));

    @Test
    void encryptsAndDecryptsToken() {
        String encrypted = encryptor.encrypt("refresh-token-value");
        assertNotEquals("refresh-token-value", encrypted);
        assertEquals("refresh-token-value", encryptor.decrypt(encrypted));
    }

    @Test
    void usesDifferentIvForEachEncryption() {
        String first = encryptor.encrypt("same-token");
        String second = encryptor.encrypt("same-token");
        assertNotEquals(first, second);
        assertEquals("same-token", encryptor.decrypt(first));
        assertEquals("same-token", encryptor.decrypt(second));
    }
}
