using System;
using System.IO;

namespace PaperPilot.Windows.Services;

public static class AppLogger
{
    private static readonly object Sync = new();
    public static string LogDirectory { get; } = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "PaperPilot", "logs");

    private static readonly string LogPath = Path.Combine(LogDirectory, "paperpilot.log");

    public static void Info(string message) => Write("INFO", message);
    public static void Error(string message, Exception? ex = null) =>
        Write("ERROR", ex is null ? message : $"{message} | {ex.GetType().Name}: {ex.Message}");

    private static void Write(string level, string message)
    {
        try
        {
            lock (Sync)
            {
                var dir = Path.GetDirectoryName(LogPath);
                if (!string.IsNullOrWhiteSpace(dir)) Directory.CreateDirectory(dir);
                File.AppendAllText(LogPath, $"[{DateTime.UtcNow:O}] [{level}] {message}{Environment.NewLine}");
            }
        }
        catch
        {
            // Never crash UI on logging failure
        }
    }
}
