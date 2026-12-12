namespace API.Dto.User;

public sealed record UpdateProfileDto(
    string? Name = null,
    SurveyAnswerDto? Survey = null);
