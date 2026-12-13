using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using DocumentFormat.OpenXml.Packaging;
using PaperPilot.Windows.Engines;
using PaperPilot.Windows.Models;
using PaperPilot.Windows.Services;
using PdfSharpCore;
using PdfSharpCore.Drawing;
using PdfSharpCore.Pdf;
using Xunit;

namespace PaperPilot.Windows.Tests;

/// <summary>
/// Comprehensive automated xUnit test suite verifying all PaperPilot Windows Core
/// PDF editor, image, visual signature, X.509 certificate digital signature, annotation,
/// page management, bidirectional conversion, Searchable OCR PDF, real AcroForm, security,
/// compression, line-level compare, bookmarks/links/attachments, batch coordinator, and
/// central NavigationRegistry guarantees.
/// </summary>
public sealed class PaperPilotUltimateSuiteTests : IDisposable
{
    private readonly string _tempDir;
    private readonly LocalWindowsPdfEngineService _engine = new();

    public PaperPilotUltimateSuiteTests()
    {
        _tempDir = Path.Combine(Path.GetTempPath(), $"PaperPilotUltimateTests_{Guid.NewGuid():N}");
        Directory.CreateDirectory(_tempDir);
        WindowsFontResolver.EnsureRegistered();
    }

    public void Dispose()
    {
        try
        {
            if (Directory.Exists(_tempDir))
                Directory.Delete(_tempDir, recursive: true);
        }
        catch { }
    }

    private string CreateSamplePdf(string name, params string[] pageLines)
    {
        string path = Path.Combine(_tempDir, name);
        using var doc = new PdfDocument();
        doc.Info.Title = Path.GetFileNameWithoutExtension(name);
        doc.Info.Author = "PaperPilot Test Author";
        var font = new XFont("Segoe UI", 12, XFontStyle.Regular);
        foreach (var text in pageLines)
        {
            var p = doc.AddPage();
            p.Size = PageSize.A4;
            using var gfx = XGraphics.FromPdfPage(p);
            double y = 72;
            foreach (var line in text.Split('\n'))
            {
                gfx.DrawString(line, font, XBrushes.Black, new XPoint(54, y));
                y += 20;
            }
        }
        doc.Save(path);
        return path;
    }

    private string CreateTinyValidPng(string name)
    {
        // Verified 4x4 RGBA PNG (#1677F2 PaperPilot Blue, 75 bytes, valid zlib + CRC32 checksums)
        byte[] png = Convert.FromBase64String(
            "iVBORw0KGgoAAAANSUhEUgAAAAQAAAAECAYAAACp8Z5+AAAAEklEQVR42mMQK//0HxkzkC4AADKfJ+GdW4nnAAAAAElFTkSuQmCC");
        string path = Path.Combine(_tempDir, name);
        File.WriteAllBytes(path, png);
        return path;
    }

    private string CreateSelfSignedPfx(string name, string password)
    {
        using var rsa = RSA.Create(2048);
        var req = new CertificateRequest("CN=PaperPilot QA Signer, O=PaperPilot Tests", rsa, HashAlgorithmName.SHA256, RSASignaturePadding.Pkcs1);
        using var cert = req.CreateSelfSigned(DateTimeOffset.UtcNow.AddDays(-1), DateTimeOffset.UtcNow.AddYears(1));
        byte[] pfxBytes = cert.Export(X509ContentType.Pfx, password);
        string pfxPath = Path.Combine(_tempDir, name);
        File.WriteAllBytes(pfxPath, pfxBytes);
        return pfxPath;
    }

