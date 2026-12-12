using App.Interfaces;
using App.Statistics;
using Domain.Entities.Task;
using FluentResults;
using Microsoft.EntityFrameworkCore;
using DomainTask = Domain.Entities.Task.Task;

namespace Infrastructure.Services;

public class StatisticsService(DBContext dbContext, TimeProvider timeProvider) : IStatisticsService
{
    private static readonly int[] IntervalStarts = [2, 6, 10, 14, 18, 22];

    public async Task<Result<StatisticsResponse>> GetStatistics(Guid userId, StatisticsPeriod period)
    {
        if (!Enum.IsDefined(period))
            return Result.Fail("Некорректный период статистики");

        if (!await dbContext.Users.AsNoTracking().AnyAsync(u => u.Id == userId))
            return Result.Fail("Пользователь не найден");

        var today = DateOnly.FromDateTime(timeProvider.GetUtcNow().UtcDateTime);
        var monday = today.AddDays(-((int)today.DayOfWeek + 6) % 7);
        DateOnly? from = period switch
        {
            StatisticsPeriod.Day => today,
            StatisticsPeriod.Week => monday,
            StatisticsPeriod.Month => new DateOnly(today.Year, today.Month, 1),
            _ => null
        };
        var to = period switch
        {
            StatisticsPeriod.Week => monday.AddDays(6),
            StatisticsPeriod.Month => new DateOnly(today.Year, today.Month, DateTime.DaysInMonth(today.Year, today.Month)),
            _ => today
        };

        var query = dbContext.Tasks.AsNoTracking().Where(t => t.OwnerId == userId && t.Date <= to);
        if (from.HasValue)
            query = query.Where(t => t.Date >= from.Value);
        var tasks = await query.ToListAsync();
        var completed = tasks.Where(t => t.IsCompleted).ToList();
        var totalTicks = completed.Sum(t => t.Duration.Ticks);
        var categories = Enum.GetValues<TaskCategory>().Select(category =>
        {
            var ticks = completed.Where(t => t.Type == category).Sum(t => t.Duration.Ticks);
            return new CategoryStatistics(category, TimeSpan.FromTicks(ticks), Percentage(ticks, totalTicks));
        }).ToList();

        var intervals = IntervalStarts.Select(hour =>
        {
            var intervalTasks = tasks.Where(t => IntervalStart(t) == hour).ToList();
            var count = intervalTasks.Count(t => t.IsCompleted);
            return new ActivityInterval(new TimeOnly(hour, 0), new TimeOnly((hour + 4) % 24, 0),
                intervalTasks.Count, count, Percentage(count, intervalTasks.Count));
        }).Where(interval => interval.TotalTasks > 0).ToList();

        return Result.Ok(new StatisticsResponse(period, from, to,
            new CompletionStatistics(tasks.Count, completed.Count, Percentage(completed.Count, tasks.Count)),
            categories, new EfficiencyStatistics(
                intervals.OrderByDescending(i => i.Percentage).FirstOrDefault(),
                intervals.OrderBy(i => i.Percentage).FirstOrDefault())));
    }

    private static int IntervalStart(DomainTask task)
    {
        var hour = task.From.Hour;
        return hour < 2 ? 22 : 2 + (hour - 2) / 4 * 4;
    }

    private static double Percentage(long value, long total) =>
        total == 0 ? 0 : Math.Round(100d * value / total, 2);
}
