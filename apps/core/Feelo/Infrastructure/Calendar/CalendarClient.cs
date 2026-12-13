using System.Globalization;
using Feelo.Calendar.V1;
using Grpc.Core;
using Grpc.Net.Client;
using Microsoft.Extensions.Options;
using DomainTask = Domain.Entities.Task.Task;

namespace Infrastructure.Calendar;

public sealed class CalendarClient : IDisposable
{
    private readonly GrpcChannel channel;
    private readonly CalendarIntegration.CalendarIntegrationClient client;
    private readonly CalendarOptions options;

    public CalendarClient(IOptions<CalendarOptions> options)
    {
        this.options = options.Value;
        channel = GrpcChannel.ForAddress(this.options.Address);
        client = new CalendarIntegration.CalendarIntegrationClient(channel);
    }

    private CallOptions Call(CancellationToken cancellationToken) => new(
        headers: new Metadata { { "x-feelo-internal-key", options.InternalApiKey } },
        deadline: DateTime.UtcNow.AddSeconds(options.TimeoutSeconds), cancellationToken: cancellationToken);

    public async Task<string> StartAuthorization(Guid userId, CancellationToken ct) =>
        (await client.StartGoogleAuthorizationAsync(new UserRequest { UserId = userId.ToString() }, Call(ct))).AuthorizationUrl;

    public async Task<bool> IsConnected(Guid userId, CancellationToken ct) =>
        (await client.GetGoogleConnectionAsync(new UserRequest { UserId = userId.ToString() }, Call(ct))).Connected;

    public async Task Disconnect(Guid userId, CancellationToken ct) =>
        await client.DisconnectGoogleAsync(new UserRequest { UserId = userId.ToString() }, Call(ct));

    public async Task UpsertTask(DomainTask task, CancellationToken ct)
    {
        await client.UpsertTaskAsync(new UpsertTaskRequest
        {
            UserId = task.OwnerId.ToString(), TaskId = task.Id.ToString(),
            Summary = task.Name, Description = task.Description ?? "",
            Start = Utc(task.From), End = Utc(task.To)
        }, Call(ct));
    }

    // Core persists timestamps as PostgreSQL timestamptz (UTC).
    private static string Utc(DateTime value) => DateTime.SpecifyKind(value, DateTimeKind.Utc)
        .ToString("O", CultureInfo.InvariantCulture);

    public void Dispose() => channel.Dispose();
}
