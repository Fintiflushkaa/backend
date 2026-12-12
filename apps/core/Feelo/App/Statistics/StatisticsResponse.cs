using Domain.Entities.Task;

namespace App.Statistics;

public enum StatisticsPeriod { Day, Week, Month, AllTime }

public record StatisticsResponse(
    StatisticsPeriod Period,
    DateOnly? From,
    DateOnly To,
    CompletionStatistics Completion,
    List<CategoryStatistics> Categories,
    EfficiencyStatistics Efficiency);

public record CompletionStatistics(int TotalTasks, int CompletedTasks, double Percentage);
public record CategoryStatistics(TaskCategory Category, TimeSpan Duration, double Percentage);
public record ActivityInterval(TimeOnly From, TimeOnly To, int TotalTasks, int CompletedTasks, double Percentage);
public record EfficiencyStatistics(ActivityInterval? Best, ActivityInterval? Worst);
