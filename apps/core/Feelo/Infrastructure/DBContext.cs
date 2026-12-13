using System.Text.Json;
using Infrastructure.Calendar;
using Domain.Entities.User;
using Microsoft.EntityFrameworkCore;
using TaskEntity = Domain.Entities.Task.Task;

namespace Infrastructure;

public class DBContext : Microsoft.EntityFrameworkCore.DbContext
{
    public DbSet<User> Users => Set<User>();
    public DbSet<TaskEntity> Tasks => Set<TaskEntity>();
    public DbSet<CalendarSyncEntry> CalendarSyncEntries => Set<CalendarSyncEntry>();

    public DBContext(DbContextOptions<DBContext> options)
        : base(options)
    {
    }

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.Entity<CalendarSyncEntry>(entity =>
        {
            entity.HasKey(e => e.Id);
            entity.HasIndex(e => e.NextAttemptAt);
            entity.HasOne<TaskEntity>().WithMany().HasForeignKey(e => e.TaskId)
                .OnDelete(DeleteBehavior.Cascade);
        });
        modelBuilder.Entity<User>(entity =>
        {
            entity.HasKey(e => e.Id);

            entity.Property(e => e.Email)
                .IsRequired();
            entity.HasIndex(e => e.Email).IsUnique();

            entity.Property(e => e.SleepProfile)
                .HasConversion(
                    value => JsonSerializer.Serialize(
                        value, (JsonSerializerOptions?)null),
                    value => JsonSerializer.Deserialize<SleepProfile>(
                        value, (JsonSerializerOptions?)null))
                .HasColumnType("jsonb");

            entity.Property(e => e.RhythmPreferences)
                .HasConversion(
                    value => JsonSerializer.Serialize(
                        value, (JsonSerializerOptions?)null),
                    value => JsonSerializer.Deserialize<RhythmPreferences>(
                        value, (JsonSerializerOptions?)null))
                .HasColumnType("jsonb");

            entity.Property(e => e.PlanningSettings)
                .HasConversion(
                    value => JsonSerializer.Serialize(
                        value, (JsonSerializerOptions?)null),
                    value => JsonSerializer.Deserialize<PlanningSettings>(
                        value, (JsonSerializerOptions?)null))
                .HasColumnType("jsonb");
        });

        modelBuilder.Entity<TaskEntity>(entity =>
        {
            entity.HasKey(e => e.Id);

            entity.HasOne<User>()
                .WithMany()
                .HasForeignKey(e => e.OwnerId)
                .OnDelete(DeleteBehavior.Cascade);
            
            entity.Property(e => e.Version)
                .IsConcurrencyToken();
        });
    }
    public override Task<int> SaveChangesAsync(CancellationToken cancellationToken = default)
    {
        EnqueueCalendarChanges();
        return base.SaveChangesAsync(cancellationToken);
    }

    public override int SaveChanges()
    {
        EnqueueCalendarChanges();
        return base.SaveChanges();
    }

    private void EnqueueCalendarChanges()
    {
        var taskIds = ChangeTracker.Entries<TaskEntity>()
            .Where(e => e.State is EntityState.Added or EntityState.Modified)
            .Select(e => e.Entity.Id).ToList();
        foreach (var taskId in taskIds)
            if (!CalendarSyncEntries.Local.Any(e => e.TaskId == taskId && Entry(e).State == EntityState.Added))
                CalendarSyncEntries.Add(new CalendarSyncEntry { TaskId = taskId });
    }
}
