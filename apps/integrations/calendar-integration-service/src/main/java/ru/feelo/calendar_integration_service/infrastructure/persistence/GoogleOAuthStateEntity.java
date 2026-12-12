package ru.feelo.calendar_integration_service.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "google_oauth_states")
public class GoogleOAuthStateEntity {
    @Id
    @Column(length = 128)
    private String state;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected GoogleOAuthStateEntity() { }

    public GoogleOAuthStateEntity(String state, UUID userId, Instant expiresAt) {
        this.state = state;
        this.userId = userId;
        this.expiresAt = expiresAt;
    }

    @PrePersist
    protected void onCreate() { createdAt = Instant.now(); }

    public UUID getUserId() { return userId; }
    public Instant getExpiresAt() { return expiresAt; }
}
