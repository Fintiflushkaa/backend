using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;

namespace Infrastructure.Calendar;

public sealed class CalendarSyncWorker(IServiceScopeFactory scopeFactory, ILogger<CalendarSyncWorker> logger)
    : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        while (!stoppingToken.IsCancellationRequested)
        {
            try
            {
                if (await DispatchOne(stoppingToken)) continue;
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) { break; }
            catch (Exception ex)
            {
                logger.LogError("Calendar queue processing failed ({ErrorType})", ex.GetType().Name);
            }
            try { await Task.Delay(TimeSpan.FromSeconds(5), stoppingToken); }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested) { break; }
        }
    }

    public async Task<bool> DispatchOne(CancellationToken ct)
    {
        await using var scope = scopeFactory.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<DBContext>();
        await using var transaction = await db.Database.BeginTransactionAsync(ct);
        // Only one dispatcher across core replicas. Task writes only append, so they do not wait on RPCs.
        var locked = await db.Database.SqlQuery<bool>($"SELECT pg_try_advisory_xact_lock(71622001) AS \"Value\"")
            .SingleAsync(ct);
        if (!locked) return false;
        var entry = await db.CalendarSyncEntries.Where(e => e.NextAttemptAt <= DateTime.UtcNow)
            .OrderBy(e => e.NextAttemptAt).FirstOrDefaultAsync(ct);
        if (entry is null) return false;
        var task = await db.Tasks.AsNoTracking().FirstOrDefaultAsync(t => t.Id == entry.TaskId, ct);
        try
        {
            if (task is not null)
                await scope.ServiceProvider.GetRequiredService<CalendarClient>().UpsertTask(task, ct);
            db.CalendarSyncEntries.Remove(entry);
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
        catch (Exception ex)
        {
            entry.Attempts++;
            entry.NextAttemptAt = DateTime.UtcNow.AddSeconds(Math.Min(300, Math.Pow(2, Math.Min(entry.Attempts, 8))));
            logger.LogWarning("Calendar sync for task {TaskId} failed ({ErrorType}); attempt {Attempt}",
                entry.TaskId, ex.GetType().Name, entry.Attempts);
        }
        await db.SaveChangesAsync(ct);
        await transaction.CommitAsync(ct);
        return true;
    }
}
