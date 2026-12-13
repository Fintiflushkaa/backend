package ru.feelo.calendar_integration_service.grpc;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import ru.feelo.calendar_integration_service.application.GoogleCalendarEventService;
import ru.feelo.calendar_integration_service.application.GoogleOAuthService;
import ru.feelo.calendar_integration_service.dto.GoogleCalendarEventDateTime;
import ru.feelo.calendar_integration_service.dto.GoogleCalendarEventRequest;
import ru.feelo.calendar_integration_service.grpc.generated.*;

import java.util.UUID;
import java.util.function.Supplier;

@Service
public class CalendarGrpcService extends CalendarIntegrationGrpc.CalendarIntegrationImplBase {
    private final GoogleOAuthService oauth;
    private final GoogleCalendarEventService events;
    private final Validator validator;

    public CalendarGrpcService(GoogleOAuthService oauth, GoogleCalendarEventService events, Validator validator) {
        this.oauth = oauth;
        this.events = events;
        this.validator = validator;
    }

    @Override
    public void startGoogleAuthorization(UserRequest request, StreamObserver<AuthorizationResponse> observer) {
        respond(observer, () -> AuthorizationResponse.newBuilder()
                .setAuthorizationUrl(oauth.generateAuthorizationUrl(UUID.fromString(request.getUserId()))).build());
    }

    @Override
    public void getGoogleConnection(UserRequest request, StreamObserver<ConnectionResponse> observer) {
        respond(observer, () -> ConnectionResponse.newBuilder()
                .setConnected(oauth.isConnected(UUID.fromString(request.getUserId()))).build());
    }

    @Override
    public void disconnectGoogle(UserRequest request, StreamObserver<Empty> observer) {
        respond(observer, () -> {
            oauth.disconnect(UUID.fromString(request.getUserId()));
            return Empty.getDefaultInstance();
        });
    }

    @Override
    public void upsertTask(UpsertTaskRequest request, StreamObserver<UpsertTaskResponse> observer) {
        respond(observer, () -> {
            UUID userId = UUID.fromString(request.getUserId());
            UUID taskId = UUID.fromString(request.getTaskId());
            var event = new GoogleCalendarEventRequest(request.getSummary(), request.getDescription(), null,
                    new GoogleCalendarEventDateTime(request.getStart(), null, "UTC"),
                    new GoogleCalendarEventDateTime(request.getEnd(), null, "UTC"));
            if (!validator.validate(event).isEmpty()) throw new IllegalArgumentException("Invalid calendar event");
            // Users who have not connected Google can continue creating tasks normally.
            if (!oauth.isConnected(userId)) return UpsertTaskResponse.getDefaultInstance();
            var link = events.createOrUpdateTaskEvent(userId, taskId, event);
            return UpsertTaskResponse.newBuilder().setConnected(true).setGoogleEventId(link.googleEventId()).build();
        });
    }

    private <T> void respond(StreamObserver<T> observer, Supplier<T> action) {
        try {
            observer.onNext(action.get());
            observer.onCompleted();
        } catch (IllegalArgumentException ex) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription("Invalid calendar request").asRuntimeException());
        } catch (Exception ex) {
            // Do not forward Google responses, tokens or secrets to callers or logs.
            observer.onError(Status.UNAVAILABLE.withDescription("Calendar operation failed").asRuntimeException());
        }
    }
}
