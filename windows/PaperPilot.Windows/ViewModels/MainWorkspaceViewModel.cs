using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using CommunityToolkit.Mvvm.ComponentModel;
using PaperPilot.Windows.Engines;
using PaperPilot.Windows.Models;
using PaperPilot.Windows.Services;

namespace PaperPilot.Windows.ViewModels;

public partial class MainWorkspaceViewModel : ObservableObject
{
    public IPdfEngineService PdfEngine { get; }
    public WorkspacePersistenceService Persistence { get; }
    public NavigationCoordinator Navigation { get; } = new();

    private readonly List<LocalPdfFileItem> _allDocumentsBacking = new();
    private readonly Stack<WorkspaceEditSnapshot> _undoStack = new();
    private readonly Stack<WorkspaceEditSnapshot> _redoStack = new();

    /// <summary>
    /// Complete 20-tool PaperPilot catalogue. First 10 match the exact 5x2 Quick Actions grid.
    /// </summary>
    public IReadOnlyList<PdfToolDefinition> AllTools { get; } = new List<PdfToolDefinition>
    {
        // 1-10: Exact Quick Actions (5x2 on Home Dashboard)
        new("read", "Read PDF", "High-DPI visual PDF viewer with tabs, zoom & search", PdfToolCategory.ReadAndEdit, "Read & Edit", "\uE8F1", true),
        new("edit", "Edit PDF", "Add text overlays and non-destructive page edits", PdfToolCategory.ReadAndEdit, "Read & Edit", "\uE70F", true),
        new("merge", "Merge PDF", "Combine multiple PDFs into one verified document", PdfToolCategory.Organize, "Organize", "\uE8FD", true),
        new("split", "Split PDF", "Extract custom page ranges into a new PDF", PdfToolCategory.Organize, "Organize", "\uE8C6", true),
        new("compress", "Compress PDF", "Optimize PDF content streams to reduce file size", PdfToolCategory.Organize, "Organize", "\uE73F", true),
        new("convert", "Convert PDF", "PDF to DOCX, XLSX, HTML, TXT, PNG & DOCX to PDF", PdfToolCategory.ConvertAndOcr, "Convert & OCR", "\uE8AB", true),
        new("scan_ocr", "Scan & OCR", "Images to PDF & offline Windows OCR text extraction", PdfToolCategory.ConvertAndOcr, "Convert & OCR", "\uE722", true),
        new("sign_fill", "Sign & Fill", "Place typed or image signatures with local timestamp", PdfToolCategory.SignAndForms, "Sign & Forms", "\uEE56", true),
        new("protect", "Protect PDF", "Password encryption, permissions & metadata scrub", PdfToolCategory.ProtectAndCompare, "Security", "\uE72E", true),
        new("compare", "Compare PDF", "Page-by-page text diff with exportable PDF report", PdfToolCategory.ProtectAndCompare, "Security", "\uE9A1", true),

        // 11-20: Complete 20-tool catalogue accessible from PDF Tools
        new("annotate", "Annotate PDF", "Add highlights, sticky notes & red review stamps", PdfToolCategory.ReadAndEdit, "Read & Edit", "\uE7E6"),
        new("organize", "Organize Pages", "Reorder, subset & rotate PDF pages cleanly", PdfToolCategory.Organize, "Organize", "\uE8A9"),
        new("ocr", "OCR Recognition", "Run offline Windows OCR on scanned PDF pages", PdfToolCategory.ConvertAndOcr, "Convert & OCR", "\uE8C1"),
        new("bulk_sign", "Bulk PDF Signature", "Sign multiple local PDFs in one local batch queue", PdfToolCategory.SignAndForms, "Sign & Forms", "\uE762"),
        new("create_form", "Create Fillable Forms", "Build structured form PDFs with custom fields", PdfToolCategory.SignAndForms, "Sign & Forms", "\uE9D5"),
        new("redact", "Redact PDF", "Permanently strip sensitive terms & verify zero hits", PdfToolCategory.ProtectAndCompare, "Security", "\uE71A"),
        new("watermark", "Watermark & Page Numbers", "Diagonal watermarks and automatic page numbering", PdfToolCategory.Organize, "Organize", "\uE8EC"),
        new("ai_assistant", "AI PDF Assistant", "Offline local document analyzer & keyword summary", PdfToolCategory.Workflows, "Workflows", "\uE99A", false, false),
        new("doc_manager", "Document Manager", "Browse, search, sort, favorite & organize local PDFs", PdfToolCategory.Workflows, "Workflows", "\uE8B7"),
        new("batch_templates", "Batch & Templates", "Multi-file batch actions & ready-to-use PDF templates", PdfToolCategory.Workflows, "Workflows", "\uE8F9")
    };

