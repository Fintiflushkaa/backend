using API.Dto.User;
using API.Mappings;
using App.Commands;
using App.Interfaces;
using Domain.Entities.User;
using FluentAssertions;
using Infrastructure;
using Infrastructure.Services;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Logging.Abstractions;
using Tests.ObjectMothers;
using AlarmUsage = Domain.Entities.User.AlarmUsage;
using DipPreference = Domain.Entities.User.DipPreference;
using PeakPreference = Domain.Entities.User.PeakPreference;

namespace Tests.Services;

[TestFixture]
[FixtureLifeCycle(LifeCycle.InstancePerTestCase)]
public class UserServiceTests
{
    private readonly DBContext _dbContext;
    private readonly IUserService _userService;
    private User _user = null!;
    private Guid _missingId;

    public UserServiceTests()
    {
        var options = new DbContextOptionsBuilder<DBContext>()
            .UseInMemoryDatabase(Guid.NewGuid().ToString()).Options;
        _dbContext = new DBContext(options);
        _userService = new UserService(NullLogger<UserService>.Instance, _dbContext);
    }

    [SetUp]
    public void Setup()
    {
        _user = new User(StringMother.Create(), StringMother.Create(), StringMother.Create());
        _missingId = Guid.NewGuid();
    }

    [Test]
    public async Task Should_return_error_when_database_has_no_users()
    {
        // arrange

        // act
        var result = await _userService.GetUserById(_missingId);

        // assert
        result.IsFailed.Should().BeTrue();
        result.Errors.Should().ContainSingle().Which.Message.Should().Be("Пользователь не найден");
    }

    [Test]
    public async Task Should_return_requested_user()
    {
        // arrange
        _dbContext.Users.Add(_user);
        await _dbContext.SaveChangesAsync();

        // act
        var result = await _userService.GetUserById(_user.Id);

        // assert
        result.IsSuccess.Should().BeTrue();
        result.Errors.Should().BeEmpty();
        result.Value.Should().BeEquivalentTo(_user);
    }

    private SubmitSurveyCommand CreateSurvey() => new(_user.Id,
        new SleepSchedule(new TimeOnly(23, 0), new TimeOnly(7, 0)),
        new SleepSchedule(new TimeOnly(0, 0), new TimeOnly(9, 0)), TimeSpan.FromHours(8),
        new TimeOnly(7, 0), AlarmUsage.Sometimes, PeakPreference.Morning, PeakPreference.AroundNoon,
        PeakPreference.Afternoon, PeakPreference.Evening, PeakPreference.NoDifference, DipPreference.From14To16);

    [Test]
    public async Task Should_update_name_and_survey_together()
    {
        _dbContext.Users.Add(_user);
        await _dbContext.SaveChangesAsync();
        var survey = CreateSurvey();
        var before = DateTimeOffset.UtcNow;

        var result = await _userService.UpdateProfile(new UpdateProfileCommand(_user.Id, "Новое имя", survey));

        result.IsSuccess.Should().BeTrue();
        _dbContext.ChangeTracker.Clear();
        var saved = await _dbContext.Users.SingleAsync();
        saved.Name.Should().Be("Новое имя");
        saved.SleepProfile.Should().Be(new SleepProfile(survey.WorkDaySleepSchedule, survey.FreeDaySleepSchedule,
            survey.DesiredSleepDuration, survey.AlarmUsage, survey.RequiredWakeTime));
        saved.RhythmPreferences.Should().Be(new RhythmPreferences(survey.GeneralPeak, survey.MentalPeak,
            survey.PhysicalPeak, survey.SocialPeak, survey.RoutinePeak, survey.AfternoonDip));
        saved.Email.Should().Be(_user.Email);
        saved.PasswordHash.Should().Be(_user.PasswordHash);
        saved.OnboardingCompletedAt.Should().NotBeNull();
        saved.OnboardingCompletedAt!.Value.Should().BeOnOrAfter(before).And.BeOnOrBefore(DateTimeOffset.UtcNow);
    }

    [TestCase(null)]
    [TestCase("Новое имя")]
    public async Task Should_preserve_survey_when_it_is_not_provided(string? name)
    {
        var sleep = new SleepProfile(CreateSurvey().WorkDaySleepSchedule, CreateSurvey().FreeDaySleepSchedule,
            TimeSpan.FromHours(6), AlarmUsage.None, null);
        var preferences = new RhythmPreferences(PeakPreference.Night, PeakPreference.Night, PeakPreference.Night,
            PeakPreference.Night, PeakPreference.Night, DipPreference.NoNoticeableDip);
        _user.ApplySurveyAnswers(preferences, sleep);
        var originalName = _user.Name;
        var onboardingCompletedAt = _user.OnboardingCompletedAt;
        _dbContext.Users.Add(_user);
        await _dbContext.SaveChangesAsync();

        var result = await _userService.UpdateProfile(new UpdateProfileCommand(_user.Id, name));

        result.IsSuccess.Should().BeTrue();
        _dbContext.ChangeTracker.Clear();
        var saved = await _dbContext.Users.SingleAsync();
        saved.Name.Should().Be(name ?? originalName);
        saved.SleepProfile.Should().Be(sleep);
        saved.RhythmPreferences.Should().Be(preferences);
        saved.OnboardingCompletedAt.Should().Be(onboardingCompletedAt);
    }

