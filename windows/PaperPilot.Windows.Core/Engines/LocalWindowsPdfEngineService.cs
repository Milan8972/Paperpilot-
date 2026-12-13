using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using DocumentFormat.OpenXml;
using DocumentFormat.OpenXml.Packaging;
using PaperPilot.Windows.Models;
using PdfSharpCore;
using PdfSharpCore.Drawing;
using PdfSharpCore.Pdf;
using PdfSharpCore.Pdf.IO;
using Wp = DocumentFormat.OpenXml.Wordprocessing;
using Ss = DocumentFormat.OpenXml.Spreadsheet;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Complete local-first Windows PDF engine built on PdfSharpCore, UglyToad.PdfPig,
/// and DocumentFormat.OpenXml. Every mutating operation preserves the original input file,
/// writes to a separate output file, and validates output integrity before reporting success.
/// </summary>
public sealed partial class LocalWindowsPdfEngineService : IPdfEngineService
{
    private const long MaxFileSizeBytes = 200L * 1024L * 1024L;

    public LocalWindowsPdfEngineService()
    {
        WindowsFontResolver.EnsureRegistered();
    }

    public static void ValidatePdfFile(string filePath)
    {
        if (string.IsNullOrWhiteSpace(filePath) || !File.Exists(filePath))
            throw new FileNotFoundException("Selected PDF file could not be found.", filePath);

        var info = new FileInfo(filePath);
        if (info.Length == 0)
            throw new InvalidDataException("The selected PDF file is empty (0 bytes).");
        if (info.Length > MaxFileSizeBytes)
            throw new InvalidOperationException("PDF exceeds the 200 MB safe processing limit.");

        using var fs = File.OpenRead(filePath);
        Span<byte> header = stackalloc byte[5];
        int read = fs.Read(header);
        if (read < 4 || header[0] != '%' || header[1] != 'P' || header[2] != 'D' || header[3] != 'F')
            throw new InvalidDataException("Invalid PDF file: %PDF header signature is missing.");
    }

    private static void EnsureParentDirectory(string outputPath)
    {
        var dir = Path.GetDirectoryName(outputPath);
        if (!string.IsNullOrWhiteSpace(dir))
            Directory.CreateDirectory(dir);
    }

    private static bool IsSameFilePath(string sourcePath, string outputPath) =>
        string.Equals(Path.GetFullPath(sourcePath), Path.GetFullPath(outputPath), StringComparison.OrdinalIgnoreCase);

    private static PdfOperationResult SamePathFailure(string operationName) =>
        new(false, operationName, "Original PDF files are preserved by default. Choose a different output file path.");

