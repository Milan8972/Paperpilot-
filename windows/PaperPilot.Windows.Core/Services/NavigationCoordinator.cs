using System;
using System.Collections.Generic;
using System.Linq;
using PaperPilot.Windows.Models;

namespace PaperPilot.Windows.Services;

/// <summary>
/// Manages sidebar navigation sections, back-navigation history stack, tool route resolution,
/// and global search across both PDF tools and local PDF documents.
/// </summary>
public sealed class NavigationCoordinator
{
    /// <summary>
    /// Core 6 sidebar destinations matching the primary PaperPilot desktop reference layout.
    /// </summary>
    public static readonly IReadOnlyList<string> SidebarSections = new[]
    {
        "Home",
        "AllDocuments",
        "Recent",
        "Favorites",
        "PdfTools",
        "Settings"
    };

    /// <summary>
    /// Full set of 9 sidebar navigation destinations including Workspace, Batch Processing, and Help.
    /// </summary>
    public static readonly IReadOnlyList<string> ExtendedSidebarSections = new[]
    {
        "Home",
        "AllDocuments",
        "Recent",
        "Favorites",
        "PdfTools",
        "Workspace",
        "Batch",
        "Settings",
        "Help"
    };

    public static readonly IReadOnlySet<string> ValidSections = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
    {
        "Home",
        "AllDocuments",
        "Recent",
        "Favorites",
        "PdfTools",
        "Workspace",
        "Batch",
        "Settings",
        "Help"
    };

    private readonly Stack<string> _history = new();

    public string CurrentSection { get; private set; } = "Home";
    public bool CanGoBack => _history.Count > 0;
    public int HistoryDepth => _history.Count;

    public string NavigateTo(string section)
    {
        if (string.IsNullOrWhiteSpace(section) || !ValidSections.Contains(section))
            throw new ArgumentException($"Unknown navigation section: '{section}'", nameof(section));

        if (!string.Equals(CurrentSection, section, StringComparison.OrdinalIgnoreCase))
        {
            _history.Push(CurrentSection);
            CurrentSection = section;
        }
        return CurrentSection;
    }

    public string GoBack()
    {
        if (_history.Count == 0)
        {
            CurrentSection = "Home";
            return CurrentSection;
        }

        CurrentSection = _history.Pop();
        return CurrentSection;
    }

    public void ResetToHome()
    {
        _history.Clear();
        CurrentSection = "Home";
    }

    /// <summary>
    /// Maps every tool ID to the target UI destination section and right-side inspector group.
    /// </summary>
    public static (string TargetSection, string InspectorGroup) ResolveToolRoute(string toolId) => toolId switch
    {
        "doc_manager" => ("AllDocuments", "Properties"),
        "read" => ("Workspace", "Properties"),
        "edit" or "annotate" => ("Workspace", "Edit"),
        "merge" or "split" or "compress" or "organize" or "watermark" => ("Workspace", "Organize"),
        "convert" or "scan_ocr" or "ocr" => ("Workspace", "Convert"),
        "sign_fill" or "bulk_sign" or "create_form" or "protect" or "redact" or "compare" => ("Workspace", "Security"),
        "ai_assistant" or "batch_templates" => ("Workspace", "Workflows"),
        _ => ("Workspace", "Properties")
    };

    /// <summary>
    /// Runs live global search across available PDF tools and local PDF documents.
    /// </summary>
    public static IReadOnlyList<GlobalSearchResult> SearchGlobal(
        string? query,
        IEnumerable<PdfToolDefinition> tools,
        IEnumerable<LocalPdfFileItem> documents,
        int maxTools = 6,
        int maxDocuments = 6)
    {
        var results = new List<GlobalSearchResult>();
        var q = (query ?? string.Empty).Trim();
        if (string.IsNullOrEmpty(q))
            return results;

        foreach (var tool in tools
            .Where(t =>
                t.Title.Contains(q, StringComparison.OrdinalIgnoreCase) ||
                t.Description.Contains(q, StringComparison.OrdinalIgnoreCase) ||
                t.CategoryLabel.Contains(q, StringComparison.OrdinalIgnoreCase) ||
                t.Id.Contains(q, StringComparison.OrdinalIgnoreCase))
            .Take(maxTools))
        {
            results.Add(new GlobalSearchResult(
                Kind: "Tool",
                IdOrPath: tool.Id,
                Title: tool.Title,
                Subtitle: $"{tool.CategoryLabel} • {tool.Description}",
                Glyph: tool.Glyph));
        }

        foreach (var doc in documents
            .Where(d =>
                d.FileName.Contains(q, StringComparison.OrdinalIgnoreCase) ||
                d.FolderName.Contains(q, StringComparison.OrdinalIgnoreCase))
            .Take(maxDocuments))
        {
            results.Add(new GlobalSearchResult(
                Kind: "Document",
                IdOrPath: doc.FilePath,
                Title: doc.FileName,
                Subtitle: $"{doc.FolderName} • {doc.SizeDisplay} • {doc.LastOpenedDisplay}",
                Glyph: "\uEA90"));
        }

        return results;
    }

    /// <summary>
    /// Validates whether a dropped/selected file path is a supported PDF file before opening.
    /// </summary>
    public static (bool IsValid, string? ErrorMessage) ValidatePdfExtension(string? filePath)
    {
        if (string.IsNullOrWhiteSpace(filePath))
            return (false, "No file path was provided.");

        string ext = System.IO.Path.GetExtension(filePath);
        if (!string.Equals(ext, ".pdf", StringComparison.OrdinalIgnoreCase))
            return (false, $"Unsupported file type '{(string.IsNullOrEmpty(ext) ? "(none)" : ext)}'. Please select a valid .pdf document.");

        return (true, null);
    }
}
