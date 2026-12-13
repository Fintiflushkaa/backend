using System.Security.Claims;
using Grpc.Core;
using Infrastructure.Calendar;

namespace API;

public static class CalendarEndpoints
{
    public static void MapCalendarEndpoints(this WebApplication app)
    {
        var group = app.MapGroup("/integrations/google-calendar").RequireAuthorization();
        group.MapPost("/login", (HttpContext context, CalendarClient client) =>
            Invoke(context, async id => Results.Ok(new
            {
                authorizationUrl = await client.StartAuthorization(id, context.RequestAborted)
            })));
        group.MapGet("/status", (HttpContext context, CalendarClient client) =>
            Invoke(context, async id => Results.Ok(new
            {
                connected = await client.IsConnected(id, context.RequestAborted)
            })));
        group.MapDelete("/logout", (HttpContext context, CalendarClient client) =>
            Invoke(context, async id =>
            {
                await client.Disconnect(id, context.RequestAborted);
                return Results.NoContent();
            }));
    }

    private static async Task<IResult> Invoke(HttpContext context, Func<Guid, Task<IResult>> action)
    {
        if (!Guid.TryParse(context.User.FindFirst(ClaimTypes.PrimarySid)?.Value, out var userId))
            return Results.Unauthorized();
        try { return await action(userId); }
        catch (RpcException ex)
        {
            return Results.Problem("Calendar integration request failed", statusCode:
                ex.StatusCode == StatusCode.DeadlineExceeded ? 504 : 502);
        }
    }
}
