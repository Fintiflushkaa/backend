
package ru.feelo.calendar_integration_service.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.client.RestClientResponseException;

import ru.feelo.calendar_integration_service.dto.GoogleTokenResponse;
import ru.feelo.calendar_integration_service.infrastructure.google.GoogleOAuthClient;
import ru.feelo.calendar_integration_service.infrastructure.google.GoogleTokenEncryptor;
import ru.feelo.calendar_integration_service.infrastructure.persistence.GoogleOAuthCredentialEntity;
import ru.feelo.calendar_integration_service.infrastructure.persistence.GoogleOAuthCredentialRepository;
import ru.feelo.calendar_integration_service.infrastructure.persistence.GoogleOAuthStateEntity;
import ru.feelo.calendar_integration_service.infrastructure.persistence.GoogleOAuthStateRepository;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@Service
public class GoogleOAuthService {

    private final GoogleOAuthClient googleOAuthClient;
    private final GoogleOAuthCredentialRepository credentialRepository;
    private final GoogleOAuthStateRepository stateRepository;
    private final GoogleOAuthStateService stateService;

    @Value("${google.oauth.client-id}")
    private String clientId;

    @Value("${google.oauth.redirect-uri}")
    private String redirectUri;

    @Value("${google.oauth.scope}")
    private String scope;

    private final GoogleTokenEncryptor tokenEncryptor;

    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${google.oauth.state-ttl-seconds:600}")
    private long stateTtlSeconds;

    public GoogleOAuthService(
            GoogleOAuthClient googleOAuthClient,
            GoogleOAuthCredentialRepository credentialRepository,
            GoogleOAuthStateRepository stateRepository,
            GoogleTokenEncryptor tokenEncryptor,
            GoogleOAuthStateService stateService) {

        this.googleOAuthClient = googleOAuthClient;
        this.credentialRepository = credentialRepository;
        this.stateRepository = stateRepository;
        this.tokenEncryptor = tokenEncryptor;
        this.stateService = stateService;
    }

    @Transactional
    public String generateAuthorizationUrl(UUID userId) {
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);

        String state = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(randomBytes);

        stateRepository.deleteByExpiresAtBefore(Instant.now());
        stateRepository.save(new GoogleOAuthStateEntity(state, userId,
                Instant.now().plusSeconds(stateTtlSeconds)));

