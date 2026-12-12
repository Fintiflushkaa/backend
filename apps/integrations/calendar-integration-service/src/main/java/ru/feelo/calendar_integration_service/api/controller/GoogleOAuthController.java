package ru.feelo.calendar_integration_service.api.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import io.swagger.v3.oas.annotations.Operation;

import java.util.Map;
import org.springframework.web.bind.annotation.*;

import ru.feelo.calendar_integration_service.application.GoogleOAuthService;

import java.util.UUID;

@RestController
@RequestMapping("/api/oauth/google")
public class GoogleOAuthController {

    private static final Logger log =
            LoggerFactory.getLogger(GoogleOAuthController.class);

    private final GoogleOAuthService googleOAuthService;

    public GoogleOAuthController(GoogleOAuthService googleOAuthService) {
        this.googleOAuthService = googleOAuthService;
    }

    /**
     * Returns the Google authorization URL instead of issuing an HTTP redirect.
     * This makes the endpoint callable from Swagger UI (Fetch), which cannot
     * read a cross-origin redirect to Google's OAuth page because of browser CORS.
     */
    @Operation(summary = "Start Google OAuth authorization",
            description = "Returns the Google authorization URL. Open the returned authorizationUrl in a browser to continue OAuth.")
    @GetMapping(value = "/start", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> startAuthorization(@RequestParam UUID userId) {
        String authorizationUrl = googleOAuthService.generateAuthorizationUrl(userId);
        return ResponseEntity.ok(Map.of(
                "authorizationUrl", authorizationUrl,
                "message", "Open authorizationUrl in your browser to connect Google Calendar"
        ));
    }

    @GetMapping("/authorization-url")
    public ResponseEntity<String> getAuthorizationUrl(@RequestParam UUID userId) {
        return ResponseEntity.ok(googleOAuthService.generateAuthorizationUrl(userId));
    }

    /** Google redirects the browser here. No frontend page is required. */
    @GetMapping(value = "/callback", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error
    ) {
        if (error != null) {
            googleOAuthService.cancelAuthorization(state);
            log.warn("Google OAuth authorization was denied: {}", error);
            return callbackPage(400, "Google Calendar was not connected",
                    "Authorization was cancelled or denied. You can close this page.");
        }

        if (code == null || state == null) {
            return callbackPage(400, "Authorization could not be completed",
                    "The authorization response is incomplete. You can close this page.");
        }

        try {
            googleOAuthService.completeAuthorization(code, state);
            return callbackPage(200, "Google Calendar connected",
                    "Your Google Calendar account is connected to FEELO. You can close this page.");
        } catch (IllegalArgumentException e) {
            log.warn("Rejected Google OAuth callback: invalid or expired state");
            return callbackPage(400, "Authorization link expired",
                    "The authorization session is invalid or expired. Start the connection again from FEELO API.");
        } catch (Exception e) {
            log.error("Failed to complete Google OAuth authorization", e);
            return callbackPage(502, "Google Calendar connection failed",
                    "FEELO could not complete the connection. Check service logs and try again.");
        }
    }

    @GetMapping("/status")
    public ResponseEntity<String> getStatus(@RequestParam UUID userId) {
        boolean connected = googleOAuthService.isConnected(userId);
        return ResponseEntity.ok(connected
                ? "Google Calendar is connected"
                : "Google Calendar is not connected");
    }

    @DeleteMapping("/disconnect")
    public ResponseEntity<String> disconnect(@RequestParam UUID userId) {
        googleOAuthService.disconnect(userId);
        return ResponseEntity.ok("Google Calendar disconnected successfully");
    }

    private ResponseEntity<String> callbackPage(int status, String title, String message) {
        String html = "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>FEELO — Google Calendar</title></head>"
                + "<body style=\"font:16px system-ui,sans-serif;max-width:620px;margin:12vh auto;padding:24px;line-height:1.5\">"
                + "<h1>" + title + "</h1><p>" + message + "</p></body></html>";
        return ResponseEntity.status(status)
                .contentType(MediaType.TEXT_HTML)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(html);
    }
}
