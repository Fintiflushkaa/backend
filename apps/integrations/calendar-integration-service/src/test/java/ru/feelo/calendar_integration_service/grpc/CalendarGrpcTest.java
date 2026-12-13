package ru.feelo.calendar_integration_service.grpc;

import io.grpc.*;
import io.grpc.stub.MetadataUtils;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.*;
import ru.feelo.calendar_integration_service.application.GoogleCalendarEventService;
import ru.feelo.calendar_integration_service.application.GoogleOAuthService;
import ru.feelo.calendar_integration_service.dto.TaskCalendarEventLinkResponse;
import ru.feelo.calendar_integration_service.grpc.generated.*;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CalendarGrpcTest {
    private static final String KEY = "test-internal-key-012345678901234567890";
    private final GoogleOAuthService oauth = mock(GoogleOAuthService.class);
    private final GoogleCalendarEventService events = mock(GoogleCalendarEventService.class);
    private ValidatorFactory validation;
    private CalendarGrpcServer server;
    private ManagedChannel channel;
    private CalendarIntegrationGrpc.CalendarIntegrationBlockingStub client;
    private final UUID userId = UUID.randomUUID();
    private final UUID taskId = UUID.randomUUID();

    @BeforeEach void start() {
        validation = Validation.buildDefaultValidatorFactory();
        server = new CalendarGrpcServer(new CalendarGrpcService(oauth, events, validation.getValidator()), 0, KEY);
        server.start();
        channel = ManagedChannelBuilder.forAddress("localhost", server.getPort()).usePlaintext().build();
        var headers = new Metadata();
        headers.put(Metadata.Key.of("x-feelo-internal-key", Metadata.ASCII_STRING_MARSHALLER), KEY);
        client = CalendarIntegrationGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers)).withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    @AfterEach void stop() throws Exception {
        channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        server.stop();
        validation.close();
    }

    private UserRequest user() { return UserRequest.newBuilder().setUserId(userId.toString()).build(); }
    private UpsertTaskRequest task() {
        return UpsertTaskRequest.newBuilder().setUserId(userId.toString()).setTaskId(taskId.toString())
                .setSummary("Task").setDescription("Description")
                .setStart("2026-12-14T10:00:00Z").setEnd("2026-12-14T11:00:00Z").build();
    }

    @Test void rejectsMissingInternalKey() {
        var anonymous = CalendarIntegrationGrpc.newBlockingStub(channel).withDeadlineAfter(5, TimeUnit.SECONDS);
        var error = assertThrows(StatusRuntimeException.class, () -> anonymous.getGoogleConnection(user()));
        assertEquals(Status.Code.UNAUTHENTICATED, error.getStatus().getCode());
        verifyNoInteractions(oauth);
    }

    @Test void forwardsLoginStatusAndLogout() {
        when(oauth.generateAuthorizationUrl(userId)).thenReturn("https://accounts.google.com/test");
        when(oauth.isConnected(userId)).thenReturn(true);
        assertEquals("https://accounts.google.com/test", client.startGoogleAuthorization(user()).getAuthorizationUrl());
        assertTrue(client.getGoogleConnection(user()).getConnected());
        client.disconnectGoogle(user());
        verify(oauth).disconnect(userId);
    }

    @Test void skipsCalendarForDisconnectedUser() {
        assertFalse(client.upsertTask(task()).getConnected());
        verifyNoInteractions(events);
    }

    @Test void forwardsTaskContentAndReturnsEventId() {
        when(oauth.isConnected(userId)).thenReturn(true);
        when(events.createOrUpdateTaskEvent(eq(userId), eq(taskId), any()))
                .thenReturn(new TaskCalendarEventLinkResponse(taskId, "event-id", "primary", null, "SYNCED", null));
        var response = client.upsertTask(task());
        assertTrue(response.getConnected());
        assertEquals("event-id", response.getGoogleEventId());
        verify(events).createOrUpdateTaskEvent(eq(userId), eq(taskId), argThat(event ->
                event.summary().equals("Task") && event.description().equals("Description")
                        && event.start().dateTime().equals("2026-12-14T10:00:00Z")
                        && event.end().dateTime().equals("2026-12-14T11:00:00Z")));
    }

    @Test void rejectsInvalidIntervalBeforeCallingGoogle() {
        var error = assertThrows(StatusRuntimeException.class,
                () -> client.upsertTask(task().toBuilder().setEnd("2026-12-14T09:00:00Z").build()));
        assertEquals(Status.Code.INVALID_ARGUMENT, error.getStatus().getCode());
        verifyNoInteractions(events);
    }
}
