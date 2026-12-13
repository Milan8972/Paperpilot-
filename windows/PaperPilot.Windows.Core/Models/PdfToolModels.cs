using System;
using System.Collections.Generic;

namespace PaperPilot.Windows.Models;

public enum PdfToolCategory
{
    ReadAndEdit,
    Organize,
    ConvertAndOcr,
    SignAndForms,
    ProtectAndCompare,
    Workflows
}

public enum AppThemePreference
{
    System,
    Light,
    Dark
}

public sealed record PdfToolDefinition(
    string Id,
    string Title,
    string Description,
    PdfToolCategory Category,
    string CategoryLabel,
    string Glyph,
    bool IsQuickAction = false,
    bool RequiresOnlineOptional = false
);

public sealed record OpenDocumentTab(
    string FilePath,
    string FileName,
    int PageCount,
    long FileSizeBytes,
    bool IsEncrypted,
    string ExtractedPreviewText,
    int CurrentPage = 1,
    string? Author = null,
    string? Title = null,
    bool HasUnsavedEdits = false
)
{
    public string SizeDisplay => FormatBytes(FileSizeBytes);
    public string PageSummary => PageCount == 1 ? "1 page" : $"{PageCount} pages";

    public static string FormatBytes(long bytes)
    {
        if (bytes >= 1024L * 1024L * 1024L) return $"{bytes / (1024.0 * 1024.0 * 1024.0):0.00} GB";
        if (bytes >= 1024L * 1024L) return $"{bytes / (1024.0 * 1024.0):0.0} MB";
        if (bytes >= 1024L) return $"{bytes / 1024.0:0} KB";
        return $"{bytes} B";
    }
}

public sealed record LocalPdfFileItem(
    string FilePath,
    string FileName,
    string FolderName,
    long FileSizeBytes,
    DateTime LastOpenedUtc,
    bool IsFavorite
)
{
    public string SizeDisplay => OpenDocumentTab.FormatBytes(FileSizeBytes);
    public string LastOpenedDisplay => FormatRelativeDate(LastOpenedUtc.ToLocalTime());
    public string FavoriteGlyph => IsFavorite ? "\uE735" : "\uE734";
    public string SubtitleLine => $"{FolderName} • {SizeDisplay} • {LastOpenedDisplay}";

    public static string FormatRelativeDate(DateTime localTime)
    {
        var today = DateTime.Now.Date;
        if (localTime.Date == today) return $"Today, {localTime:h:mm tt}";
        if (localTime.Date == today.AddDays(-1)) return $"Yesterday, {localTime:h:mm tt}";
        return localTime.ToString("MMM d, yyyy");
    }
}

public sealed record ActivityLogEntry(
    long Id,
    string ActionType,
    string Title,
    string FileName,
    string Detail,
    DateTime TimestampUtc,
    string Glyph,
    string AccentKind // "Red", "Amber", "Blue", "Green"
)
{
    public string RelativeTimestamp => FormatRelativeAge(DateTime.UtcNow - TimestampUtc);

    public static string FormatRelativeAge(TimeSpan age)
    {
        if (age.TotalSeconds < 60) return "Just now";
        if (age.TotalMinutes < 60) return $"{(int)age.TotalMinutes}m ago";
        if (age.TotalHours < 24) return $"{(int)age.TotalHours}h ago";
        if (age.TotalDays < 7) return $"{(int)age.TotalDays}d ago";
        return $"{(int)(age.TotalDays / 7)}w ago";
    }
}

public sealed record StorageUsageSummary(
    long UsedBytes,
    long QuotaBytes,
    int TrackedDocumentCount,
    long ManagedWorkspaceBytes,
    long CacheBytes,
    long DriveFreeBytes = 0
)
{
    public long AvailableBytes => Math.Max(0L, QuotaBytes - UsedBytes);
    public double Ratio => QuotaBytes <= 0 ? 0.0 : Math.Clamp((double)UsedBytes / QuotaBytes, 0.0, 1.0);
    public int Percentage => (int)Math.Round(Ratio * 100.0);
    public string PercentageDisplay => $"{Percentage}%";
    public string UsedVsTotalDisplay => $"{OpenDocumentTab.FormatBytes(UsedBytes)} / {OpenDocumentTab.FormatBytes(QuotaBytes)}";
    public string AvailableDisplay => $"{OpenDocumentTab.FormatBytes(AvailableBytes)} available";
    public string DriveFreeDisplay => DriveFreeBytes > 0 ? $"{OpenDocumentTab.FormatBytes(DriveFreeBytes)} free on drive" : string.Empty;
}

public sealed record GlobalSearchResult(
    string Kind, // "Tool" or "Document"
    string IdOrPath,
    string Title,
    string Subtitle,
    string Glyph
)
{
    public bool IsTool => string.Equals(Kind, "Tool", StringComparison.OrdinalIgnoreCase);
    public string BadgeLabel => IsTool ? "TOOL" : "PDF";
}

public sealed record AppSettingsModel(
    AppThemePreference Theme,
    string DefaultSaveDirectory,
    long StorageQuotaBytes,
    string OcrLanguageTag,
    bool RememberWindowSize,
    int WindowWidth,
    int WindowHeight,
    bool OnlineAiEnabled
);

public sealed record PdfOperationResult(
    bool Success,
    string OperationName,
    string Message,
    string? OutputPath = null,
    long InputBytes = 0,
    long OutputBytes = 0,
    bool Verified = false
);

public sealed record PdfCompareResult(
    bool Success,
    int LeftPageCount,
    int RightPageCount,
    int MatchingPages,
    int DifferingPages,
    IReadOnlyList<string> DiffSummaries,
    string? ReportOutputPath = null
);

public sealed record PdfTemplateDefinition(
    string Id,
    string Name,
    string Category,
    string Description,
    string DefaultHeading,
    IReadOnlyList<string> DefaultSections
);

public sealed record WorkspaceEditSnapshot(
    string FilePath,
    string Description,
    DateTime TimestampUtc
);
