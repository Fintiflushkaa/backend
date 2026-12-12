using App.Statistics;
using FluentResults;

namespace App.Interfaces;

public interface IStatisticsService
{
    Task<Result<StatisticsResponse>> GetStatistics(Guid userId, StatisticsPeriod period);
}
