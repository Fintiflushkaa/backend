namespace Infrastructure.Calendar;

public sealed class CalendarOptions
{
    public string Address { get; set; } = "http://localhost:9090";
    public string InternalApiKey { get; set; } = "";
    public int TimeoutSeconds { get; set; } = 15;
}