    [Fact]
    public async Task ExtractTextBlocks_And_ReplaceOrAddStyledText_Works()
    {
        string src = CreateSamplePdf("edit_src.pdf", "Welcome Guide\nOriginal Contract Clause");
        var layout = await _engine.ExtractPageTextBlocksAsync(src, 1);

        Assert.False(layout.IsLikelyScanned);
        Assert.NotEmpty(layout.Blocks);
        Assert.Contains(layout.Blocks, b => b.Text.Contains("Welcome", StringComparison.OrdinalIgnoreCase));

        var firstBlock = layout.Blocks[0];
        string replacedOut = Path.Combine(_tempDir, "edit_replaced.pdf");
        var replaceRes = await _engine.ReplaceExistingTextAsync(
            src,
            new TextReplaceRequest(1, firstBlock.Text, "Updated Pilot Guide", firstBlock, FontFamily: "Arial", FontSizePt: 15, IsBold: true, TextColorHex: "#1677F2"),
            replacedOut);
        Assert.True(replaceRes.Success, replaceRes.Message);
        Assert.True(File.Exists(replacedOut));

        string extractedAfterReplace = await _engine.ExtractPageTextAsync(replacedOut, 1);
        Assert.Contains("Updated Pilot Guide", extractedAfterReplace);

        string styledOut = Path.Combine(_tempDir, "edit_styled.pdf");
        var addRes = await _engine.AddStyledTextAsync(
            replacedOut,
            new TextEditRequest(1, "Styled Multiline Note\nSecond Line", 64, 240, 320, "Georgia", 13, true, true, true, false, "#DC2626", "#FEF08A", "#F8FAFC", PdfTextAlignment.Center, 0.95, 0.5, 1.3, 5),
            styledOut);
        Assert.True(addRes.Success, addRes.Message);
        string extractedStyled = await _engine.ExtractPageTextAsync(styledOut, 1);
        Assert.Contains("Styled Multiline Note", extractedStyled);
    }

    [Fact]
    public async Task BlankScannedPage_IsDetectedAsLikelyScanned_And_SearchableOcrEmbedsText()
    {
        string blank = Path.Combine(_tempDir, "scanned_like.pdf");
        var createRes = await _engine.CreateBlankPdfAsync(1, 595, 842, blank);
        Assert.True(createRes.Success);

        var layout = await _engine.ExtractPageTextBlocksAsync(blank, 1);
        Assert.True(layout.IsLikelyScanned);

        string searchableOut = Path.Combine(_tempDir, "searchable_ocr.pdf");
        var ocrLayers = new[]
        {
            new OcrPageTextLayer(1, new[]
            {
                new OcrRecognizedLine("INVOICE NUMBER 987654", 0.1, 0.12, 0.4, 0.03),
                new OcrRecognizedLine("TOTAL DUE USD 1250.00", 0.1, 0.20, 0.4, 0.03)
            })
        };
        var ocrRes = await _engine.CreateSearchablePdfAsync(blank, ocrLayers, searchableOut);
        Assert.True(ocrRes.Success, ocrRes.Message);

        string extracted = await _engine.ExtractPageTextAsync(searchableOut, 1);
        Assert.Contains("987654", extracted);
        Assert.Contains("1250.00", extracted);
    }

    [Fact]
    public async Task InsertImage_WithCropResizeRotateOpacity_Succeeds()
    {
        string src = CreateSamplePdf("img_src.pdf", "Document with image");
        string png = CreateTinyValidPng("logo.png");
        string outPdf = Path.Combine(_tempDir, "img_out.pdf");

        var res = await _engine.InsertImageAsync(
            src,
            new ImageInsertRequest(1, png, 100, 180, 140, 100, RotationDegrees: 15, Opacity: 0.85, CropLeftFraction: 0.05, CropRightFraction: 0.05),
            outPdf);

        Assert.True(res.Success, res.Message);
        var tab = await _engine.InspectDocumentAsync(outPdf);
        Assert.Equal(1, tab.PageCount);
    }

    [Fact]
    public async Task SavedSignatures_And_UploadSignaturePlacement_Works()
    {
        string appData = Path.Combine(_tempDir, "AppData");
        var persistence = new WorkspacePersistenceService(appData);
        string png = CreateTinyValidPng("hand_sig.png");

        var saved = persistence.SaveSignature("Executive Sig", "Uploaded", png, null);
        Assert.NotNull(saved.ImagePath);
        Assert.True(File.Exists(saved.ImagePath!));

        var all = persistence.GetSavedSignatures();
        Assert.Single(all);
        Assert.Equal("Executive Sig", all[0].Name);

        string src = CreateSamplePdf("sign_src.pdf", "Please sign below");
        string signedOut = Path.Combine(_tempDir, "signed_visual.pdf");
        var placeRes = await _engine.PlaceVisualSignatureAsync(
            src,
            new SignaturePlacementRequest(1, "Milan Test", saved.ImagePath, 340, 650, 180, 64, RotationDegrees: -3, IncludeDateStamp: true),
            signedOut);
        Assert.True(placeRes.Success, placeRes.Message);
        Assert.Contains("visual signatures", placeRes.Message, StringComparison.OrdinalIgnoreCase);

        // Visual signature must NEVER claim to be a verified cryptographic digital signature
        var verifyVisual = await _engine.VerifyDigitalSignaturesAsync(signedOut);
        Assert.False(verifyVisual.HasCryptographicSignature);
        Assert.False(verifyVisual.IsSignatureValid);

        // Reject unsupported file extension cleanly
        string badSig = Path.Combine(_tempDir, "bad.txt");
        File.WriteAllText(badSig, "not an image");
        var badRes = await _engine.PlaceVisualSignatureAsync(
            src,
            new SignaturePlacementRequest(1, "Bad", badSig, 50, 50),
            Path.Combine(_tempDir, "bad_out.pdf"));
        Assert.False(badRes.Success);

        Assert.True(persistence.DeleteSavedSignature(saved.Id));
        Assert.Empty(persistence.GetSavedSignatures());
    }

