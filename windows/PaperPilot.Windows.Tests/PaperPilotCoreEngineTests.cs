using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Threading.Tasks;
using PaperPilot.Windows.Engines;
using PaperPilot.Windows.Models;
using PaperPilot.Windows.Services;
using PdfSharpCore.Drawing;
using PdfSharpCore.Pdf;
using Xunit;

namespace PaperPilot.Windows.Tests;

public sealed class PaperPilotCoreEngineTests : IDisposable
{
    private readonly string _tempRoot;
    private readonly LocalWindowsPdfEngineService _engine;

    public PaperPilotCoreEngineTests()
    {
        _tempRoot = Path.Combine(Path.GetTempPath(), "PaperPilotTests_" + Guid.NewGuid().ToString("N"));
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
            // Ignore temp cleanup race conditions on Windows file handles
        }
    }

    private string CreateSamplePdf(string fileName, params string[] pageTexts)
    {
        string path = Path.Combine(_tempRoot, fileName);
        using var doc = new PdfDocument();
        doc.Info.Title = Path.GetFileNameWithoutExtension(fileName);
        doc.Info.Author = "PaperPilot Unit Tests";
        var font = new XFont("Segoe UI", 12, XFontStyle.Regular);

        foreach (var text in pageTexts)
        {
            var page = doc.AddPage();
            using var gfx = XGraphics.FromPdfPage(page);
            gfx.DrawString(text, font, XBrushes.Black, new XPoint(48, 72));
        }

        doc.Save(path);
        return path;
    }

    private static string Sha256Hex(string filePath)
    {
        using var sha = SHA256.Create();
        using var stream = File.OpenRead(filePath);
        return Convert.ToHexString(sha.ComputeHash(stream));
    }

    [Fact]
    public async Task InspectAndSearch_ReturnsPageCountAndMatchingPages()
    {
        string pdf = CreateSamplePdf("inspect.pdf",
            "Executive Summary for Road Alignment Project",
            "Budget breakdown and milestone schedule",
            "Road Alignment final sign-off checklist");

        var tab = await _engine.InspectDocumentAsync(pdf);
        Assert.Equal(3, tab.PageCount);
        Assert.Equal("inspect.pdf", tab.FileName);
        Assert.False(tab.IsEncrypted);
        Assert.True(tab.FileSizeBytes > 0);

        var matches = await _engine.SearchTextPagesAsync(pdf, "Road Alignment");
        Assert.Equal(new[] { 1, 3 }, matches);

        string p2 = await _engine.ExtractPageTextAsync(pdf, 2);
        Assert.Contains("Budget breakdown", p2, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public async Task MergeAndSplit_PreserveOriginalsAndProduceValidOutputs()
    {
        string pdfA = CreateSamplePdf("a.pdf", "Alpha Page 1", "Alpha Page 2");
        string pdfB = CreateSamplePdf("b.pdf", "Beta Page 1");
        string hashA = Sha256Hex(pdfA);
        string hashB = Sha256Hex(pdfB);

        string merged = Path.Combine(_tempRoot, "merged.pdf");
        var mergeResult = await _engine.MergeAsync(new[] { pdfA, pdfB }, merged);
        Assert.True(mergeResult.Success, mergeResult.Message);
        Assert.True(mergeResult.Verified);
        Assert.Equal(3, (await _engine.InspectDocumentAsync(merged)).PageCount);

        // Original files must remain completely untouched
        Assert.Equal(hashA, Sha256Hex(pdfA));
        Assert.Equal(hashB, Sha256Hex(pdfB));

        string splitOut = Path.Combine(_tempRoot, "split_2_3.pdf");
        var splitResult = await _engine.SplitRangeAsync(merged, 2, 3, splitOut);
        Assert.True(splitResult.Success, splitResult.Message);
        Assert.Equal(2, (await _engine.InspectDocumentAsync(splitOut)).PageCount);
    }

    [Fact]
    public async Task EditAnnotateOrganizeRotateCompress_ProduceValidPdfs()
    {
        string source = CreateSamplePdf("edit_src.pdf", "Page One Content", "Page Two Content", "Page Three Content");
        string originalHash = Sha256Hex(source);

        string edited = Path.Combine(_tempRoot, "edited.pdf");
        var editRes = await _engine.AddTextOverlayAsync(source, 1, "CONFIDENTIAL REVIEWED", 72, 140, 14, edited);
        Assert.True(editRes.Success, editRes.Message);
        Assert.Contains("CONFIDENTIAL REVIEWED", await _engine.ExtractPageTextAsync(edited, 1), StringComparison.OrdinalIgnoreCase);

        string annotated = Path.Combine(_tempRoot, "annotated.pdf");
        var annRes = await _engine.AddAnnotationAsync(edited, 1, "StickyNote", "Check structural calculations", annotated);
        Assert.True(annRes.Success, annRes.Message);
        Assert.True(File.Exists(annotated));

        string organized = Path.Combine(_tempRoot, "organized.pdf");
        var orgRes = await _engine.OrganizePagesAsync(source, new[] { 3, 1 }, organized);
        Assert.True(orgRes.Success, orgRes.Message);
        Assert.Equal(2, (await _engine.InspectDocumentAsync(organized)).PageCount);
        Assert.Contains("Page Three", await _engine.ExtractPageTextAsync(organized, 1), StringComparison.OrdinalIgnoreCase);

        string rotated = Path.Combine(_tempRoot, "rotated.pdf");
        var rotRes = await _engine.RotatePageAsync(source, 0, 90, rotated);
        Assert.True(rotRes.Success, rotRes.Message);

        string compressed = Path.Combine(_tempRoot, "compressed.pdf");
        var compRes = await _engine.CompressAsync(source, compressed);
        Assert.True(compRes.Success, compRes.Message);
        Assert.True(compRes.OutputBytes > 0);

        Assert.Equal(originalHash, Sha256Hex(source));
    }

    [Fact]
    public async Task Conversions_DocxXlsxTxtHtmlAndDocxRoundTrip_WorkLocally()
    {
        string source = CreateSamplePdf("convert_src.pdf", "Quarterly Revenue Report 2026", "Total Units: 4200");

        string docx = Path.Combine(_tempRoot, "out.docx");
        var docxRes = await _engine.ConvertPdfToDocxAsync(source, docx);
        Assert.True(docxRes.Success, docxRes.Message);
        Assert.True(new FileInfo(docx).Length > 100);

        string roundTripPdf = Path.Combine(_tempRoot, "roundtrip.pdf");
        var backToPdf = await _engine.ConvertDocxToPdfAsync(docx, roundTripPdf);
        Assert.True(backToPdf.Success, backToPdf.Message);
        Assert.Contains("Quarterly Revenue Report", await _engine.ExtractPageTextAsync(roundTripPdf, 1), StringComparison.OrdinalIgnoreCase);

        string xlsx = Path.Combine(_tempRoot, "out.xlsx");
        var xlsxRes = await _engine.ConvertPdfToXlsxAsync(source, xlsx);
        Assert.True(xlsxRes.Success, xlsxRes.Message);
        Assert.True(new FileInfo(xlsx).Length > 100);

        string txt = Path.Combine(_tempRoot, "out.txt");
        var txtRes = await _engine.ConvertPdfToTextAsync(source, txt);
        Assert.True(txtRes.Success, txtRes.Message);
        Assert.Contains("Total Units: 4200", await File.ReadAllTextAsync(txt));

        string html = Path.Combine(_tempRoot, "out.html");
        var htmlRes = await _engine.ConvertPdfToHtmlAsync(source, html);
        Assert.True(htmlRes.Success, htmlRes.Message);
        Assert.Contains("<!DOCTYPE html>", await File.ReadAllTextAsync(html));
    }

    [Fact]
    public async Task SignBulkSignFormAndTemplates_SucceedAndValidate()
    {
        string doc1 = CreateSamplePdf("contract1.pdf", "Master Services Agreement Clause 1");
        string doc2 = CreateSamplePdf("contract2.pdf", "Master Services Agreement Clause 2");

        string signed = Path.Combine(_tempRoot, "signed.pdf");
        var signRes = await _engine.SignPdfAsync(doc1, 1, "Alex Morgan", null, signed);
        Assert.True(signRes.Success, signRes.Message);
        Assert.Contains("Alex Morgan", await _engine.ExtractPageTextAsync(signed, 1));

        string bulkDir = Path.Combine(_tempRoot, "bulk_signed");
        var bulkResults = await _engine.BulkSignPdfsAsync(new[] { doc1, doc2 }, "Alex Morgan", null, bulkDir);
        Assert.Equal(2, bulkResults.Count);
        Assert.All(bulkResults, r => Assert.True(r.Success, r.Message));

        string formOut = Path.Combine(_tempRoot, "fillable_form.pdf");
        var formRes = await _engine.CreateFillableFormPdfAsync(
            "Employee Onboarding",
            new[] { ("Full Name", "Text", "Jordan Lee"), ("Remote Approved", "Checkbox", "Yes") },
            formOut);
        Assert.True(formRes.Success, formRes.Message);
        Assert.Contains("Employee Onboarding", await _engine.ExtractPageTextAsync(formOut, 1));

        var template = new PdfTemplateDefinition(
            "invoice",
            "Business Invoice",
            "Business",
            "Invoice template",
            "INVOICE #1001",
            new[] { "Bill To", "Line Items", "Total Due" });
        string tplOut = Path.Combine(_tempRoot, "template_invoice.pdf");
        var tplRes = await _engine.CreateFromTemplateAsync(template, "INVOICE #2026", "Net 30 terms.", tplOut);
        Assert.True(tplRes.Success, tplRes.Message);
        Assert.Contains("INVOICE #2026", await _engine.ExtractPageTextAsync(tplOut, 1));
    }

    [Fact]
    public async Task ProtectScrubRedactWatermarkCompareAndOfflineAnalysis_WorkCorrectly()
    {
        string left = CreateSamplePdf("left.pdf", "Client SSN: 123-45-6789 approved for account Alpha.");
        string right = CreateSamplePdf("right.pdf", "Client SSN: 123-45-6789 approved for account Beta.");

        // Protect with password
        string protectedPdf = Path.Combine(_tempRoot, "protected.pdf");
        var protectRes = await _engine.ProtectPdfAsync(left, "SecretPass123", "OwnerPass456", true, false, false, protectedPdf);
        Assert.True(protectRes.Success, protectRes.Message);
        var protectedInspect = await _engine.InspectDocumentAsync(protectedPdf);
        Assert.True(protectedInspect.IsEncrypted);

        // Metadata scrub
        string scrubbed = Path.Combine(_tempRoot, "scrubbed.pdf");
        var scrubRes = await _engine.ScrubMetadataAsync(left, scrubbed);
        Assert.True(scrubRes.Success, scrubRes.Message);

        // Permanent redaction + zero-match verification
        string redacted = Path.Combine(_tempRoot, "redacted.pdf");
        var redactRes = await _engine.RedactTermsPermanentlyAsync(left, new[] { "123-45-6789" }, redacted);
        Assert.True(redactRes.Success, redactRes.Message);
        Assert.True(redactRes.Verified);
        Assert.Empty(await _engine.SearchTextPagesAsync(redacted, "123-45-6789"));

        // Watermark & page numbers
        string watermarked = Path.Combine(_tempRoot, "watermarked.pdf");
        var wmRes = await _engine.AddWatermarkAndPageNumbersAsync(left, "INTERNAL DRAFT", true, watermarked);
        Assert.True(wmRes.Success, wmRes.Message);

        // Compare + report PDF
        string compareReport = Path.Combine(_tempRoot, "compare_report.pdf");
        var cmp = await _engine.ComparePdfsAsync(left, right, compareReport);
        Assert.True(cmp.Success);
        Assert.Equal(1, cmp.DifferingPages);
        Assert.True(File.Exists(compareReport));

        // Offline local analyzer
        string analysis = await _engine.RunLocalDocumentAnalysisAsync(left, "Summarize key terms");
        Assert.Contains("100% Offline", analysis);
        Assert.Contains("Total Pages:", analysis);
    }

    [Fact]
    public async Task BatchOperationAndErrorHandling_ValidateInputsSafely()
    {
        string validPdf = CreateSamplePdf("batch1.pdf", "Batch Document One");
        string batchOutDir = Path.Combine(_tempRoot, "batch_out");

        var batchResults = await _engine.RunBatchOperationAsync(new[] { validPdf }, "watermark", batchOutDir, "CONFIDENTIAL");
        Assert.Single(batchResults);
        Assert.True(batchResults[0].Success, batchResults[0].Message);

        // Reject missing file cleanly
        await Assert.ThrowsAsync<FileNotFoundException>(() =>
            _engine.InspectDocumentAsync(Path.Combine(_tempRoot, "does_not_exist.pdf")));

        // Reject overwriting original path in-place
        var samePathResult = await _engine.CompressAsync(validPdf, validPdf);
        Assert.False(samePathResult.Success);
        Assert.Contains("original", samePathResult.Message, StringComparison.OrdinalIgnoreCase);

        // Reject empty password on Protect
        var emptyPwd = await _engine.ProtectPdfAsync(validPdf, "", "", true, true, true, Path.Combine(_tempRoot, "nopwd.pdf"));
        Assert.False(emptyPwd.Success);
    }

    [Fact]
    public void SqlitePersistence_TracksRecentsFavoritesActivitiesSettingsAndStorageUsage()
    {
        string dataRoot = Path.Combine(_tempRoot, "AppData");
        var persistence = new WorkspacePersistenceService(dataRoot);

        string samplePdf = CreateSamplePdf("Project_Report.pdf", "Sample report body");
        persistence.RecordOpenedDocument(samplePdf);

        var recents = persistence.GetRecentDocuments();
        Assert.Single(recents);
        Assert.Equal("Project_Report.pdf", recents[0].FileName);
        Assert.False(recents[0].IsFavorite);

        bool nowFav = persistence.ToggleFavorite(samplePdf);
        Assert.True(nowFav);
        Assert.True(persistence.GetRecentDocuments()[0].IsFavorite);

        persistence.RecordActivity("Opened", "Opened", "Project_Report.pdf", "Opened in workspace", "\uEA90", "Red");
        var activities = persistence.GetRecentActivity();
        Assert.Single(activities);
        Assert.Equal("Project_Report.pdf", activities[0].FileName);

        // Persist Dark theme and custom save directory
        var customSaveDir = Path.Combine(_tempRoot, "SavedOutputs");
        Directory.CreateDirectory(customSaveDir);
        var savedFile = Path.Combine(customSaveDir, "output_test.pdf");
        File.Copy(samplePdf, savedFile);

        var updatedSettings = persistence.LoadSettings() with
        {
            Theme = AppThemePreference.Dark,
            DefaultSaveDirectory = customSaveDir,
            StorageQuotaBytes = 1024L * 1024L * 100L // 100 MB
        };
        persistence.SaveSettings(updatedSettings);

        var reloaded = persistence.LoadSettings();
        Assert.Equal(AppThemePreference.Dark, reloaded.Theme);
        Assert.Equal(customSaveDir, reloaded.DefaultSaveDirectory);

        // Dynamic storage calculation must reflect real bytes on disk
        var storage = persistence.CalculateStorageUsage();
        Assert.True(storage.UsedBytes >= new FileInfo(samplePdf).Length + new FileInfo(savedFile).Length);
        Assert.Equal(1, storage.TrackedDocumentCount);
        Assert.Equal(1024L * 1024L * 100L, storage.QuotaBytes);

        // Cache cleanup frees bytes in CacheDirectory without touching user PDFs
        string cacheFile = Path.Combine(persistence.CacheDirectory, "preview.tmp");
        File.WriteAllBytes(cacheFile, new byte[4096]);
        long freed = persistence.ClearCache();
        Assert.Equal(4096, freed);
        Assert.True(File.Exists(samplePdf));
    }
}