    [Test]
    public async Task Should_update_survey_without_changing_name()
    {
        _dbContext.Users.Add(_user);
        await _dbContext.SaveChangesAsync();
        var originalName = _user.Name;
        var survey = CreateSurvey();

        var result = await _userService.UpdateProfile(new UpdateProfileCommand(_user.Id, Survey: survey));

        result.IsSuccess.Should().BeTrue();
        _dbContext.ChangeTracker.Clear();
        var saved = await _dbContext.Users.SingleAsync();
        saved.Name.Should().Be(originalName);
        saved.SleepProfile!.WorkDays.Should().Be(survey.WorkDaySleepSchedule);
        saved.RhythmPreferences!.GeneralPeak.Should().Be(survey.GeneralPeak);
    }

    [Test]
    public async Task Should_fail_to_update_missing_profile()
    {
        var result = await _userService.UpdateProfile(new UpdateProfileCommand(_missingId, "Имя"));

        result.IsFailed.Should().BeTrue();
        result.Errors.Should().ContainSingle().Which.Message.Should().Be("Пользователь не найден");
        (await _dbContext.Users.AnyAsync()).Should().BeFalse();
    }

    [TestCase("")]
    [TestCase("   ")]
    public async Task Should_reject_empty_name_without_changing_profile(string name)
    {
        _dbContext.Users.Add(_user);
        await _dbContext.SaveChangesAsync();
        var originalName = _user.Name;

        var result = await _userService.UpdateProfile(new UpdateProfileCommand(_user.Id, name, CreateSurvey()));

        result.IsFailed.Should().BeTrue();
        _dbContext.ChangeTracker.Clear();
        var saved = await _dbContext.Users.SingleAsync();
        saved.Name.Should().Be(originalName);
        saved.SleepProfile.Should().BeNull();
        saved.OnboardingCompletedAt.Should().BeNull();
    }

    [Test]
    public async Task Should_reject_invalid_survey_without_changing_name()
    {
        _dbContext.Users.Add(_user);
        await _dbContext.SaveChangesAsync();
        var command = new UpdateProfileCommand(_user.Id, "Новое имя",
            CreateSurvey() with { DesiredSleepDuration = TimeSpan.Zero });

        var result = await _userService.UpdateProfile(command);

        result.IsFailed.Should().BeTrue();
        _dbContext.ChangeTracker.Clear();
        (await _dbContext.Users.SingleAsync()).Name.Should().Be(_user.Name);
    }

    [Test]
    public async Task Should_delete_only_requested_user_and_their_tasks()
    {
        var otherUser = new User("Другой пользователь", "other@test", "hash");
        _dbContext.Users.AddRange(_user, otherUser);
        var date = new DateOnly(2026, 12, 12);
        var task = new Domain.Entities.Task.Task(Guid.NewGuid(), _user.Id, "Задача",
            Domain.Entities.Task.TaskCategory.Mental, TimeSpan.FromMinutes(30), date.ToDateTime(new TimeOnly(10, 0)),
            Domain.Entities.Task.TaskPriority.Normal, date);
        var otherTask = new Domain.Entities.Task.Task(Guid.NewGuid(), otherUser.Id, "Чужая задача",
            Domain.Entities.Task.TaskCategory.Mental, TimeSpan.FromMinutes(30), date.ToDateTime(new TimeOnly(10, 0)),
            Domain.Entities.Task.TaskPriority.Normal, date);
        _dbContext.Tasks.AddRange(task, otherTask);
        await _dbContext.SaveChangesAsync();

        var result = await _userService.DeleteProfile(new DeleteProfileCommand(_user.Id));

        result.IsSuccess.Should().BeTrue();
        _dbContext.ChangeTracker.Clear();
        (await _dbContext.Users.SingleAsync()).Id.Should().Be(otherUser.Id);
        (await _dbContext.Tasks.SingleAsync()).Id.Should().Be(otherTask.Id);
        (await _userService.GetUserById(_user.Id)).IsFailed.Should().BeTrue();
    }

    [Test]
    public async Task Should_fail_to_delete_missing_profile()
    {
        var result = await _userService.DeleteProfile(new DeleteProfileCommand(_missingId));

        result.IsFailed.Should().BeTrue();
        result.Errors.Should().ContainSingle().Which.Message.Should().Be("Пользователь не найден");
    }

    [Test]
    public void Should_map_profile_update_to_command_with_authenticated_user_id()
    {
        var survey = new API.Dto.SurveyAnswerDto(
            new SleepScheduleDto(new TimeOnly(23, 0), new TimeOnly(7, 0)),
            new SleepScheduleDto(new TimeOnly(0, 0), new TimeOnly(9, 0)), TimeSpan.FromHours(8),
            new TimeOnly(7, 0), API.Dto.User.AlarmUsage.Always,
            API.Dto.User.PeakPreference.Morning, API.Dto.User.PeakPreference.AroundNoon,
            API.Dto.User.PeakPreference.Afternoon, API.Dto.User.PeakPreference.Evening,
            API.Dto.User.PeakPreference.NoDifference, API.Dto.User.DipPreference.From14To16);
        var dto = new UpdateProfileDto("Имя", survey);
        var mapper = new ApiMapper();

        var command = mapper.Map(dto, _user.Id);

        command.UserId.Should().Be(_user.Id);
        command.Name.Should().Be(dto.Name);
        command.Survey.Should().BeEquivalentTo(mapper.Map(survey, _user.Id));
        mapper.Map(new UpdateProfileDto(), _user.Id).Should()
            .Be(new UpdateProfileCommand(_user.Id));
    }

    [TearDown]
    public async Task TearDown()
    {
        await _dbContext.Database.EnsureDeletedAsync();
        await _dbContext.DisposeAsync();
    }
}