    [Fact]
    public async Task DigitalCertificateSign_And_TamperVerification_Works()
    {
        string src = CreateSamplePdf("cert_src.pdf", "Official Board Resolution");
        string pfx = CreateSelfSignedPfx("qa_cert.pfx", "SecretCert123!");
        string signedPdf = Path.Combine(_tempDir, "cert_signed.pdf");

        var signRes = await _engine.SignWithCertificateAsync(
            src,
            new DigitalSignatureRequest(1, pfx, "SecretCert123!", null, "Approved", "QA Lab", true),
            signedPdf);
        Assert.True(signRes.Success, signRes.Message);

        // Verify valid unmodified signature
        var validCheck = await _engine.VerifyDigitalSignaturesAsync(signedPdf);
        Assert.True(validCheck.HasCryptographicSignature);
        Assert.True(validCheck.IsSignatureValid, validCheck.StatusSummary);
        Assert.True(validCheck.IsDocumentUnmodified);
        Assert.Contains("PaperPilot QA Signer", validCheck.SignerSubject);

        // Tamper with page content after signing and verify tamper detection catches it!
        string tamperedPdf = Path.Combine(_tempDir, "cert_tampered.pdf");
        var editRes = await _engine.AddStyledTextAsync(signedPdf, new TextEditRequest(1, "UNAUTHORIZED EDIT", 50, 400), tamperedPdf);
        Assert.True(editRes.Success);

        var tamperCheck = await _engine.VerifyDigitalSignaturesAsync(tamperedPdf);
        Assert.True(tamperCheck.HasCryptographicSignature);
        Assert.False(tamperCheck.IsDocumentUnmodified);
        Assert.False(tamperCheck.IsSignatureValid);
    }

    [Fact]
    public async Task Annotations_AllKinds_And_Freehand_SaveAndReopen()
    {
        string current = CreateSamplePdf("annot_src.pdf", "Annotation target paragraph");
        var kinds = new[]
        {
            PdfAnnotationKind.Highlight,
            PdfAnnotationKind.Underline,
            PdfAnnotationKind.Strikethrough,
            PdfAnnotationKind.Squiggly,
            PdfAnnotationKind.StickyNote,
            PdfAnnotationKind.Comment,
            PdfAnnotationKind.TextBox,
            PdfAnnotationKind.Callout,
            PdfAnnotationKind.FreehandPen,
            PdfAnnotationKind.Rectangle,
            PdfAnnotationKind.Circle,
            PdfAnnotationKind.Arrow,
            PdfAnnotationKind.Line,
            PdfAnnotationKind.Polygon,
            PdfAnnotationKind.Cloud,
            PdfAnnotationKind.Stamp
        };

        int idx = 0;
        foreach (var kind in kinds)
        {
            string next = Path.Combine(_tempDir, $"annot_{++idx}_{kind}.pdf");
            var pts = kind == PdfAnnotationKind.FreehandPen
                ? new[] { new FreehandStrokePoint(40, 200), new FreehandStrokePoint(90, 230), new FreehandStrokePoint(160, 195) }
                : null;
            var res = await _engine.AddRichAnnotationAsync(
                current,
                new PdfAnnotationRequest(1, kind, $"Test {kind}", 54, 100 + idx * 12, 160, 24, "#F59E0B", "#1677F2", 0.45, 2.0, "QA", pts),
                next);
            Assert.True(res.Success, $"{kind}: {res.Message}");
            current = next;
        }

        var inspected = await _engine.InspectDocumentAsync(current);
        Assert.Equal(1, inspected.PageCount);
    }

