namespace App.Commands;

public sealed record UpdateProfileCommand(
    Guid UserId,
    string? Name = null,
    SubmitSurveyCommand? Survey = null);
