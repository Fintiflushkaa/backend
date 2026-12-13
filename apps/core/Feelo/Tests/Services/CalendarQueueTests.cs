using Domain.Entities.Task;
using Domain.Entities.User;
using Infrastructure;
using Microsoft.EntityFrameworkCore;
using DomainTask = Domain.Entities.Task.Task;
using Task = System.Threading.Tasks.Task;

namespace Tests.Services;

public class CalendarQueueTests
{
    [Test]
    public async Task Persists_queue_for_created_and_updated_tasks_but_not_unchanged_tasks()
    {
        var options = new DbContextOptionsBuilder<DBContext>()
            .UseInMemoryDatabase(Guid.NewGuid().ToString()).Options;
        await using var db = new DBContext(options);
        var user = new User("Calendar user", "calendar@example.com", "hash");
        db.Users.Add(user);
        var from = DateTime.UtcNow.AddDays(1);
        var task = new DomainTask(Guid.NewGuid(), user.Id, "Task", TaskCategory.Mental,
            TimeSpan.FromMinutes(30), from, TaskPriority.Normal, DateOnly.FromDateTime(from));
        db.Tasks.Add(task);
        await db.SaveChangesAsync();
        Assert.That(await db.CalendarSyncEntries.CountAsync(), Is.EqualTo(1));
        await db.SaveChangesAsync();
        Assert.That(await db.CalendarSyncEntries.CountAsync(), Is.EqualTo(1));

        task.UpdateTask("Updated", null, null, null, null, null, null, null);
        await db.SaveChangesAsync();
        Assert.That(await db.CalendarSyncEntries.CountAsync(), Is.EqualTo(2));
        Assert.That(await db.CalendarSyncEntries.AllAsync(e => e.TaskId == task.Id), Is.True);
    }
}