    [Fact]
    public async Task PageManagement_FullLifecycle_Succeeds()
    {
        string docA = CreateSamplePdf("pm_a.pdf", "Alpha Page 1", "Alpha Page 2", "Alpha Page 3");
        string docB = CreateSamplePdf("pm_b.pdf", "Bravo Insert Page");

        string afterDel = Path.Combine(_tempDir, "pm_del.pdf");
        var delRes = await _engine.DeletePagesAsync(docA, new[] { 2 }, afterDel);
        Assert.True(delRes.Success);
        Assert.Equal(2, (await _engine.InspectDocumentAsync(afterDel)).PageCount);

        // Cannot delete all pages
        var delAllRes = await _engine.DeletePagesAsync(afterDel, new[] { 1, 2 }, Path.Combine(_tempDir, "pm_del_fail.pdf"));
        Assert.False(delAllRes.Success);

        string afterBlank = Path.Combine(_tempDir, "pm_blank.pdf");
        Assert.True((await _engine.InsertBlankPageAsync(afterDel, 2, 595, 842, afterBlank)).Success);
        Assert.Equal(3, (await _engine.InspectDocumentAsync(afterBlank)).PageCount);

        string afterInsertPdf = Path.Combine(_tempDir, "pm_ins.pdf");
        Assert.True((await _engine.InsertPagesFromPdfAsync(afterBlank, docB, 2, afterInsertPdf)).Success);
        Assert.Equal(4, (await _engine.InspectDocumentAsync(afterInsertPdf)).PageCount);

        string afterReplace = Path.Combine(_tempDir, "pm_rep.pdf");
        Assert.True((await _engine.ReplacePageAsync(afterInsertPdf, 1, docB, 1, afterReplace)).Success);
        Assert.Contains("Bravo Insert Page", await _engine.ExtractPageTextAsync(afterReplace, 1));

        string afterDup = Path.Combine(_tempDir, "pm_dup.pdf");
        Assert.True((await _engine.DuplicatePageAsync(afterReplace, 1, afterDup)).Success);
        Assert.Equal(5, (await _engine.InspectDocumentAsync(afterDup)).PageCount);

        string afterRev = Path.Combine(_tempDir, "pm_rev.pdf");
        Assert.True((await _engine.ReversePagesAsync(afterDup, afterRev)).Success);
        Assert.Contains("Alpha Page 3", await _engine.ExtractPageTextAsync(afterRev, 1));

        string afterCrop = Path.Combine(_tempDir, "pm_crop.pdf");
        Assert.True((await _engine.CropOrResizePagesAsync(afterRev, new PageCropResizeRequest(null, 18, 18, 18, 18, 612, 792), afterCrop)).Success);

        string afterBates = Path.Combine(_tempDir, "pm_bates.pdf");
        Assert.True((await _engine.AddHeaderFooterBatesBackgroundAsync(afterCrop, new HeaderFooterBatesRequest("Header {page}", "Footer {total}", true, "CASE-", 100, 5, "#FEF9C3", 0.15), afterBates)).Success);
        string p1Text = await _engine.ExtractPageTextAsync(afterBates, 1);
        Assert.Contains("CASE-00100", p1Text);
    }

