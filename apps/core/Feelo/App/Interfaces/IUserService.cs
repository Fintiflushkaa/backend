using App.Commands;
using Domain.Entities.User;
using FluentResults;

namespace App.Interfaces;

public interface IUserService
{
    public Task<Result<User>> GetUserById(Guid userId);
    public Task<Result<User>> UpdateProfile(UpdateProfileCommand command);
    public Task<Result> DeleteProfile(DeleteProfileCommand command);
}
