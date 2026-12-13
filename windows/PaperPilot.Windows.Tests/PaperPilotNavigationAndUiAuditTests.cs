using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using PaperPilot.Windows.Engines;
using PaperPilot.Windows.Models;
using PaperPilot.Windows.Services;
using PdfSharpCore.Drawing;
using PdfSharpCore.Pdf;
using Xunit;

namespace PaperPilot.Windows.Tests;

/// <summary>
/// Automated verification tests covering PaperPilot Windows navigation routes, back-stack history,
/// Quick Actions & 20 PDF tool mappings, global search (tools + documents), file upload validation,
/// real storage usage (used + available), recent documents CRUD (including delete), activity logs,
/// and theme persistence across restarts.
/// </summary>
public sealed class PaperPilotNavigationAndUiAuditTests : IDisposable
{
    private readonly string _tempRoot;
    private readonly LocalWindowsPdfEngineService _engine;

    public PaperPilotNavigationAndUiAuditTests()
    {
        _tempRoot = Path.Combine(Path.GetTempPath(), "PaperPilotNavUiTests_" + Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(_tempRoot);
        _engine = new LocalWindowsPdfEngineService();
    }

    public void Dispose()
    {
        try
        {
            if (Directory.Exists(_tempRoot))
                Directory.Delete(_tempRoot, recursive: true);
        }
        catch
        {
            // Ignore Windows file-handle cleanup races
        }
    }

    private string CreateSamplePdf(string fileName, string content = "PaperPilot sample content")
    {
        string path = Path.Combine(_tempRoot, fileName);
        using var doc = new PdfDocument();
        var page = doc.AddPage();
        using var gfx = XGraphics.FromPdfPage(page);
        gfx.DrawString(content, new XFont("Segoe UI", 12, XFontStyle.Regular), XBrushes.Black, new XPoint(48, 72));
        doc.Save(path);
        return path;
    }

    [Fact]
    public void SidebarNavigation_AllSixRoutesAndBackHistoryStack_WorkReliably()
    {
        var nav = new NavigationCoordinator();
        Assert.Equal("Home", nav.CurrentSection);
        Assert.False(nav.CanGoBack);

        // Verify exact 6 sidebar sections in reference order
        Assert.Equal(
            new[] { "Home", "AllDocuments", "Recent", "Favorites", "PdfTools", "Settings" },
            NavigationCoordinator.SidebarSections);

        foreach (var section in NavigationCoordinator.SidebarSections.Skip(1))
        {
            Assert.Equal(section, nav.NavigateTo(section));
            Assert.True(nav.CanGoBack);
        }

        // Navigate into Workspace and verify back stack unwinds in reverse order
        Assert.Equal("Workspace", nav.NavigateTo("Workspace"));
        Assert.Equal("Settings", nav.GoBack());
        Assert.Equal("PdfTools", nav.GoBack());
        Assert.Equal("Favorites", nav.GoBack());
        Assert.Equal("Recent", nav.GoBack());
        Assert.Equal("AllDocuments", nav.GoBack());
        Assert.Equal("Home", nav.GoBack());
        Assert.False(nav.CanGoBack);

        // Duplicate navigation to the same section does not pollute history
        nav.NavigateTo("Home");
        Assert.False(nav.CanGoBack);

        // Unknown route throws ArgumentException
        Assert.Throws<ArgumentException>(() => nav.NavigateTo("NonExistentRoute"));
    }

    [Fact]
    public void AllQuickActionsAnd20Tools_ResolveToValidSectionsAndInspectorGroups()
    {
        var quickActionIds = new[]
        {
            "read", "edit", "merge", "split", "compress",
            "convert", "scan_ocr", "sign_fill", "protect", "compare"
        };

        var extraToolIds = new[]
        {
            "annotate", "organize", "ocr", "bulk_sign", "create_form",
            "redact", "watermark", "ai_assistant", "doc_manager", "batch_templates"
        };

        var all20 = quickActionIds.Concat(extraToolIds).ToList();
        Assert.Equal(20, all20.Count);

        foreach (var id in all20)
        {
            var (targetSection, inspectorGroup) = NavigationCoordinator.ResolveToolRoute(id);
            Assert.True(NavigationCoordinator.ValidSections.Contains(targetSection), $"Invalid section for {id}");
            Assert.False(string.IsNullOrWhiteSpace(inspectorGroup), $"Missing inspector group for {id}");
        }

        Assert.Equal(("AllDocuments", "Properties"), NavigationCoordinator.ResolveToolRoute("doc_manager"));
        Assert.Equal(("Workspace", "Edit"), NavigationCoordinator.ResolveToolRoute("edit"));
        Assert.Equal(("Workspace", "Organize"), NavigationCoordinator.ResolveToolRoute("merge"));
        Assert.Equal(("Workspace", "Convert"), NavigationCoordinator.ResolveToolRoute("convert"));
        Assert.Equal(("Workspace", "Security"), NavigationCoordinator.ResolveToolRoute("protect"));
        Assert.Equal(("Workspace", "Workflows"), NavigationCoordinator.ResolveToolRoute("ai_assistant"));
    }

    [Fact]
    public void GlobalSearch_ReturnsMatchingToolsAndDocuments_AndHandlesEmptyQueries()
    {
        var tools = new List<PdfToolDefinition>
        {
            new("merge", "Merge PDF", "Combine multiple PDFs into one verified document", PdfToolCategory.Organize, "Organize", "\uE8FD", true),
            new("convert", "Convert PDF", "PDF to DOCX, XLSX, HTML, TXT, PNG & DOCX to PDF", PdfToolCategory.ConvertAndOcr, "Convert & OCR", "\uE8AB", true),
            new("protect", "Protect PDF", "Password encryption, permissions & metadata scrub", PdfToolCategory.ProtectAndCompare, "Security", "\uE72E", true)
        };

        var docs = new List<LocalPdfFileItem>
        {
            new(@"C:\Docs\Project_Report.pdf", "Project_Report.pdf", "Documents", 2_400_000, DateTime.UtcNow, false),
            new(@"C:\Docs\Merged_Contract.pdf", "Merged_Contract.pdf", "PaperPilot", 1_100_000, DateTime.UtcNow, true)
        };

        // Empty query returns empty results
        Assert.Empty(NavigationCoordinator.SearchGlobal("", tools, docs));
        Assert.Empty(NavigationCoordinator.SearchGlobal("   ", tools, docs));

        // Query matching both a tool ("Merge PDF") and a document ("Merged_Contract.pdf")
        var both = NavigationCoordinator.SearchGlobal("merge", tools, docs);
        Assert.Equal(2, both.Count);
        Assert.Contains(both, r => r.IsTool && r.IdOrPath == "merge" && r.BadgeLabel == "TOOL");
        Assert.Contains(both, r => !r.IsTool && r.Title == "Merged_Contract.pdf" && r.BadgeLabel == "PDF");

        // Query matching only document
        var docOnly = NavigationCoordinator.SearchGlobal("Project_Report", tools, docs);
        Assert.Single(docOnly);
        Assert.False(docOnly[0].IsTool);

        // Query matching nothing
        Assert.Empty(NavigationCoordinator.SearchGlobal("zzzz_not_found_1234", tools, docs));
    }

    [Fact]
    public async Task UploadValidation_RejectsNonPdfAndCorruptedPdfGracefully()
    {
        var (okPdf, errPdf) = NavigationCoordinator.ValidatePdfExtension(@"C:\Files\report.pdf");
        Assert.True(okPdf);
        Assert.Null(errPdf);

        var (okTxt, errTxt) = NavigationCoordinator.ValidatePdfExtension(@"C:\Files\notes.txt");
        Assert.False(okTxt);
        Assert.Contains(".txt", errTxt, StringComparison.OrdinalIgnoreCase);

        var (okEmpty, errEmpty) = NavigationCoordinator.ValidatePdfExtension("");
        Assert.False(okEmpty);
        Assert.NotNull(errEmpty);

        // Corrupted PDF (valid .pdf extension but invalid content without %PDF header)
        string corruptPdf = Path.Combine(_tempRoot, "corrupted.pdf");
        await File.WriteAllTextAsync(corruptPdf, "NOT A VALID PDF HEADER");
        await Assert.ThrowsAsync<InvalidDataException>(() => _engine.InspectDocumentAsync(corruptPdf));
    }

    [Fact]
    public void StorageUsage_CalculatesRealUsedAvailableTotalAndPercentage()
    {
        string dataRoot = Path.Combine(_tempRoot, "StorageData");
        var persistence = new WorkspacePersistenceService(dataRoot);

        long quota = 10L * 1024L * 1024L; // 10 MB
        string isolatedSaveDir = Path.Combine(_tempRoot, "SavedStorage");
        Directory.CreateDirectory(isolatedSaveDir);
        persistence.SaveSettings(persistence.LoadSettings() with
        {
            StorageQuotaBytes = quota,
            DefaultSaveDirectory = isolatedSaveDir
        });

        string pdf = CreateSamplePdf("Budget_2026.pdf", "Annual budget document");
        persistence.RecordOpenedDocument(pdf);

        var usage = persistence.CalculateStorageUsage();
        long fileBytes = new FileInfo(pdf).Length;

        Assert.Equal(quota, usage.QuotaBytes);
        Assert.True(usage.UsedBytes >= fileBytes);
        Assert.Equal(Math.Max(0L, quota - usage.UsedBytes), usage.AvailableBytes);
        Assert.Contains("available", usage.AvailableDisplay, StringComparison.OrdinalIgnoreCase);
        Assert.InRange(usage.Percentage, 0, 100);
        Assert.Equal(1, usage.TrackedDocumentCount);
    }

    [Fact]
    public void ThemePreference_PersistsLightDarkAndSystemAcrossRestarts()
    {
        string dataRoot = Path.Combine(_tempRoot, "ThemeData");

        foreach (var theme in new[] { AppThemePreference.Dark, AppThemePreference.Light, AppThemePreference.System })
        {
            var session1 = new WorkspacePersistenceService(dataRoot);
            session1.SaveSettings(session1.LoadSettings() with { Theme = theme });

            // Simulate full app restart with a fresh persistence service instance
            var session2 = new WorkspacePersistenceService(dataRoot);
            Assert.Equal(theme, session2.LoadSettings().Theme);
        }
    }

    [Fact]
    public void RecentDocumentsCrudAndActivityLog_TrackOpenRenameFavoriteRemoveAndDelete()
    {
        string dataRoot = Path.Combine(_tempRoot, "CrudData");
        var persistence = new WorkspacePersistenceService(dataRoot);

        string pdf = CreateSamplePdf("Draft_Proposal.pdf", "Proposal details");
        persistence.RecordOpenedDocument(pdf);
        persistence.RecordActivity("Opened", "Opened", "Draft_Proposal.pdf", "1 page", "\uEA90", "Red");
        persistence.RecordActivity("Edited", "Edited", "Draft_Proposal.pdf", "Added text", "\uE70F", "Amber");
        persistence.RecordActivity("Merged", "Merged 2 files", "Merged.pdf", "Merged cleanly", "\uE8FD", "Blue");
        persistence.RecordActivity("Converted", "Converted to DOCX", "Draft_Proposal.docx", "Exported DOCX", "\uE8AB", "Cyan");

        var activities = persistence.GetRecentActivity(10);
        Assert.Equal(4, activities.Count);
        Assert.Equal("Cyan", activities[0].AccentKind);
        Assert.Equal("Blue", activities[1].AccentKind);
        Assert.Equal("Amber", activities[2].AccentKind);
        Assert.Equal("Red", activities[3].AccentKind);

        // Favorite toggle
        Assert.True(persistence.ToggleFavorite(pdf));
        Assert.True(persistence.GetRecentDocuments().Single().IsFavorite);

        // Rename path update
        string renamedPath = Path.Combine(_tempRoot, "Final_Proposal.pdf");
        File.Move(pdf, renamedPath);
        persistence.UpdateDocumentPathAfterRename(pdf, renamedPath);
        Assert.Equal("Final_Proposal.pdf", persistence.GetRecentDocuments().Single().FileName);

        // Delete document from disk removes both file and recent record
        bool deleted = persistence.DeleteDocumentFromDisk(renamedPath);
        Assert.True(deleted);
        Assert.False(File.Exists(renamedPath));
        Assert.Empty(persistence.GetRecentDocuments());
    }
}