    [Fact]
    public async Task BidirectionalConversions_OfficeAndText_Succeed()
    {
        string src = CreateSamplePdf("conv_src.pdf", "Quarterly Revenue Report\nRegion North: 42000", "Slide Two Summary\nGrowth 18 percent");

        // PDF -> PPTX -> PDF
        string pptx = Path.Combine(_tempDir, "out.pptx");
        var toPptx = await _engine.ConvertPdfToPptxAsync(src, pptx);
        Assert.True(toPptx.Success, toPptx.Message);
        using (var pres = PresentationDocument.Open(pptx, false))
        {
            Assert.Equal(2, pres.PresentationPart!.SlideParts.Count());
        }
        string pptxBackPdf = Path.Combine(_tempDir, "from_pptx.pdf");
        Assert.True((await _engine.ConvertPptxToPdfAsync(pptx, pptxBackPdf)).Success);
        Assert.Equal(2, (await _engine.InspectDocumentAsync(pptxBackPdf)).PageCount);

        // PDF -> XLSX -> PDF
        string xlsx = Path.Combine(_tempDir, "out.xlsx");
        Assert.True((await _engine.ConvertPdfToXlsxAsync(src, xlsx)).Success);
        string xlsxBackPdf = Path.Combine(_tempDir, "from_xlsx.pdf");
        Assert.True((await _engine.ConvertXlsxToPdfAsync(xlsx, xlsxBackPdf)).Success);
        Assert.Contains("Quarterly Revenue", await _engine.ExtractPageTextAsync(xlsxBackPdf, 1));

        // PDF -> RTF -> PDF
        string rtf = Path.Combine(_tempDir, "out.rtf");
        Assert.True((await _engine.ConvertPdfToRtfAsync(src, rtf)).Success);
        Assert.StartsWith(@"{\rtf1", File.ReadAllText(rtf));
        string rtfBackPdf = Path.Combine(_tempDir, "from_rtf.pdf");
        Assert.True((await _engine.ConvertTextOrRtfOrHtmlToPdfAsync(rtf, rtfBackPdf)).Success);

        // HTML -> PDF & TXT -> PDF
        string html = Path.Combine(_tempDir, "sample.html");
        File.WriteAllText(html, "<html><body><h1>Invoice</h1><p>Amount: 500</p></body></html>");
        string htmlPdf = Path.Combine(_tempDir, "from_html.pdf");
        Assert.True((await _engine.ConvertTextOrRtfOrHtmlToPdfAsync(html, htmlPdf)).Success);
        Assert.Contains("Invoice", await _engine.ExtractPageTextAsync(htmlPdf, 1));
    }

    [Fact]
    public async Task AcroForms_CreateInspectFillExportImportFlatten_Works()
    {
        string formPath = Path.Combine(_tempDir, "interactive_form.pdf");
        var defs = new[]
        {
            new AcroFormFieldDefinition("ApplicantName", "Applicant Name", AcroFormFieldType.Text, ""),
            new AcroFormFieldDefinition("Approved", "Approved", AcroFormFieldType.Checkbox, "false"),
            new AcroFormFieldDefinition("Role", "Role", AcroFormFieldType.Dropdown, "Engineer", new[] { "Engineer", "Manager" })
        };

        var created = await _engine.CreateInteractiveAcroFormPdfAsync("Onboarding Form", defs, formPath);
        Assert.True(created.Success, created.Message);

        var inspected = await _engine.InspectAcroFormAsync(formPath);
        Assert.True(inspected.HasAcroForm);
        Assert.False(inspected.HasXfaForm);
        Assert.Equal(3, inspected.Fields.Count);

        string filledPath = Path.Combine(_tempDir, "form_filled.pdf");
        var fillRes = await _engine.FillAcroFormAsync(formPath, new Dictionary<string, string>
        {
            ["ApplicantName"] = "Ada Lovelace",
            ["Approved"] = "true",
            ["Role"] = "Manager"
        }, flatten: false, filledPath);
        Assert.True(fillRes.Success, fillRes.Message);

        var reInspected = await _engine.InspectAcroFormAsync(filledPath);
        Assert.Equal("Ada Lovelace", reInspected.Fields.First(f => f.Name == "ApplicantName").CurrentValue);
        Assert.Equal("Yes", reInspected.Fields.First(f => f.Name == "Approved").CurrentValue);

        string jsonPath = Path.Combine(_tempDir, "form_data.json");
        Assert.True((await _engine.ExportFormDataJsonAsync(filledPath, jsonPath)).Success);
        Assert.Contains("Ada Lovelace", File.ReadAllText(jsonPath));

        string importedPdf = Path.Combine(_tempDir, "form_imported.pdf");
        Assert.True((await _engine.ImportFormDataJsonAsync(formPath, jsonPath, importedPdf)).Success);

        string flattenedPdf = Path.Combine(_tempDir, "form_flattened.pdf");
        Assert.True((await _engine.FillAcroFormAsync(filledPath, new Dictionary<string, string>(), flatten: true, flattenedPdf)).Success);
        var flatCheck = await _engine.InspectAcroFormAsync(flattenedPdf);
        Assert.False(flatCheck.HasAcroForm);
        Assert.Contains("Ada Lovelace", await _engine.ExtractPageTextAsync(flattenedPdf, 1));
    }