    public IReadOnlyList<PdfTemplateDefinition> Templates { get; } = new List<PdfTemplateDefinition>
    {
        new("invoice", "Business Invoice", "Finance", "Client billing invoice with line items & totals", "INVOICE",
            new[] { "Bill To / Client Details", "Invoice Number & Due Date", "Itemized Services & Subtotal", "Payment Instructions" }),
        new("report", "Project Report", "Business", "Structured technical or executive summary report", "PROJECT REPORT",
            new[] { "Executive Summary", "Project Milestones & Progress", "Key Findings & Metrics", "Next Steps" }),
        new("agreement", "Service Agreement", "Legal", "Standard two-party agreement outline", "SERVICE AGREEMENT",
            new[] { "Parties & Effective Date", "Scope of Services", "Compensation & Terms", "Signatures" }),
        new("meeting", "Meeting Notes", "Productivity", "Agenda, attendees, decisions & action items", "MEETING NOTES",
            new[] { "Date, Location & Attendees", "Agenda Topics", "Key Decisions", "Action Items & Owners" }),
        new("checklist", "Inspection Checklist", "Operations", "Verification checklist for field or review work", "CHECKLIST",
            new[] { "Project / Reference ID", "Verification Items", "Observations", "Reviewer Sign-Off" })
    };

    public ObservableCollection<PdfToolDefinition> FilteredTools { get; } = new();
    public ObservableCollection<OpenDocumentTab> OpenTabs { get; } = new();
    public ObservableCollection<LocalPdfFileItem> AllDocuments { get; } = new();
    public ObservableCollection<LocalPdfFileItem> RecentDocuments { get; } = new();
    public ObservableCollection<LocalPdfFileItem> HomeRecentDocuments { get; } = new();
    public ObservableCollection<LocalPdfFileItem> FavoriteDocuments { get; } = new();
    public ObservableCollection<ActivityLogEntry> RecentActivities { get; } = new();
    public ObservableCollection<ActivityLogEntry> HomeActivities { get; } = new();
    public ObservableCollection<GlobalSearchResult> GlobalSearchResults { get; } = new();

    [ObservableProperty]
    private OpenDocumentTab? _activeTab;

    [ObservableProperty]
    private StorageUsageSummary _storageSummary;

    [ObservableProperty]
    private AppSettingsModel _settings;

    [ObservableProperty]
    private bool _isBusy;

    [ObservableProperty]
    private string _statusMessage = "100% Offline • Local workspace ready";

    [ObservableProperty]
    private string _lastErrorMessage = string.Empty;

    [ObservableProperty]
    private string _searchQuery = string.Empty;

    [ObservableProperty]
    private string _sortOrder = "DateDesc";

    [ObservableProperty]
    private PdfToolCategory? _selectedToolCategory;

    public bool CanUndo => _undoStack.Count > 0;
    public bool CanRedo => _redoStack.Count > 0;

    public MainWorkspaceViewModel(IPdfEngineService pdfEngine, WorkspacePersistenceService persistence)
    {
        PdfEngine = pdfEngine;
        Persistence = persistence;
        _settings = Persistence.LoadSettings();
        _storageSummary = Persistence.CalculateStorageUsage();

        ApplyToolFilter();
        RefreshAllCollections();
    }

    public void RefreshAllCollections()
    {
        LoadAllDocumentsFromDiskAndDb();
        ApplyDocumentFilters();
        RefreshActivities();
        StorageSummary = Persistence.CalculateStorageUsage();
    }

    private void LoadAllDocumentsFromDiskAndDb()
    {
        _allDocumentsBacking.Clear();
        var byPath = new Dictionary<string, LocalPdfFileItem>(StringComparer.OrdinalIgnoreCase);

        // 1. Load persisted recent & favorite records first
        foreach (var item in Persistence.GetRecentDocuments(200))
        {
            if (File.Exists(item.FilePath))
            {
                byPath[item.FilePath] = item;
            }
        }

        // 2. Discover local PDFs in Default Save Dir, Documents, Downloads, Desktop
        var scanFolders = new (string Label, string Dir)[]
        {
            ("PaperPilot", Settings.DefaultSaveDirectory),
            ("Documents", Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments)),
            ("Downloads", Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads")),
            ("Desktop", Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory))
        };