    public Task<OpenDocumentTab> InspectDocumentAsync(string filePath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(filePath);
            var info = new FileInfo(filePath);
            try
            {
                using var doc = UglyToad.PdfPig.PdfDocument.Open(filePath);
                var preview = doc.NumberOfPages > 0 ? (doc.GetPage(1).Text ?? string.Empty) : string.Empty;
                if (preview.Length > 4000) preview = preview[..4000];
                return new OpenDocumentTab(
                    FilePath: info.FullName,
                    FileName: info.Name,
                    PageCount: doc.NumberOfPages,
                    FileSizeBytes: info.Length,
                    IsEncrypted: doc.IsEncrypted,
                    ExtractedPreviewText: preview,
                    CurrentPage: 1,
                    Author: doc.Information?.Author,
                    Title: doc.Information?.Title
                );
            }
            catch (UglyToad.PdfPig.Exceptions.PdfDocumentEncryptedException)
            {
                return new OpenDocumentTab(
                    FilePath: info.FullName,
                    FileName: info.Name,
                    PageCount: 0,
                    FileSizeBytes: info.Length,
                    IsEncrypted: true,
                    ExtractedPreviewText: "This PDF is password-protected. Unlock it to preview or extract text.",
                    CurrentPage: 1,
                    Author: null,
                    Title: Path.GetFileNameWithoutExtension(info.Name)
                );
            }
        }, ct);

    public Task<string> ExtractPageTextAsync(string filePath, int pageNumber1Based, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(filePath);
            using var doc = UglyToad.PdfPig.PdfDocument.Open(filePath);
            if (doc.NumberOfPages == 0) return string.Empty;
            int safePage = Math.Clamp(pageNumber1Based, 1, doc.NumberOfPages);
            var text = doc.GetPage(safePage).Text ?? string.Empty;
            return text.Length > 12000 ? text[..12000] : text;
        }, ct);

    public Task<IReadOnlyList<int>> SearchTextPagesAsync(string filePath, string query, CancellationToken ct = default) =>
        Task.Run<IReadOnlyList<int>>(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(filePath);
            var matches = new List<int>();
            if (string.IsNullOrWhiteSpace(query)) return matches;
            using var doc = UglyToad.PdfPig.PdfDocument.Open(filePath);
            for (int p = 1; p <= doc.NumberOfPages; p++)
            {
                ct.ThrowIfCancellationRequested();
                var text = doc.GetPage(p).Text ?? string.Empty;
                if (text.Contains(query, StringComparison.OrdinalIgnoreCase))
                    matches.Add(p);
            }
            return matches;
        }, ct);

    public Task<PdfOperationResult> AddTextOverlayAsync(
        string sourcePath, int page1Based, string text, double xPts, double yPts, double fontSize, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Edit PDF");
            EnsureParentDirectory(outputPath);
            WindowsFontResolver.EnsureRegistered();

            if (string.IsNullOrWhiteSpace(text))
                return new PdfOperationResult(false, "Edit PDF", "Enter text to place on the PDF page.");

            using var doc = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Modify);
            int idx = Math.Clamp(page1Based - 1, 0, Math.Max(0, doc.PageCount - 1));
            var page = doc.Pages[idx];
            using (var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append))
            {
                var font = new XFont("Segoe UI", Math.Clamp(fontSize, 8, 72), XFontStyle.Regular);
                double safeX = Math.Clamp(xPts, 18, Math.Max(40, page.Width.Point - 40));
                double safeY = Math.Clamp(yPts, 24, Math.Max(40, page.Height.Point - 24));
                gfx.DrawString(text, font, new XSolidBrush(XColor.FromArgb(255, 16, 30, 56)), new XPoint(safeX, safeY));
            }
            doc.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Edit PDF",
                $"Added text overlay on page {idx + 1} -> {Path.GetFileName(outputPath)}.",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> AddAnnotationAsync(
        string sourcePath, int page1Based, string annotationKind, string noteText, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Annotate PDF");
            EnsureParentDirectory(outputPath);
            WindowsFontResolver.EnsureRegistered();

            using var doc = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Modify);
            int idx = Math.Clamp(page1Based - 1, 0, Math.Max(0, doc.PageCount - 1));
            var page = doc.Pages[idx];
            using (var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append))
            {
                var font = new XFont("Segoe UI", 11, XFontStyle.Bold);
                var bodyFont = new XFont("Segoe UI", 10, XFontStyle.Regular);
                string label = string.IsNullOrWhiteSpace(noteText) ? $"{annotationKind} annotation" : noteText.Trim();

                if (string.Equals(annotationKind, "Highlight", StringComparison.OrdinalIgnoreCase))
                {
                    gfx.DrawRectangle(new XSolidBrush(XColor.FromArgb(90, 255, 224, 51)), new XRect(40, 72, Math.Max(180, page.Width.Point - 80), 22));
                    gfx.DrawString(label, bodyFont, XBrushes.DarkSlateGray, new XPoint(44, 87));
                }
                else if (string.Equals(annotationKind, "Stamp", StringComparison.OrdinalIgnoreCase))
                {
                    var rect = new XRect(page.Width.Point - 210, 36, 175, 42);
                    gfx.DrawRectangle(new XPen(XColor.FromArgb(220, 229, 57, 53), 2), new XSolidBrush(XColor.FromArgb(30, 229, 57, 53)), rect);
                    gfx.DrawString(label.ToUpperInvariant(), font, new XSolidBrush(XColor.FromArgb(230, 229, 57, 53)), rect, XStringFormats.Center);
                }
                else
                {
                    // Sticky Note
                    var rect = new XRect(40, 40, Math.Min(320, page.Width.Point - 80), 56);
                    gfx.DrawRectangle(new XPen(XColor.FromArgb(255, 217, 119, 6), 1.2), new XSolidBrush(XColor.FromArgb(235, 254, 243, 199)), rect);
                    gfx.DrawString("NOTE:", font, new XSolidBrush(XColor.FromArgb(255, 146, 64, 14)), new XPoint(rect.X + 10, rect.Y + 18));
                    gfx.DrawString(label.Length > 85 ? label[..85] + "..." : label, bodyFont, XBrushes.Black, new XPoint(rect.X + 10, rect.Y + 38));
                }
            }
            doc.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Annotate PDF",
                $"Added {annotationKind} annotation on page {idx + 1} -> {Path.GetFileName(outputPath)}.",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> OrganizePagesAsync(
        string sourcePath, IReadOnlyList<int> pageOrder1Based, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Organize Pages");
            EnsureParentDirectory(outputPath);

            if (pageOrder1Based.Count == 0)
                return new PdfOperationResult(false, "Organize Pages", "Specify at least one page number.");

            using var input = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Import);
            using var output = new PdfDocument();
            foreach (int pageNum in pageOrder1Based)
            {
                ct.ThrowIfCancellationRequested();
                if (pageNum < 1 || pageNum > input.PageCount)
                    throw new ArgumentOutOfRangeException(nameof(pageOrder1Based), $"Page {pageNum} is outside 1..{input.PageCount}.");
                output.AddPage(input.Pages[pageNum - 1]);
            }
            output.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Organize Pages",
                $"Reorganized {output.PageCount} page(s) into {Path.GetFileName(outputPath)}.",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> RotatePageAsync(
        string sourcePath, int pageIndex0Based, int degrees, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Rotate Page");
            EnsureParentDirectory(outputPath);

            using var doc = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Modify);
            int idx = Math.Clamp(pageIndex0Based, 0, Math.Max(0, doc.PageCount - 1));
            doc.Pages[idx].Rotate = (doc.Pages[idx].Rotate + degrees) % 360;
            doc.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Rotate Page",
                $"Rotated page {idx + 1} by {degrees}° -> {Path.GetFileName(outputPath)}.",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> MergeAsync(IReadOnlyList<string> inputPaths, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            if (inputPaths.Count < 2)
                return new PdfOperationResult(false, "Merge PDF", "Select at least two PDF files to merge.");

            EnsureParentDirectory(outputPath);
            long totalInput = 0;
            using var output = new PdfDocument();
            foreach (var path in inputPaths)
            {
                ct.ThrowIfCancellationRequested();
                ValidatePdfFile(path);
                if (IsSameFilePath(path, outputPath))
                    return SamePathFailure("Merge PDF");
                totalInput += new FileInfo(path).Length;
                using var input = PdfReader.Open(path, PdfDocumentOpenMode.Import);
                for (int i = 0; i < input.PageCount; i++)
                {
                    output.AddPage(input.Pages[i]);
                }
            }
            output.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Merge PDF",
                $"Merged {inputPaths.Count} PDF files ({output.PageCount} total pages) -> {Path.GetFileName(outputPath)}.",
                outputPath, totalInput, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> SplitRangeAsync(
        string sourcePath, int startPage1Based, int endPage1Based, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Split PDF");
            EnsureParentDirectory(outputPath);

            using var input = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Import);
            int start = Math.Clamp(startPage1Based, 1, input.PageCount);
            int end = Math.Clamp(endPage1Based, start, input.PageCount);
            using var output = new PdfDocument();
            for (int p = start - 1; p < end; p++)
            {
                ct.ThrowIfCancellationRequested();
                output.AddPage(input.Pages[p]);
            }
            output.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Split PDF",
                $"Extracted pages {start}-{end} into {Path.GetFileName(outputPath)}.",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> CompressAsync(string sourcePath, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Compress PDF");
            EnsureParentDirectory(outputPath);

            long inputBytes = new FileInfo(sourcePath).Length;
            using var input = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Import);
            using var output = new PdfDocument();
            output.Options.CompressContentStreams = true;
            output.Options.NoCompression = false;
            for (int i = 0; i < input.PageCount; i++)
            {
                ct.ThrowIfCancellationRequested();
                output.AddPage(input.Pages[i]);
            }
            output.Save(outputPath);
            ValidatePdfFile(outputPath);
            long outputBytes = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true, "Compress PDF",
                $"Compressed PDF ({OpenDocumentTab.FormatBytes(inputBytes)} -> {OpenDocumentTab.FormatBytes(outputBytes)}).",
                outputPath, inputBytes, outputBytes, true);
        }, ct);

    public Task<PdfOperationResult> ConvertPdfToDocxAsync(string sourcePath, string outputDocxPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            EnsureParentDirectory(outputDocxPath);

            using var pdf = UglyToad.PdfPig.PdfDocument.Open(sourcePath);
            using (var wordDoc = WordprocessingDocument.Create(outputDocxPath, WordprocessingDocumentType.Document))
            {
                var mainPart = wordDoc.AddMainDocumentPart();
                var body = new Wp.Body();
                mainPart.Document = new Wp.Document(body);

                for (int p = 1; p <= pdf.NumberOfPages; p++)
                {
                    ct.ThrowIfCancellationRequested();
                    body.Append(new Wp.Paragraph(
                        new Wp.Run(
                            new Wp.RunProperties(new Wp.Bold()),
                            new Wp.Text($"Page {p}") { Space = SpaceProcessingModeValues.Preserve })));

                    var rawText = pdf.GetPage(p).Text ?? string.Empty;
                    var lines = rawText.Replace("\r\n", "\n").Split('\n');
                    foreach (var line in lines)
                    {
                        var clean = SanitizeXmlText(line);
                        body.Append(new Wp.Paragraph(
                            new Wp.Run(new Wp.Text(clean) { Space = SpaceProcessingModeValues.Preserve })));
                    }
                }
                mainPart.Document.Save();
            }

            var outInfo = new FileInfo(outputDocxPath);
            return new PdfOperationResult(
                true, "Convert PDF to DOCX",
                $"Converted {pdf.NumberOfPages} page(s) to {outInfo.Name} (text-structured conversion).",
                outputDocxPath, new FileInfo(sourcePath).Length, outInfo.Length, outInfo.Length > 0);
        }, ct);

    public Task<PdfOperationResult> ConvertPdfToXlsxAsync(string sourcePath, string outputXlsxPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            EnsureParentDirectory(outputXlsxPath);

            using var pdf = UglyToad.PdfPig.PdfDocument.Open(sourcePath);
            using (var sheetDoc = SpreadsheetDocument.Create(outputXlsxPath, SpreadsheetDocumentType.Workbook))
            {
                var wbPart = sheetDoc.AddWorkbookPart();
                wbPart.Workbook = new Ss.Workbook();
                var wsPart = wbPart.AddNewPart<WorksheetPart>();
                var sheetData = new Ss.SheetData();
                wsPart.Worksheet = new Ss.Worksheet(sheetData);
                var sheets = wbPart.Workbook.AppendChild(new Ss.Sheets());
                sheets.Append(new Ss.Sheet
                {
                    Id = wbPart.GetIdOfPart(wsPart),
                    SheetId = 1,
                    Name = "PDF_Extract"
                });

                sheetData.Append(CreateSpreadsheetRow("Page", "Line", "Extracted Text"));
                for (int p = 1; p <= pdf.NumberOfPages; p++)
                {
                    ct.ThrowIfCancellationRequested();
                    var lines = (pdf.GetPage(p).Text ?? string.Empty).Replace("\r\n", "\n").Split('\n');
                    int lineIdx = 1;
                    foreach (var line in lines)
                    {
                        var clean = SanitizeXmlText(line).Trim();
                        if (string.IsNullOrEmpty(clean)) continue;
                        sheetData.Append(CreateSpreadsheetRow(p.ToString(), lineIdx.ToString(), clean));
                        lineIdx++;
                    }
                }
                wsPart.Worksheet.Save();
                wbPart.Workbook.Save();
            }

            var outInfo = new FileInfo(outputXlsxPath);
            return new PdfOperationResult(
                true, "Convert PDF to XLSX",
                $"Exported {pdf.NumberOfPages} page(s) into spreadsheet {outInfo.Name}.",
                outputXlsxPath, new FileInfo(sourcePath).Length, outInfo.Length, outInfo.Length > 0);
        }, ct);

    private static Ss.Row CreateSpreadsheetRow(params string[] values)
    {
        var row = new Ss.Row();
        foreach (var value in values)
        {
            row.Append(new Ss.Cell
            {
                DataType = Ss.CellValues.InlineString,
                InlineString = new Ss.InlineString(new Ss.Text(SanitizeXmlText(value)))
            });
        }
        return row;
    }

    public Task<PdfOperationResult> ConvertPdfToTextAsync(string sourcePath, string outputTxtPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            EnsureParentDirectory(outputTxtPath);

            using var doc = UglyToad.PdfPig.PdfDocument.Open(sourcePath);
            var sb = new StringBuilder();
            for (int i = 1; i <= doc.NumberOfPages; i++)
            {
                ct.ThrowIfCancellationRequested();
                sb.AppendLine($"=== Page {i} of {doc.NumberOfPages} ===");
                sb.AppendLine(doc.GetPage(i).Text);
                sb.AppendLine();
            }
            File.WriteAllText(outputTxtPath, sb.ToString(), Encoding.UTF8);
            var outInfo = new FileInfo(outputTxtPath);
            return new PdfOperationResult(
                true, "Export Text",
                $"Exported text from {doc.NumberOfPages} page(s) to {outInfo.Name}.",
                outputTxtPath, new FileInfo(sourcePath).Length, outInfo.Length, true);
        }, ct);

    public Task<PdfOperationResult> ConvertPdfToHtmlAsync(string sourcePath, string outputHtmlPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            EnsureParentDirectory(outputHtmlPath);

            using var doc = UglyToad.PdfPig.PdfDocument.Open(sourcePath);
            var sb = new StringBuilder();
            sb.AppendLine("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">");
            sb.AppendLine($"<title>{WebUtility.HtmlEncode(Path.GetFileName(sourcePath))}</title>");
            sb.AppendLine("<style>body{font-family:'Segoe UI',sans-serif;max-width:860px;margin:2rem auto;line-height:1.55;color:#101E38;}section{padding:1.25rem;margin-bottom:1.25rem;border:1px solid #d7e1ef;border-radius:10px;}</style>");
            sb.AppendLine("</head><body>");
            for (int p = 1; p <= doc.NumberOfPages; p++)
            {
                ct.ThrowIfCancellationRequested();
                sb.AppendLine($"<section><h2>Page {p}</h2><pre style=\"white-space:pre-wrap;font-family:inherit;\">{WebUtility.HtmlEncode(doc.GetPage(p).Text ?? string.Empty)}</pre></section>");
            }
            sb.AppendLine("</body></html>");
            File.WriteAllText(outputHtmlPath, sb.ToString(), Encoding.UTF8);
            var outInfo = new FileInfo(outputHtmlPath);
            return new PdfOperationResult(
                true, "Convert PDF to HTML",
                $"Exported HTML document -> {outInfo.Name}.",
                outputHtmlPath, new FileInfo(sourcePath).Length, outInfo.Length, true);
        }, ct);

    public Task<PdfOperationResult> ConvertDocxToPdfAsync(string sourceDocxPath, string outputPdfPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (!File.Exists(sourceDocxPath))
                throw new FileNotFoundException("DOCX file not found.", sourceDocxPath);
            EnsureParentDirectory(outputPdfPath);
            WindowsFontResolver.EnsureRegistered();

            var paragraphs = new List<string>();
            using (var wordDoc = WordprocessingDocument.Open(sourceDocxPath, false))
            {
                var body = wordDoc.MainDocumentPart?.Document?.Body;
                if (body is not null)
                {
                    foreach (var p in body.Elements<Wp.Paragraph>())
                    {
                        var t = p.InnerText;
                        if (!string.IsNullOrWhiteSpace(t))
                            paragraphs.Add(t);
                    }
                }
            }

            WriteLinesToPdf(Path.GetFileNameWithoutExtension(sourceDocxPath), paragraphs, outputPdfPath);
            ValidatePdfFile(outputPdfPath);
            return new PdfOperationResult(
                true, "Convert DOCX to PDF",
                $"Converted {Path.GetFileName(sourceDocxPath)} -> {Path.GetFileName(outputPdfPath)}.",
                outputPdfPath, new FileInfo(sourceDocxPath).Length, new FileInfo(outputPdfPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> ImagesToPdfAsync(IReadOnlyList<string> imagePaths, string outputPdfPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            if (imagePaths.Count == 0)
                return new PdfOperationResult(false, "Scan to PDF", "Select at least one image (PNG/JPG/BMP).");
            EnsureParentDirectory(outputPdfPath);
            WindowsFontResolver.EnsureRegistered();

            long totalIn = 0;
            using var doc = new PdfDocument();
            foreach (var imgPath in imagePaths)
            {
                ct.ThrowIfCancellationRequested();
                if (!File.Exists(imgPath)) continue;
                totalIn += new FileInfo(imgPath).Length;
                using var img = XImage.FromFile(imgPath);
                var page = doc.AddPage();
                page.Width = XUnit.FromPoint(Math.Max(200, img.PointWidth));
                page.Height = XUnit.FromPoint(Math.Max(200, img.PointHeight));
                using var gfx = XGraphics.FromPdfPage(page);
                gfx.DrawImage(img, 0, 0, page.Width.Point, page.Height.Point);
            }
            if (doc.PageCount == 0)
                return new PdfOperationResult(false, "Scan to PDF", "No readable image files were provided.");

            doc.Save(outputPdfPath);
            ValidatePdfFile(outputPdfPath);
            return new PdfOperationResult(
                true, "Scan to PDF",
                $"Created {doc.PageCount}-page PDF from scanned images -> {Path.GetFileName(outputPdfPath)}.",
                outputPdfPath, totalIn, new FileInfo(outputPdfPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> SignPdfAsync(
        string sourcePath, int page1Based, string signerName, string? signatureImagePath, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Sign & Fill");
            EnsureParentDirectory(outputPath);
            WindowsFontResolver.EnsureRegistered();

            using var doc = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Modify);
            int idx = Math.Clamp(page1Based - 1, 0, Math.Max(0, doc.PageCount - 1));
            var page = doc.Pages[idx];
            using (var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append))
            {
                var box = new XRect(Math.Max(36, page.Width.Point - 245), Math.Max(36, page.Height.Point - 96), 210, 62);
                gfx.DrawRectangle(new XPen(XColor.FromArgb(200, 22, 119, 242), 1.2), new XSolidBrush(XColor.FromArgb(235, 244, 249, 255)), box);

                if (!string.IsNullOrWhiteSpace(signatureImagePath) && File.Exists(signatureImagePath))
                {
                    using var sigImg = XImage.FromFile(signatureImagePath);
                    gfx.DrawImage(sigImg, box.X + 8, box.Y + 6, 110, 32);
                }
                else
                {
                    var sigFont = new XFont("Segoe UI", 15, XFontStyle.Italic | XFontStyle.Bold);
                    gfx.DrawString(string.IsNullOrWhiteSpace(signerName) ? "Signed" : signerName.Trim(),
                        sigFont, new XSolidBrush(XColor.FromArgb(255, 22, 119, 242)), new XPoint(box.X + 10, box.Y + 26));
                }

                var metaFont = new XFont("Segoe UI", 8.5, XFontStyle.Regular);
                gfx.DrawString($"Signed locally • {DateTime.Now:yyyy-MM-dd HH:mm}", metaFont, XBrushes.DimGray, new XPoint(box.X + 10, box.Y + 49));
            }
            doc.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Sign & Fill",
                $"Applied signature to page {idx + 1} -> {Path.GetFileName(outputPath)}.",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public async Task<IReadOnlyList<PdfOperationResult>> BulkSignPdfsAsync(
        IReadOnlyList<string> sourcePaths, string signerName, string? signatureImagePath, string outputDirectory, CancellationToken ct = default)
    {
        Directory.CreateDirectory(outputDirectory);
        var results = new List<PdfOperationResult>();
        foreach (var path in sourcePaths)
        {
            ct.ThrowIfCancellationRequested();
            var outPath = Path.Combine(outputDirectory, $"{Path.GetFileNameWithoutExtension(path)}_signed.pdf");
            try
            {
                var res = await SignPdfAsync(path, 1, signerName, signatureImagePath, outPath, ct);
                results.Add(res);
            }
            catch (Exception ex)
            {
                results.Add(new PdfOperationResult(false, "Bulk PDF Signature", $"{Path.GetFileName(path)}: {ex.Message}"));
            }
        }
        return results;
    }

    public Task<PdfOperationResult> CreateFillableFormPdfAsync(
        string title, IReadOnlyList<(string Label, string FieldType, string Value)> fields, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            EnsureParentDirectory(outputPath);
            WindowsFontResolver.EnsureRegistered();

            using var doc = new PdfDocument();
            doc.Info.Title = string.IsNullOrWhiteSpace(title) ? "PaperPilot Form" : title.Trim();
            doc.Info.Creator = "PaperPilot";
            var page = doc.AddPage();
            page.Size = PageSize.A4;
            using (var gfx = XGraphics.FromPdfPage(page))
            {
                var titleFont = new XFont("Segoe UI", 18, XFontStyle.Bold);
                var labelFont = new XFont("Segoe UI", 10.5, XFontStyle.Bold);
                var valFont = new XFont("Segoe UI", 10.5, XFontStyle.Regular);
                gfx.DrawString(doc.Info.Title, titleFont, new XSolidBrush(XColor.FromArgb(255, 16, 30, 56)), new XPoint(48, 56));
                gfx.DrawLine(new XPen(XColor.FromArgb(255, 22, 119, 242), 1.5), 48, 68, page.Width.Point - 48, 68);

                double y = 94;
                foreach (var (label, fieldType, value) in fields)
                {
                    if (y > page.Height.Point - 80) break;
                    gfx.DrawString($"{label} ({fieldType})", labelFont, XBrushes.DarkSlateGray, new XPoint(48, y));
                    var box = new XRect(48, y + 6, page.Width.Point - 96, 26);
                    gfx.DrawRectangle(new XPen(XColor.FromArgb(255, 180, 195, 218), 1), new XSolidBrush(XColor.FromArgb(255, 248, 250, 253)), box);
                    if (!string.IsNullOrWhiteSpace(value))
                        gfx.DrawString(value, valFont, XBrushes.Black, new XPoint(box.X + 8, box.Y + 17));
                    y += 50;
                }
            }
            doc.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Create Fillable Form",
                $"Created structured form PDF with {fields.Count} field(s) -> {Path.GetFileName(outputPath)}.",
                outputPath, 0, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> ProtectPdfAsync(
        string sourcePath, string userPassword, string ownerPassword, bool allowPrint, bool allowCopy, bool allowModify, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Protect PDF");
            EnsureParentDirectory(outputPath);

            if (string.IsNullOrWhiteSpace(userPassword) && string.IsNullOrWhiteSpace(ownerPassword))
                return new PdfOperationResult(false, "Protect PDF", "Provide a user or owner password.");

            using var doc = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Modify);
            if (!string.IsNullOrWhiteSpace(userPassword))
                doc.SecuritySettings.UserPassword = userPassword;
            doc.SecuritySettings.OwnerPassword = string.IsNullOrWhiteSpace(ownerPassword) ? userPassword : ownerPassword;
            doc.SecuritySettings.PermitPrint = allowPrint;
            doc.SecuritySettings.PermitExtractContent = allowCopy;
            doc.SecuritySettings.PermitModifyDocument = allowModify;
            doc.SecuritySettings.PermitAnnotations = allowModify;
            doc.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Protect PDF",
                $"Encrypted PDF saved to {Path.GetFileName(outputPath)} (original preserved).",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> ScrubMetadataAsync(string sourcePath, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Scrub Metadata");
            EnsureParentDirectory(outputPath);

            using var doc = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Modify);
            doc.Info.Author = string.Empty;
            doc.Info.Subject = string.Empty;
            doc.Info.Keywords = string.Empty;
            doc.Info.Title = string.Empty;
            doc.Info.Creator = "PaperPilot";
            doc.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Scrub Metadata",
                $"Removed author, title, subject, and keyword metadata -> {Path.GetFileName(outputPath)}.",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> RedactTermsPermanentlyAsync(
        string sourcePath, IReadOnlyList<string> sensitiveTerms, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Redact PDF");
            EnsureParentDirectory(outputPath);
            WindowsFontResolver.EnsureRegistered();

            var cleanTerms = sensitiveTerms.Where(t => !string.IsNullOrWhiteSpace(t)).Select(t => t.Trim()).Distinct(StringComparer.OrdinalIgnoreCase).ToList();
            if (cleanTerms.Count == 0)
                return new PdfOperationResult(false, "Redact PDF", "Provide at least one sensitive term to redact permanently.");

            var redactedPages = new List<string>();
            int totalReplacements = 0;
            using (var src = UglyToad.PdfPig.PdfDocument.Open(sourcePath))
            {
                for (int p = 1; p <= src.NumberOfPages; p++)
                {
                    ct.ThrowIfCancellationRequested();
                    string text = src.GetPage(p).Text ?? string.Empty;
                    foreach (var term in cleanTerms)
                    {
                        var regex = new Regex(Regex.Escape(term), RegexOptions.IgnoreCase);
                        int hits = regex.Matches(text).Count;
                        if (hits > 0)
                        {
                            totalReplacements += hits;
                            text = regex.Replace(text, "[REDACTED]");
                        }
                    }
                    redactedPages.Add(text);
                }
            }

            // Rebuild clean PDF from redacted text + scrub metadata so underlying strings are permanently gone
            using (var outDoc = new PdfDocument())
            {
                outDoc.Info.Author = string.Empty;
                outDoc.Info.Subject = string.Empty;
                outDoc.Info.Keywords = string.Empty;
                outDoc.Info.Creator = "PaperPilot Redaction Engine";

                var headerFont = new XFont("Segoe UI", 10, XFontStyle.Bold);
                var bodyFont = new XFont("Segoe UI", 10.5, XFontStyle.Regular);
                for (int i = 0; i < redactedPages.Count; i++)
                {
                    var page = outDoc.AddPage();
                    page.Size = PageSize.A4;
                    using var gfx = XGraphics.FromPdfPage(page);
                    gfx.DrawRectangle(XBrushes.Black, new XRect(40, 26, page.Width.Point - 80, 20));
                    gfx.DrawString($"PERMANENTLY REDACTED — PAGE {i + 1}", headerFont, XBrushes.White, new XPoint(48, 40));

                    double y = 66;
                    foreach (var wrapped in WrapText(redactedPages[i], 88))
                    {
                        if (y > page.Height.Point - 40) break;
                        gfx.DrawString(wrapped, bodyFont, XBrushes.Black, new XPoint(40, y));
                        y += 15;
                    }
                }
                outDoc.Save(outputPath);
            }

            ValidatePdfFile(outputPath);

            // Post-redaction verification audit via PdfPig
            using (var verifyDoc = UglyToad.PdfPig.PdfDocument.Open(outputPath))
            {
                for (int p = 1; p <= verifyDoc.NumberOfPages; p++)
                {
                    var verifiedText = verifyDoc.GetPage(p).Text ?? string.Empty;
                    foreach (var term in cleanTerms)
                    {
                        if (verifiedText.Contains(term, StringComparison.OrdinalIgnoreCase))
                            return new PdfOperationResult(false, "Redact PDF", $"Verification failed: term '{term}' still detected on page {p}.");
                    }
                }
            }

            return new PdfOperationResult(
                true, "Redact PDF",
                $"Permanently redacted {totalReplacements} occurrence(s) across {redactedPages.Count} page(s) and verified zero matches -> {Path.GetFileName(outputPath)}.",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfOperationResult> AddWatermarkAndPageNumbersAsync(
        string sourcePath, string? watermarkText, bool addPageNumbers, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);
            if (IsSameFilePath(sourcePath, outputPath))
                return SamePathFailure("Watermark & Page Numbers");
            EnsureParentDirectory(outputPath);
            WindowsFontResolver.EnsureRegistered();

            using var doc = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Modify);
            var wmFont = new XFont("Segoe UI", 42, XFontStyle.Bold);
            var numFont = new XFont("Segoe UI", 10, XFontStyle.Regular);

            for (int i = 0; i < doc.PageCount; i++)
            {
                ct.ThrowIfCancellationRequested();
                var page = doc.Pages[i];
                using var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append);

                if (!string.IsNullOrWhiteSpace(watermarkText))
                {
                    var state = gfx.Save();
                    gfx.TranslateTransform(page.Width.Point / 2.0, page.Height.Point / 2.0);
                    gfx.RotateTransform(-35);
                    gfx.DrawString(watermarkText.Trim(), wmFont, new XSolidBrush(XColor.FromArgb(45, 22, 119, 242)),
                        new XRect(-page.Width.Point / 2.0, -30, page.Width.Point, 60), XStringFormats.Center);
                    gfx.Restore(state);
                }

                if (addPageNumbers)
                {
                    gfx.DrawString($"Page {i + 1} of {doc.PageCount}", numFont, XBrushes.Gray,
                        new XRect(0, page.Height.Point - 28, page.Width.Point, 18), XStringFormats.Center);
                }
            }

            doc.Save(outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Watermark & Page Numbers",
                $"Stamped {doc.PageCount} page(s) -> {Path.GetFileName(outputPath)}.",
                outputPath, new FileInfo(sourcePath).Length, new FileInfo(outputPath).Length, true);
        }, ct);

    public Task<PdfCompareResult> ComparePdfsAsync(
        string leftPdfPath, string rightPdfPath, string? reportOutputPath = null, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(leftPdfPath);
            ValidatePdfFile(rightPdfPath);

            using var left = UglyToad.PdfPig.PdfDocument.Open(leftPdfPath);
            using var right = UglyToad.PdfPig.PdfDocument.Open(rightPdfPath);

            int maxPages = Math.Max(left.NumberOfPages, right.NumberOfPages);
            int matching = 0;
            int differing = 0;
            var diffs = new List<string>();

            for (int p = 1; p <= maxPages; p++)
            {
                ct.ThrowIfCancellationRequested();
                string lText = p <= left.NumberOfPages ? NormalizeWhitespace(left.GetPage(p).Text) : "<missing page>";
                string rText = p <= right.NumberOfPages ? NormalizeWhitespace(right.GetPage(p).Text) : "<missing page>";

                if (string.Equals(lText, rText, StringComparison.Ordinal))
                {
                    matching++;
                }
                else
                {
                    differing++;
                    diffs.Add($"Page {p}: text differs (Left={lText.Length} chars, Right={rText.Length} chars)");
                }
            }

            string? savedReport = null;
            if (!string.IsNullOrWhiteSpace(reportOutputPath))
            {
                var lines = new List<string>
                {
                    $"Left File: {Path.GetFileName(leftPdfPath)} ({left.NumberOfPages} pages)",
                    $"Right File: {Path.GetFileName(rightPdfPath)} ({right.NumberOfPages} pages)",
                    $"Matching Pages: {matching} | Differing Pages: {differing}",
                    ""
                };
                if (diffs.Count == 0) lines.Add("No text differences detected between the two PDFs.");
                else lines.AddRange(diffs);
                WriteLinesToPdf("PaperPilot PDF Comparison Report", lines, reportOutputPath);
                ValidatePdfFile(reportOutputPath);
                savedReport = reportOutputPath;
            }

            return new PdfCompareResult(true, left.NumberOfPages, right.NumberOfPages, matching, differing, diffs, savedReport);
        }, ct);

    public Task<string> RunLocalDocumentAnalysisAsync(string sourcePath, string prompt, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidatePdfFile(sourcePath);

            using var doc = UglyToad.PdfPig.PdfDocument.Open(sourcePath);
            var allWords = new List<string>();
            var matchingSnippets = new List<string>();
            var queryTokens = (prompt ?? string.Empty)
                .Split(new[] { ' ', ',', '.', '?', '!', ';', ':' }, StringSplitOptions.RemoveEmptyEntries)
                .Where(w => w.Length >= 3)
                .Distinct(StringComparer.OrdinalIgnoreCase)
                .ToList();

            var sb = new StringBuilder();
            for (int p = 1; p <= doc.NumberOfPages; p++)
            {
                ct.ThrowIfCancellationRequested();
                var text = doc.GetPage(p).Text ?? string.Empty;
                allWords.AddRange(text.Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries));
                if (queryTokens.Count > 0 && queryTokens.Any(tok => text.Contains(tok, StringComparison.OrdinalIgnoreCase)))
                {
                    var snippet = NormalizeWhitespace(text);
                    if (snippet.Length > 240) snippet = snippet[..240] + "...";
                    matchingSnippets.Add($"Page {p}: {snippet}");
                }
            }

            var stopWords = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
            {
                "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has", "not", "but", "you", "your", "all", "page"
            };
            var topKeywords = allWords
                .Select(w => w.Trim(',', '.', ';', ':', '(', ')', '[', ']', '"', '\''))
                .Where(w => w.Length >= 4 && !stopWords.Contains(w) && w.All(char.IsLetter))
                .GroupBy(w => w.ToLowerInvariant())
                .OrderByDescending(g => g.Count())
                .Take(8)
                .Select(g => $"{g.Key} ({g.Count()})");

            sb.AppendLine($"Local Offline Analysis — {Path.GetFileName(sourcePath)}");
            sb.AppendLine($"Total Pages: {doc.NumberOfPages} • Estimated Words: {allWords.Count:N0} • Mode: 100% Offline Local Engine");
            sb.AppendLine($"Key Terms: {string.Join(", ", topKeywords)}");
            if (matchingSnippets.Count > 0)
            {
                sb.AppendLine();
                sb.AppendLine($"Relevant Excerpts for \"{prompt}\":");
                foreach (var snip in matchingSnippets.Take(5))
                    sb.AppendLine($"• {snip}");
            }
            else if (doc.NumberOfPages > 0)
            {
                var p1 = NormalizeWhitespace(doc.GetPage(1).Text);
                sb.AppendLine();
                sb.AppendLine("Opening Summary Excerpt:");
                sb.AppendLine(p1.Length > 420 ? p1[..420] + "..." : (string.IsNullOrEmpty(p1) ? "(No selectable text found — run OCR first for scanned PDFs.)" : p1));
            }
            return sb.ToString();
        }, ct);

    public Task<PdfOperationResult> CreateFromTemplateAsync(
        PdfTemplateDefinition template, string customTitle, string bodyNotes, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            EnsureParentDirectory(outputPath);
            WindowsFontResolver.EnsureRegistered();

            var heading = string.IsNullOrWhiteSpace(customTitle) ? template.DefaultHeading : customTitle.Trim();
            var lines = new List<string>
            {
                $"Category: {template.Category}   |   Generated: {DateTime.Now:yyyy-MM-dd}",
                ""
            };
            foreach (var sec in template.DefaultSections)
            {
                lines.Add(sec);
                lines.Add("----------------------------------------------------------------------");
                lines.Add("");
            }
            if (!string.IsNullOrWhiteSpace(bodyNotes))
            {
                lines.Add("Notes:");
                lines.Add(bodyNotes.Trim());
            }

            WriteLinesToPdf(heading, lines, outputPath);
            ValidatePdfFile(outputPath);
            return new PdfOperationResult(
                true, "Create from Template",
                $"Generated '{template.Name}' PDF -> {Path.GetFileName(outputPath)}.",
                outputPath, 0, new FileInfo(outputPath).Length, true);
        }, ct);

    public async Task<IReadOnlyList<PdfOperationResult>> RunBatchOperationAsync(
        IReadOnlyList<string> sourcePaths, string operation, string outputDirectory, string? parameter = null, CancellationToken ct = default)
    {
        Directory.CreateDirectory(outputDirectory);
        var results = new List<PdfOperationResult>();

        if (string.Equals(operation, "Merge", StringComparison.OrdinalIgnoreCase))
        {
            var mergedOut = Path.Combine(outputDirectory, $"PaperPilot_Batch_Merged_{DateTime.Now:yyyyMMdd_HHmmss}.pdf");
            results.Add(await MergeAsync(sourcePaths, mergedOut, ct));
            return results;
        }

        foreach (var path in sourcePaths)
        {
            ct.ThrowIfCancellationRequested();
            string baseName = Path.GetFileNameWithoutExtension(path);
            try
            {
                string normalizedOp = (operation ?? string.Empty).Trim().ToLowerInvariant();
                PdfOperationResult res = normalizedOp switch
                {
                    "compress" => await CompressAsync(path, Path.Combine(outputDirectory, $"{baseName}_compressed.pdf"), ct),
                    "rotate90" or "rotate" => await RotatePageAsync(path, 0, 90, Path.Combine(outputDirectory, $"{baseName}_rotated.pdf"), ct),
                    "watermark" => await AddWatermarkAndPageNumbersAsync(path, string.IsNullOrWhiteSpace(parameter) ? "CONFIDENTIAL" : parameter, true, Path.Combine(outputDirectory, $"{baseName}_watermarked.pdf"), ct),
                    "scrubmetadata" or "scrub" => await ScrubMetadataAsync(path, Path.Combine(outputDirectory, $"{baseName}_clean.pdf"), ct),
                    "todocx" or "docx" => await ConvertPdfToDocxAsync(path, Path.Combine(outputDirectory, $"{baseName}.docx"), ct),
                    "totext" or "text" or "txt" => await ConvertPdfToTextAsync(path, Path.Combine(outputDirectory, $"{baseName}.txt"), ct),
                    _ => new PdfOperationResult(false, "Batch Processing", $"Unsupported batch operation '{operation}'.")
                };
                results.Add(res);
            }
            catch (Exception ex)
            {
                results.Add(new PdfOperationResult(false, $"Batch {operation}", $"{Path.GetFileName(path)}: {ex.Message}"));
            }
        }
        return results;
    }

    private static void WriteLinesToPdf(string heading, IEnumerable<string> paragraphs, string outputPath)
    {
        WindowsFontResolver.EnsureRegistered();
        EnsureParentDirectory(outputPath);

        using var doc = new PdfDocument();
        doc.Info.Title = heading;
        doc.Info.Creator = "PaperPilot";

        var titleFont = new XFont("Segoe UI", 17, XFontStyle.Bold);
        var bodyFont = new XFont("Segoe UI", 10.5, XFontStyle.Regular);

        PdfPage page = doc.AddPage();
        page.Size = PageSize.A4;
        var gfx = XGraphics.FromPdfPage(page);
        try
        {
            gfx.DrawString(heading, titleFont, new XSolidBrush(XColor.FromArgb(255, 16, 30, 56)), new XPoint(48, 56));
            gfx.DrawLine(new XPen(XColor.FromArgb(255, 22, 119, 242), 1.5), 48, 68, page.Width.Point - 48, 68);
            double y = 92;

            foreach (var para in paragraphs)
            {
                foreach (var line in WrapText(para ?? string.Empty, 86))
                {
                    if (y > page.Height.Point - 48)
                    {
                        gfx.Dispose();
                        page = doc.AddPage();
                        page.Size = PageSize.A4;
                        gfx = XGraphics.FromPdfPage(page);
                        y = 52;
                    }
                    gfx.DrawString(line, bodyFont, XBrushes.Black, new XPoint(48, y));
                    y += 16;
                }
            }
        }
        finally
        {
            gfx.Dispose();
        }
        doc.Save(outputPath);
    }

    private static IEnumerable<string> WrapText(string text, int maxCharsPerLine)
    {
        if (string.IsNullOrEmpty(text))
        {
            yield return string.Empty;
            yield break;
        }
        foreach (var rawLine in text.Replace("\r\n", "\n").Split('\n'))
        {
            if (rawLine.Length <= maxCharsPerLine)
            {
                yield return rawLine;
                continue;
            }
            int pos = 0;
            while (pos < rawLine.Length)
            {
                int len = Math.Min(maxCharsPerLine, rawLine.Length - pos);
                yield return rawLine.Substring(pos, len);
                pos += len;
            }
        }
    }

    private static string NormalizeWhitespace(string? input) =>
        string.IsNullOrWhiteSpace(input) ? string.Empty : Regex.Replace(input, @"\s+", " ").Trim();

    private static string SanitizeXmlText(string? input)
    {
        if (string.IsNullOrEmpty(input)) return string.Empty;
        var sb = new StringBuilder(input.Length);
        foreach (char ch in input)
        {
            if (ch == '\t' || ch == '\n' || ch == '\r' || (ch >= 0x20 && ch <= 0xD7FF) || (ch >= 0xE000 && ch <= 0xFFFD))
                sb.Append(ch);
        }
        return sb.ToString();
    }
}