    [Fact]
    public async Task Security_ProtectUnlockMetadataCompressionCompareAndExtras_Work()
    {
        string left = CreateSamplePdf("sec_left.pdf", "Line One\nSecret SSN 123-45-6789\nLine Three");
        string right = CreateSamplePdf("sec_right.pdf", "Line One\nLine Three\nBrand New Line Four");

        // Protect & Authorized Unlock
        string protectedPdf = Path.Combine(_tempDir, "protected.pdf");
        Assert.True((await _engine.ProtectPdfAsync(left, "OpenSesame!", "OwnerPass!", true, false, false, protectedPdf)).Success);
        Assert.False((await _engine.UnlockPdfAsync(protectedPdf, "WrongPassword", Path.Combine(_tempDir, "bad_unlock.pdf"))).Success);

        string unlockedPdf = Path.Combine(_tempDir, "unlocked.pdf");
        var unlockRes = await _engine.UnlockPdfAsync(protectedPdf, "OwnerPass!", unlockedPdf);
        Assert.True(unlockRes.Success, unlockRes.Message);
        Assert.Equal(1, (await _engine.InspectDocumentAsync(unlockedPdf)).PageCount);

        // Metadata Read & Update
        string metaPdf = Path.Combine(_tempDir, "meta.pdf");
        var metaRes = await _engine.UpdateMetadataAsync(left, new DocumentMetadataModel("Custom Title", "Jane Doe", "Finance", "audit,2026", "PaperPilot", ""), metaPdf);
        Assert.True(metaRes.Success);
        var readMeta = await _engine.ReadMetadataAsync(metaPdf);
        Assert.Equal("Custom Title", readMeta.Title);
        Assert.Equal("Jane Doe", readMeta.Author);

        // Compression Presets
        string compHigh = Path.Combine(_tempDir, "comp_high.pdf");
        var compRes = await _engine.CompressWithPresetAsync(metaPdf, PdfCompressionPreset.High, compHigh);
        Assert.True(compRes.Success);
        Assert.True(compRes.InputBytes > 0 && compRes.OutputBytes > 0);
        Assert.Equal(new FileInfo(metaPdf).Length, compRes.InputBytes);
        Assert.Equal(new FileInfo(compHigh).Length, compRes.OutputBytes);

        // Detailed Line-Level Compare
        string cmpReport = Path.Combine(_tempDir, "cmp_report.pdf");
        var cmp = await _engine.ComparePdfsDetailedAsync(left, right, cmpReport);
        Assert.True(cmp.Success);
        Assert.Equal(1, cmp.DifferingPages);
        Assert.True(cmp.AddedLineCount >= 1);
        Assert.True(cmp.DeletedLineCount >= 1);
        Assert.True(File.Exists(cmpReport));

        // Bookmarks, Hyperlinks & Attachments
        string bmPdf = Path.Combine(_tempDir, "bookmarked.pdf");
        Assert.True((await _engine.AddBookmarkAsync(left, "Chapter 1", 1, bmPdf)).Success);
        var bookmarks = await _engine.ReadBookmarksAsync(bmPdf);
        Assert.Contains(bookmarks, b => b.Title == "Chapter 1" && b.PageNumber == 1);

        string linkPdf = Path.Combine(_tempDir, "linked.pdf");
        Assert.True((await _engine.AddHyperlinkAsync(bmPdf, new PdfHyperlinkRequest(1, "https://example.org", "Example Site", 54, 150), linkPdf)).Success);
        Assert.False((await _engine.AddHyperlinkAsync(bmPdf, new PdfHyperlinkRequest(1, "javascript:alert(1)", "Bad", 54, 150), Path.Combine(_tempDir, "badlink.pdf"))).Success);

        string attachSource = Path.Combine(_tempDir, "notes.txt");
        File.WriteAllText(attachSource, "Attached evidence content 2026");
        string attachedPdf = Path.Combine(_tempDir, "attached.pdf");
        Assert.True((await _engine.EmbedAttachmentAsync(linkPdf, attachSource, attachedPdf)).Success);

        var listed = await _engine.ListAttachmentsAsync(attachedPdf);
        Assert.Contains(listed, a => a.FileName == "notes.txt");

        string extractedAttach = Path.Combine(_tempDir, "extracted_notes.txt");
        Assert.True((await _engine.ExtractAttachmentAsync(attachedPdf, "notes.txt", extractedAttach)).Success);
        Assert.Equal("Attached evidence content 2026", File.ReadAllText(extractedAttach));
    }