        foreach (var (label, dir) in scanFolders)
        {
            if (string.IsNullOrWhiteSpace(dir) || !Directory.Exists(dir)) continue;
            try
            {
                foreach (var path in Directory.EnumerateFiles(dir, "*.pdf", SearchOption.TopDirectoryOnly).Take(100))
                {
                    if (byPath.ContainsKey(path)) continue;
                    try
                    {
                        var fi = new FileInfo(path);
                        byPath[fi.FullName] = new LocalPdfFileItem(
                            FilePath: fi.FullName,
                            FileName: fi.Name,
                            FolderName: label,
                            FileSizeBytes: fi.Length,
                            LastOpenedUtc: fi.LastWriteTimeUtc,
                            IsFavorite: false);
                    }
                    catch { }
                }
            }
            catch { }
        }

        _allDocumentsBacking.AddRange(byPath.Values);
    }

    public void ApplyDocumentFilters()
    {
        AllDocuments.Clear();
        RecentDocuments.Clear();
        HomeRecentDocuments.Clear();
        FavoriteDocuments.Clear();

        var q = (SearchQuery ?? string.Empty).Trim();

        // Persisted Recent Documents (strictly real opened/processed documents)
        var persistedRecents = Persistence.GetRecentDocuments(100)
            .Where(r => File.Exists(r.FilePath))
            .ToList();

        foreach (var r in persistedRecents)
        {
            if (string.IsNullOrEmpty(q) || r.FileName.Contains(q, StringComparison.OrdinalIgnoreCase))
            {
                RecentDocuments.Add(r);
                if (HomeRecentDocuments.Count < 4)
                    HomeRecentDocuments.Add(r);
            }
        }

        // If user has not opened files yet, keep HomeRecentDocuments honest (empty or populated only from real local files on disk if desired; empty state prompts Open PDF!)
        IEnumerable<LocalPdfFileItem> allSeq = _allDocumentsBacking;
        if (!string.IsNullOrEmpty(q))
        {
            allSeq = allSeq.Where(d =>
                d.FileName.Contains(q, StringComparison.OrdinalIgnoreCase) ||
                d.FolderName.Contains(q, StringComparison.OrdinalIgnoreCase));
        }

        allSeq = SortOrder switch
        {
            "NameAsc" => allSeq.OrderBy(d => d.FileName, StringComparer.OrdinalIgnoreCase),
            "SizeDesc" => allSeq.OrderByDescending(d => d.FileSizeBytes),
            _ => allSeq.OrderByDescending(d => d.LastOpenedUtc)
        };

        foreach (var d in allSeq)
        {
            AllDocuments.Add(d);
            if (d.IsFavorite)
                FavoriteDocuments.Add(d);
        }
    }

    public void RefreshActivities()
    {
        RecentActivities.Clear();
        HomeActivities.Clear();
        foreach (var entry in Persistence.GetRecentActivity(30))
        {
            RecentActivities.Add(entry);
            if (HomeActivities.Count < 4)
                HomeActivities.Add(entry);
        }
    }

    public void ApplyToolFilter()
    {
        FilteredTools.Clear();
        var q = (SearchQuery ?? string.Empty).Trim();
        foreach (var tool in AllTools)
        {
            if (SelectedToolCategory.HasValue && tool.Category != SelectedToolCategory.Value)
                continue;
            if (!string.IsNullOrEmpty(q) &&
                !tool.Title.Contains(q, StringComparison.OrdinalIgnoreCase) &&
                !tool.Description.Contains(q, StringComparison.OrdinalIgnoreCase) &&
                !tool.CategoryLabel.Contains(q, StringComparison.OrdinalIgnoreCase))
                continue;
            FilteredTools.Add(tool);
        }
    }

    public void UpdateGlobalSearchResults()
    {
        GlobalSearchResults.Clear();
        var matches = NavigationCoordinator.SearchGlobal(SearchQuery, AllTools, _allDocumentsBacking, maxTools: 6, maxDocuments: 6);
        foreach (var item in matches)
            GlobalSearchResults.Add(item);
    }

    public void UpdateSettings(AppSettingsModel updated)
    {
        Settings = updated;
        Persistence.SaveSettings(updated);
        StorageSummary = Persistence.CalculateStorageUsage();
    }

    public async Task<bool> OpenFileAsync(string filePath, bool recordActivity = true, CancellationToken ct = default)
    {
        try
        {
            LastErrorMessage = string.Empty;
            var (isValidExt, extErr) = NavigationCoordinator.ValidatePdfExtension(filePath);
            if (!isValidExt)
            {
                LastErrorMessage = extErr ?? "Unsupported file format. Please select a PDF file.";
                StatusMessage = LastErrorMessage;
                return false;
            }

            IsBusy = true;
            StatusMessage = $"Opening {Path.GetFileName(filePath)}...";
            var tab = await PdfEngine.InspectDocumentAsync(filePath, ct);

            int existingIdx = -1;
            for (int i = 0; i < OpenTabs.Count; i++)
            {
                if (string.Equals(OpenTabs[i].FilePath, tab.FilePath, StringComparison.OrdinalIgnoreCase))
                {
                    existingIdx = i;
                    break;
                }
            }

            if (existingIdx >= 0)
                OpenTabs[existingIdx] = tab;
            else
                OpenTabs.Add(tab);

            ActiveTab = tab;
            Persistence.RecordOpenedDocument(tab.FilePath);
            if (recordActivity)
            {
                Persistence.RecordActivity("Opened", "Opened", tab.FileName, $"{tab.PageSummary} • {tab.SizeDisplay}", "\uEA90", "Red");
            }
            RefreshAllCollections();
            StatusMessage = $"Opened {tab.FileName} ({tab.PageSummary}, {tab.SizeDisplay}) — original file preserved.";
            return true;
        }
        catch (Exception ex)
        {
            AppLogger.Error($"OpenFileAsync failed for {filePath}", ex);
            LastErrorMessage = $"Could not open '{Path.GetFileName(filePath)}': {ex.Message}";
            StatusMessage = LastErrorMessage;
            return false;
        }
        finally
        {
            IsBusy = false;
        }
    }

    public void PushUndoSnapshot(string previousFilePath, string description)
    {
        _undoStack.Push(new WorkspaceEditSnapshot(previousFilePath, description, DateTime.UtcNow));
        _redoStack.Clear();
        OnPropertyChanged(nameof(CanUndo));
        OnPropertyChanged(nameof(CanRedo));
    }

    public async Task<bool> UndoAsync()
    {
        if (_undoStack.Count == 0) return false;
        var prev = _undoStack.Pop();
        if (ActiveTab is not null)
            _redoStack.Push(new WorkspaceEditSnapshot(ActiveTab.FilePath, "Undo step", DateTime.UtcNow));
        OnPropertyChanged(nameof(CanUndo));
        OnPropertyChanged(nameof(CanRedo));
        if (File.Exists(prev.FilePath))
        {
            var ok = await OpenFileAsync(prev.FilePath, recordActivity: false);
            StatusMessage = $"Undid: {prev.Description}";
            return ok;
        }
        return false;
    }

    public async Task<bool> RedoAsync()
    {
        if (_redoStack.Count == 0) return false;
        var next = _redoStack.Pop();
        if (ActiveTab is not null)
            _undoStack.Push(new WorkspaceEditSnapshot(ActiveTab.FilePath, "Redo step", DateTime.UtcNow));
        OnPropertyChanged(nameof(CanUndo));
        OnPropertyChanged(nameof(CanRedo));
        if (File.Exists(next.FilePath))
        {
            var ok = await OpenFileAsync(next.FilePath, recordActivity: false);
            StatusMessage = "Redid last workspace revision.";
            return ok;
        }
        return false;
    }

    public void RecordOperationActivity(string actionType, string title, string fileName, string detail, string glyph, string accentKind)
    {
        Persistence.RecordActivity(actionType, title, fileName, detail, glyph, accentKind);
        RefreshAllCollections();
    }

    public bool ToggleFavorite(string filePath)
    {
        bool fav = Persistence.ToggleFavorite(filePath);
        RefreshAllCollections();
        StatusMessage = fav ? $"Added {Path.GetFileName(filePath)} to Favorites." : $"Removed {Path.GetFileName(filePath)} from Favorites.";
        return fav;
    }

    public void RemoveFromRecent(string filePath)
    {
        Persistence.RemoveFromRecentHistory(filePath);
        RefreshAllCollections();
        StatusMessage = $"Removed {Path.GetFileName(filePath)} from Recent history (original file untouched).";
    }

    public bool DeleteDocumentFromDisk(string filePath)
    {
        try
        {
            CloseTabByPath(filePath);
            string fileName = Path.GetFileName(filePath);
            bool deleted = Persistence.DeleteDocumentFromDisk(filePath);
            if (deleted)
            {
                Persistence.RecordActivity("Deleted", "Deleted PDF", fileName, "Permanently removed from device", "\uE74D", "Red");
                StatusMessage = $"Deleted '{fileName}' from disk.";
            }
            else
            {
                StatusMessage = $"Removed '{fileName}' from history (file was already missing on disk).";
            }
            RefreshAllCollections();
            return deleted;
        }
        catch (Exception ex)
        {
            AppLogger.Error($"DeleteDocumentFromDisk failed for {filePath}", ex);
            LastErrorMessage = $"Could not delete file: {ex.Message}";
            StatusMessage = LastErrorMessage;
            return false;
        }
    }

    public bool RenameDocument(string oldPath, string newFileName)
    {
        if (!File.Exists(oldPath) || string.IsNullOrWhiteSpace(newFileName)) return false;
        string cleanName = newFileName.Trim();
        if (!cleanName.EndsWith(".pdf", StringComparison.OrdinalIgnoreCase))
            cleanName += ".pdf";
        foreach (char invalid in Path.GetInvalidFileNameChars())
            cleanName = cleanName.Replace(invalid, '_');

        string dir = Path.GetDirectoryName(oldPath) ?? Settings.DefaultSaveDirectory;
        string newPath = Path.Combine(dir, cleanName);
        if (File.Exists(newPath))
        {
            StatusMessage = $"A file named '{cleanName}' already exists in this folder.";
            return false;
        }

        File.Move(oldPath, newPath);
        Persistence.UpdateDocumentPathAfterRename(oldPath, newPath);
        Persistence.RecordActivity("Renamed", "Renamed PDF", cleanName, $"Renamed from {Path.GetFileName(oldPath)}", "\uE8AC", "Blue");

        for (int i = 0; i < OpenTabs.Count; i++)
        {
            if (string.Equals(OpenTabs[i].FilePath, oldPath, StringComparison.OrdinalIgnoreCase))
            {
                var updatedTab = OpenTabs[i] with { FilePath = newPath, FileName = cleanName };
                OpenTabs[i] = updatedTab;
                if (ActiveTab is not null && string.Equals(ActiveTab.FilePath, oldPath, StringComparison.OrdinalIgnoreCase))
                    ActiveTab = updatedTab;
            }
        }

        RefreshAllCollections();
        StatusMessage = $"Renamed to {cleanName}.";
        return true;
    }

    public void CloseTabByPath(string filePath)
    {
        var tab = OpenTabs.FirstOrDefault(t => string.Equals(t.FilePath, filePath, StringComparison.OrdinalIgnoreCase));
        if (tab is null) return;
        OpenTabs.Remove(tab);
        if (ActiveTab is not null && string.Equals(ActiveTab.FilePath, filePath, StringComparison.OrdinalIgnoreCase))
            ActiveTab = OpenTabs.Count > 0 ? OpenTabs[^1] : null;
        StatusMessage = $"Closed {tab.FileName}.";
    }

    public string BuildDefaultOutputPath(string sourcePath, string suffix, string extension = ".pdf")
    {
        string saveDir = Directory.Exists(Settings.DefaultSaveDirectory)
            ? Settings.DefaultSaveDirectory
            : (Path.GetDirectoryName(sourcePath) ?? Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments));
        Directory.CreateDirectory(saveDir);
        string baseName = Path.GetFileNameWithoutExtension(sourcePath);
        string candidate = Path.Combine(saveDir, $"{baseName}_{suffix}{extension}");
        int counter = 1;
        while (File.Exists(candidate))
        {
            candidate = Path.Combine(saveDir, $"{baseName}_{suffix}_{counter}{extension}");
            counter++;
        }
        return candidate;
    }
}