        return UriComponentsBuilder
                .fromUriString("https://accounts.google.com/o/oauth2/v2/auth")
                .queryParam("client_id", clientId)
                .queryParam("redirect_uri", redirectUri)
                .queryParam("response_type", "code")
                .queryParam("scope", scope)
                .queryParam("access_type", "offline")
                .queryParam("prompt", "consent")
                .queryParam("include_granted_scopes", "true")
                .queryParam("state", state)
                .build()
                .encode()
                .toUriString();
    }

    public void cancelAuthorization(String state) {
        if (state != null && !state.isBlank()) {
            stateService.consume(state);
        }
    }

    @Transactional
    public void completeAuthorization(String code, String state) {
        if (code == null || code.isBlank() || state == null || state.isBlank()) {
            throw new IllegalArgumentException("Invalid or expired OAuth state");
        }
        // The state is consumed in a separate committed transaction, even if it is expired.
        GoogleOAuthStateService.Consumption consumption = stateService.consume(state);
        if (!consumption.valid()) {
            throw new IllegalArgumentException("Invalid or expired OAuth state");
        }
        UUID userId = consumption.userId();

        GoogleTokenResponse tokens =
                googleOAuthClient.exchangeCodeForTokens(code);

        if (tokens == null || tokens.accessToken() == null) {
            throw new IllegalStateException(
                    "Google did not return an access token"
            );
        }

        GoogleOAuthCredentialEntity credential =
                credentialRepository.findByUserId(userId)
                        .orElseGet(GoogleOAuthCredentialEntity::new);

        credential.setUserId(userId);
        credential.setAccessToken(
                tokenEncryptor.encrypt(tokens.accessToken())
        );

        if (tokens.refreshToken() != null
                && !tokens.refreshToken().isBlank()) {
            credential.setRefreshToken(
                    tokenEncryptor.encrypt(tokens.refreshToken())
            );
        }

        if (tokens.expiresIn() != null) {
            credential.setExpiresAt(
                    Instant.now().plusSeconds(tokens.expiresIn())
            );
        }

        credential.setScope(tokens.scope());

        credentialRepository.save(credential);
    }

    @Transactional(noRollbackFor = GoogleAuthorizationExpiredException.class)
    public String getValidAccessToken(UUID userId) {
        // Serialize refreshes for one user so concurrent API calls do not race on a rotating refresh token.
        GoogleOAuthCredentialEntity credential =
                credentialRepository.findByUserIdForUpdate(userId)
                        .orElseThrow(() -> new IllegalStateException(
                                "Google Calendar is not connected"
                        ));

        Instant now = Instant.now();

        // Если токен ещё действует больше минуты, расшифровываем и возвращаем его.
        if (credential.getExpiresAt() != null
                && credential.getExpiresAt().isAfter(now.plusSeconds(60))) {
            return tokenEncryptor.decrypt(credential.getAccessToken());
        }

        // Расшифровываем refresh token перед отправкой в Google.
        String encryptedRefreshToken = credential.getRefreshToken();

        if (encryptedRefreshToken == null || encryptedRefreshToken.isBlank()) {
            throw new IllegalStateException(
                    "Google refresh token is missing. Reconnect your calendar."
            );
        }

        String refreshToken = tokenEncryptor.decrypt(encryptedRefreshToken);

        GoogleTokenResponse tokens;

        try {
            tokens = googleOAuthClient.refreshAccessToken(refreshToken);

        } catch (RestClientResponseException e) {
            String responseBody = e.getResponseBodyAsString();

            if (responseBody.contains("invalid_grant")) {
                credentialRepository.deleteByUserId(userId);

                throw new GoogleAuthorizationExpiredException(
                        "Google authorization has expired. Please reconnect your calendar."
                );
            }

            throw e;
        }

        if (tokens == null || tokens.accessToken() == null) {
            throw new IllegalStateException(
                    "Google did not return a refreshed access token"
            );
        }

        // Сохраняем новый access token в зашифрованном виде.
        credential.setAccessToken(
                tokenEncryptor.encrypt(tokens.accessToken())
        );

        if (tokens.expiresIn() != null) {
            credential.setExpiresAt(
                    Instant.now().plusSeconds(tokens.expiresIn())
            );
        }

        // Если Google вернул новый refresh token, тоже шифруем его.
        if (tokens.refreshToken() != null
                && !tokens.refreshToken().isBlank()) {
            credential.setRefreshToken(
                    tokenEncryptor.encrypt(tokens.refreshToken())
            );
        }

        credentialRepository.save(credential);

        // Возвращаем незашифрованный токен для обращения к Google API.
        return tokens.accessToken();
    }

    /** Local readiness check: credentials are present and either the access token is current or refresh is possible. */
    @Transactional(readOnly = true)
    public boolean isConnected(UUID userId) {
        return credentialRepository.findByUserId(userId)
                .filter(credential -> credential.getAccessToken() != null
                        && !credential.getAccessToken().isBlank())
                .filter(credential -> credential.getExpiresAt() != null
                        && credential.getExpiresAt().isAfter(Instant.now())
                        || credential.getRefreshToken() != null
                        && !credential.getRefreshToken().isBlank())
                .isPresent();
    }

    @Transactional
    public void disconnect(UUID userId) {
        GoogleOAuthCredentialEntity credential =
                credentialRepository.findByUserId(userId)
                        .orElse(null);

        if (credential == null) {
            return;
        }

        try {
            String encryptedToken = credential.getRefreshToken();
            if (encryptedToken == null || encryptedToken.isBlank()) {
                encryptedToken = credential.getAccessToken();
            }
            String token = tokenEncryptor.decrypt(encryptedToken);
            googleOAuthClient.revokeToken(token);
        } catch (Exception e) {
            // A remote revoke/decryption failure must not prevent local disconnection.
            // Never log credentials or token response bodies.
        } finally {
            credentialRepository.deleteByUserId(userId);
        }
    }
}