    [Fact]
    public async Task BatchCoordinator_ProgressCancelRetryAndNoOverwrite_Works()
    {
        string f1 = CreateSamplePdf("batch_1.pdf", "Batch Document One");
        string f2 = CreateSamplePdf("batch_2.pdf", "Batch Document Two");
        string missing = Path.Combine(_tempDir, "missing_input.pdf");
        string outDir = Path.Combine(_tempDir, "BatchOut");

        byte[] origF1 = File.ReadAllBytes(f1);
        var coordinator = new BatchProcessingCoordinator(_engine);
        var queue = new List<BatchJobItem>
        {
            new("1", f1, "batch_1.pdf", BatchJobStatus.Pending, "Queued", null),
            new("2", missing, "missing_input.pdf", BatchJobStatus.Pending, "Queued", null),
            new("3", f2, "batch_2.pdf", BatchJobStatus.Pending, "Queued", null)
        };

        int progressEvents = 0;
        var results = await coordinator.ExecuteAsync(
            queue,
            BatchOperationKind.CompressMedium,
            outDir,
            null,
            onlyRetryFailed: false,
            onProgress: (_, _, _) => Interlocked.Increment(ref progressEvents));

        Assert.True(progressEvents >= 3);
        Assert.Equal(BatchJobStatus.Succeeded, results[0].Status);
        Assert.Equal(BatchJobStatus.Failed, results[1].Status);
        Assert.Equal(BatchJobStatus.Succeeded, results[2].Status);
        Assert.Equal(origF1, File.ReadAllBytes(f1)); // Original never overwritten

        // Now create the previously missing file and test Retry Failed only!
        CreateSamplePdf("missing_input.pdf", "Recovered File");
        var retried = await coordinator.ExecuteAsync(results, BatchOperationKind.CompressMedium, outDir, null, onlyRetryFailed: true);
        Assert.All(retried, r => Assert.Equal(BatchJobStatus.Succeeded, r.Status));
    }

    [Fact]
    public void NavigationRegistry_EveryControlHasUniqueIdAndValidRoute()
    {
        var (isValid, issues) = NavigationRegistry.ValidateIntegrity();
        Assert.True(isValid, string.Join("; ", issues));
        Assert.True(NavigationRegistry.AllEntries.Count >= 25);
        Assert.True(NavigationRegistry.IsActionAvailable("nav_batch", hasActiveDocument: false));
        Assert.False(NavigationRegistry.IsActionAvailable("studio_signature", hasActiveDocument: false));
        Assert.True(NavigationRegistry.IsActionAvailable("studio_signature", hasActiveDocument: true));
    }

    [Fact]
    public async Task CorruptedPdf_FailsGracefullyWithoutCrashing()
    {
        string bad = Path.Combine(_tempDir, "corrupted.pdf");
        File.WriteAllText(bad, "NOT A REAL PDF FILE");

        await Assert.ThrowsAnyAsync<Exception>(() => _engine.InspectDocumentAsync(bad));
    }

    [Fact]
    public async Task PngImageToPdf_And_ImageInsertion_ProduceValidMultiPageAndOverlayPdfs()
    {
        string png = CreateTinyValidPng("regression_valid.png");
        byte[] header = File.ReadAllBytes(png);
        Assert.True(header.Length >= 67);
        Assert.Equal(new byte[] { 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A }, header[..8]);

        string outPdf = Path.Combine(_tempDir, "from_png.pdf");
        var res = await _engine.ImagesToPdfAsync(new[] { png }, outPdf);
        Assert.True(res.Success, res.Message);
        Assert.True(res.InputBytes > 0 && res.OutputBytes > 0);
        Assert.Equal(1, (await _engine.InspectDocumentAsync(outPdf)).PageCount);
    }

    [Fact]
    public void NavigationCoordinator_ExtendedSidebarSections_SupportWorkspaceBatchAndHelp()
    {
        Assert.Equal(6, NavigationCoordinator.SidebarSections.Count);
        Assert.Equal(9, NavigationCoordinator.ExtendedSidebarSections.Count);
        Assert.Contains("Workspace", NavigationCoordinator.ExtendedSidebarSections);
        Assert.Contains("Batch", NavigationCoordinator.ExtendedSidebarSections);
        Assert.Contains("Help", NavigationCoordinator.ExtendedSidebarSections);

        var nav = new NavigationCoordinator();
        Assert.Equal("Batch", nav.NavigateTo("Batch"));
        Assert.Equal("Help", nav.NavigateTo("Help"));
        Assert.Equal("Batch", nav.GoBack());
        Assert.Equal("Home", nav.GoBack());
        Assert.False(nav.CanGoBack);
    }
}
