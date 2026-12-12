using App.Statistics;
using Domain.Entities.Task;
using Domain.Entities.User;
using FluentAssertions;
using Infrastructure;
using Infrastructure.Services;
using Microsoft.EntityFrameworkCore;
using DomainTask = Domain.Entities.Task.Task;
using Task = System.Threading.Tasks.Task;

namespace Tests.Services;

[TestFixture]
public class StatisticsServiceTests
{
    private DBContext _db = null!;
    private StatisticsService _service = null!;
    private User _user = null!;
    private static readonly DateOnly Today = new(2026, 12, 13);

    [SetUp]
    public async Task SetUp()
    {
        _db = new DBContext(new DbContextOptionsBuilder<DBContext>()
            .UseInMemoryDatabase(Guid.NewGuid().ToString()).Options);
        _service = new StatisticsService(_db, new FixedTimeProvider());
        _user = new User("Statistics", "statistics@example.com", "password");
        _db.Users.Add(_user);
        await _db.SaveChangesAsync();
    }

    [Test]
    public async Task Should_count_only_owned_tasks_and_completed_duration()
    {
        AddTask(Today, 6, true, TaskCategory.Social, 60);
        AddTask(Today, 10, true, TaskCategory.Physical, 120);
        AddTask(Today, 10, false, TaskCategory.Mental, 500);
        AddTask(Today.AddDays(-1), 6, true);
        AddTask(Today, 6, true, ownerId: Guid.NewGuid());
        await _db.SaveChangesAsync();

        var result = await _service.GetStatistics(_user.Id, StatisticsPeriod.Day);

        result.IsSuccess.Should().BeTrue();
        var statistics = result.Value;
        statistics.Completion.Should().Be(new CompletionStatistics(3, 2, 66.67));
        statistics.Categories.Single(c => c.Category == TaskCategory.Social)
            .Should().Be(new CategoryStatistics(TaskCategory.Social, TimeSpan.FromHours(1), 33.33));
        statistics.Categories.Single(c => c.Category == TaskCategory.Mental).Duration.Should().Be(TimeSpan.Zero);
        statistics.Categories.Should().HaveCount(4);
        statistics.Efficiency.Best!.From.Should().Be(new TimeOnly(6, 0));
        statistics.Efficiency.Best.CompletedTasks.Should().Be(1);
        statistics.Efficiency.Worst!.From.Should().Be(new TimeOnly(10, 0));
        statistics.Efficiency.Worst.Percentage.Should().Be(50);
    }

    [TestCase(StatisticsPeriod.Week, 7, 13, 2)]
    [TestCase(StatisticsPeriod.Month, 1, 31, 5)]
    public async Task Should_use_calendar_period_including_future_planned_tasks(
        StatisticsPeriod period, int fromDay, int toDay, int count)
    {
        foreach (var day in new[] { 1, 6, 7, 13, 14 })
            AddTask(new DateOnly(2026, 12, day), 6, false);
        await _db.SaveChangesAsync();

        var result = await _service.GetStatistics(_user.Id, period);

        result.Value.From.Should().Be(new DateOnly(2026, 12, fromDay));
        result.Value.To.Should().Be(new DateOnly(2026, 12, toDay));
        result.Value.Completion.TotalTasks.Should().Be(count);
    }

    [Test]
    public async Task Should_return_zeroes_and_no_efficiency_for_empty_period()
    {
        var result = await _service.GetStatistics(_user.Id, StatisticsPeriod.Day);

        result.Value.Completion.Should().Be(new CompletionStatistics(0, 0, 0));
        result.Value.Categories.Should().OnlyContain(c => c.Duration == TimeSpan.Zero && c.Percentage == 0);
        result.Value.Efficiency.Should().Be(new EfficiencyStatistics(null, null));
    }

    [Test]
    public async Task Should_use_utc_today_and_wrap_night_interval_across_midnight()
    {
        // Fixed UTC time is still Sunday, even where local time is already Monday.
        AddTask(Today, 23, true);
        AddTask(Today, 1, true);
        AddTask(Today.AddDays(1), 23, true);
        await _db.SaveChangesAsync();

        var result = await _service.GetStatistics(_user.Id, StatisticsPeriod.Week);

        result.Value.From.Should().Be(Today.AddDays(-6));
        result.Value.To.Should().Be(Today);
        result.Value.Efficiency.Best!.From.Should().Be(new TimeOnly(22, 0));
        result.Value.Efficiency.Best.To.Should().Be(new TimeOnly(2, 0));
        result.Value.Efficiency.Best.CompletedTasks.Should().Be(2);
    }

    [Test]
    public async Task Should_support_all_time_and_exclude_future_dates()
    {
        AddTask(Today.AddYears(-1), 6, true);
        AddTask(Today, 6, false);
        AddTask(Today.AddDays(1), 6, false);
        await _db.SaveChangesAsync();

        var result = await _service.GetStatistics(_user.Id, StatisticsPeriod.AllTime);

        result.Value.From.Should().BeNull();
        result.Value.Completion.Should().Be(new CompletionStatistics(2, 1, 50));
    }

    [Test]
    public async Task Should_reject_unknown_user_and_period()
    {
        (await _service.GetStatistics(Guid.NewGuid(), StatisticsPeriod.Day)).IsFailed.Should().BeTrue();
        (await _service.GetStatistics(_user.Id, (StatisticsPeriod)99)).IsFailed.Should().BeTrue();
    }

    private void AddTask(DateOnly date, int hour, bool completed,
        TaskCategory category = TaskCategory.Routine, int minutes = 30, Guid? ownerId = null)
    {
        var task = new DomainTask(Guid.NewGuid(), ownerId ?? _user.Id, "Task", category,
            TimeSpan.FromMinutes(minutes), date.ToDateTime(new TimeOnly(hour, 0), DateTimeKind.Utc),
            default, date);
        if (completed)
            task.UpdateTask(null, null, null, null, null, null, true, null);
        _db.Tasks.Add(task);
    }

    [TearDown]
    public async Task TearDown() => await _db.DisposeAsync();

    private sealed class FixedTimeProvider : TimeProvider
    {
        public override DateTimeOffset GetUtcNow() => new(2026, 12, 13, 23, 30, 0, TimeSpan.Zero);
    }
}
