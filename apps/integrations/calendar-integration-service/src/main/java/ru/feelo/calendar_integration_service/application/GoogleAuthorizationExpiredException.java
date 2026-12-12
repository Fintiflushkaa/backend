package ru.feelo.calendar_integration_service.application;

/** Signals revoked/expired Google consent while allowing the credential deletion to commit. */
public class GoogleAuthorizationExpiredException extends IllegalStateException {
    public GoogleAuthorizationExpiredException(String message) {
        super(message);
    }
}
