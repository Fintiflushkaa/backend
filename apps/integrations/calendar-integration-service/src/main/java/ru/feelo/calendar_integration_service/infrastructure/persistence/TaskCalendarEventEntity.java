package ru.feelo.calendar_integration_service.infrastructure.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "task_calendar_events", uniqueConstraints = {
        @UniqueConstraint(name = "uk_task_calendar_user_task", columnNames = {"user_id", "task_id"}),
        @UniqueConstraint(name = "uk_task_calendar_event", columnNames = {"calendar_id", "google_event_id"})
})
public class TaskCalendarEventEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "task_id", nullable = false)
    private UUID taskId;

    @Column(name = "calendar_id", nullable = false, length = 255)
    private String calendarId = "primary";

    @Column(name = "google_event_id", nullable = false, length = 512)
    private String googleEventId;

    @Column(name = "html_link", length = 2048)
    private String htmlLink;

    @Column(name = "sync_status", nullable = false, length = 32)
    private String syncStatus = "SYNCED";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TaskCalendarEventEntity() {}

    public TaskCalendarEventEntity(UUID userId, UUID taskId, String googleEventId, String htmlLink) {
        this.userId = userId;
        this.taskId = taskId;
        this.googleEventId = googleEventId;
        this.htmlLink = htmlLink;
    }

    @PrePersist
    void onCreate() { Instant now = Instant.now(); createdAt = now; updatedAt = now; }
    @PreUpdate
    void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getTaskId() { return taskId; }
    public String getCalendarId() { return calendarId; }
    public String getGoogleEventId() { return googleEventId; }
    public String getHtmlLink() { return htmlLink; }
    public String getSyncStatus() { return syncStatus; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void updateGoogleEvent(String eventId, String link) { this.googleEventId = eventId; this.htmlLink = link; this.syncStatus = "SYNCED"; }
}
