using App.Commands;
using App.Interfaces;
using Domain.Entities.User;
using FluentResults;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Logging;

namespace Infrastructure.Services;

public class UserService : IUserService
{
    private readonly ILogger<UserService> _logger;
    private readonly DBContext _dbContext;
    
    public UserService(ILogger<UserService> logger, DBContext dbContext)
    {
        _logger = logger;
        _dbContext = dbContext;
    }
    
    public async Task<Result<User>> GetUserById(Guid userId)
    {
        var user = await _dbContext.Users.SingleOrDefaultAsync(u => u.Id == userId);
        if (user is null)
            return Result.Fail("Пользователь не найден");
        _logger.LogInformation("Найден пользователь с id {Id}", userId);
        return user;
    }

    public async Task<Result<User>> UpdateProfile(UpdateProfileCommand command)
    {
        var user = await _dbContext.Users.SingleOrDefaultAsync(u => u.Id == command.UserId);
        if (user is null)
            return Result.Fail("Пользователь не найден");
        if (command.Name is not null && string.IsNullOrWhiteSpace(command.Name))
            return Result.Fail("Имя пользователя не может быть пустым");
        if (command.Survey is { } survey &&
            (survey.DesiredSleepDuration <= TimeSpan.Zero))
            return Result.Fail("Укажите режим сна и положительную длительность сна");

        user.UpdateProfile(command.Name);
        if (command.Survey is { } answers)
        {
            var sleepProfile = new SleepProfile(answers.WorkDaySleepSchedule, answers.FreeDaySleepSchedule,
                answers.DesiredSleepDuration, answers.AlarmUsage, answers.RequiredWakeTime);
            var preferences = new RhythmPreferences(answers.GeneralPeak, answers.MentalPeak, answers.PhysicalPeak,
                answers.SocialPeak, answers.RoutinePeak, answers.AfternoonDip);
            user.ApplySurveyAnswers(preferences, sleepProfile);
        }
        await _dbContext.SaveChangesAsync();
        _logger.LogInformation("Обновлён профиль пользователя {UserId}", user.Id);
        return user;
    }

    public async Task<Result> DeleteProfile(DeleteProfileCommand command)
    {
        var user = await _dbContext.Users.SingleOrDefaultAsync(u => u.Id == command.UserId);
        if (user is null)
            return Result.Fail("Пользователь не найден");

        _dbContext.Users.Remove(user);
        await _dbContext.SaveChangesAsync();
        _logger.LogInformation("Удалён пользователь {UserId}", user.Id);
        return Result.Ok();
    }
}
