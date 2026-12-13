package ru.feelo.calendar_integration_service.grpc;

import io.grpc.*;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

@Component
public class CalendarGrpcServer implements SmartLifecycle {
    private final Server server;
    private volatile boolean running;

    public CalendarGrpcServer(CalendarGrpcService service,
                              @Value("${calendar.grpc.port:9090}") int port,
                              @Value("${calendar.internal-api-key}") String apiKey) {
        byte[] expected = apiKey.getBytes(StandardCharsets.UTF_8);
        if (expected.length < 32) throw new IllegalArgumentException("Internal API key must have at least 32 bytes");
        ServerInterceptor auth = new ServerInterceptor() {
            @Override
            public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
                    ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
                String supplied = headers.get(Metadata.Key.of("x-feelo-internal-key", Metadata.ASCII_STRING_MARSHALLER));
                if (supplied == null || !MessageDigest.isEqual(expected, supplied.getBytes(StandardCharsets.UTF_8))) {
                    call.close(Status.UNAUTHENTICATED, new Metadata());
                    return new ServerCall.Listener<>() {};
                }
                return next.startCall(call, headers);
            }
        };
        server = NettyServerBuilder.forPort(port).addService(ServerInterceptors.intercept(service, auth)).build();
    }

    @Override public void start() {
        try { server.start(); running = true; }
        catch (IOException ex) { throw new IllegalStateException("Cannot start calendar gRPC server", ex); }
    }
    @Override public void stop() {
        server.shutdown();
        try { if (!server.awaitTermination(20, TimeUnit.SECONDS)) server.shutdownNow(); }
        catch (InterruptedException ex) { server.shutdownNow(); Thread.currentThread().interrupt(); }
        running = false;
    }
    @Override public boolean isRunning() { return running; }
    int getPort() { return server.getPort(); }
}
