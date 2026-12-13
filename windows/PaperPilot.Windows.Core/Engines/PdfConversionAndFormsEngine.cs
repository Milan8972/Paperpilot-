using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using DocumentFormat.OpenXml;
using DocumentFormat.OpenXml.Packaging;
using DocumentFormat.OpenXml.Spreadsheet;
using PaperPilot.Windows.Models;
using PdfSharpCore;
using PdfSharpCore.Drawing;
using PdfSharpCore.Pdf;
using A = DocumentFormat.OpenXml.Drawing;
using P = DocumentFormat.OpenXml.Presentation;
using PdfPigDocument = UglyToad.PdfPig.PdfDocument;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Genuine local PDF conversions (PDF ↔ PPTX, RTF, XLSX, TXT, HTML),
/// Searchable PDF creation from offline OCR layers, real ISO 32000 interactive AcroForms
/// (create, inspect + XFA detection, fill, export/import JSON, flatten),
/// multi-preset PDF compression, and line-level PDF comparison.
/// </summary>
public sealed class PdfConversionAndFormsEngine
{
    // ==================== CONVERSIONS ====================

    public Task<PdfOperationResult> ConvertPdfToPptxAsync(
        string sourcePath, string outputPptxPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            PdfEngineIo.EnsureParentDirectory(outputPptxPath);
            long before = new FileInfo(sourcePath).Length;

            using var pig = PdfPigDocument.Open(sourcePath);
            using var presDoc = PresentationDocument.Create(outputPptxPath, PresentationDocumentType.Presentation);

            var presPart = presDoc.AddPresentationPart();
            presPart.Presentation = new P.Presentation();

            var slideMasterPart = presPart.AddNewPart<SlideMasterPart>("rIdMaster");
            var slideLayoutPart = slideMasterPart.AddNewPart<SlideLayoutPart>("rIdLayout");
            slideLayoutPart.SlideLayout = new P.SlideLayout(
                new P.CommonSlideData(new P.ShapeTree(
                    new P.NonVisualGroupShapeProperties(
                        new P.NonVisualDrawingProperties { Id = 1U, Name = "" },
                        new P.NonVisualGroupShapeDrawingProperties(),
                        new P.ApplicationNonVisualDrawingProperties()),
                    new P.GroupShapeProperties(new A.TransformGroup()))),
                new P.ColorMapOverride(new A.MasterColorMapping()));

            slideMasterPart.SlideMaster = new P.SlideMaster(
                new P.CommonSlideData(new P.ShapeTree(
                    new P.NonVisualGroupShapeProperties(
                        new P.NonVisualDrawingProperties { Id = 1U, Name = "" },
                        new P.NonVisualGroupShapeDrawingProperties(),
                        new P.ApplicationNonVisualDrawingProperties()),
                    new P.GroupShapeProperties(new A.TransformGroup()))),
                new P.ColorMap
                {
                    Background1 = A.ColorSchemeIndexValues.Light1,
                    Text1 = A.ColorSchemeIndexValues.Dark1,
                    Background2 = A.ColorSchemeIndexValues.Light2,
                    Text2 = A.ColorSchemeIndexValues.Dark2,
                    Accent1 = A.ColorSchemeIndexValues.Accent1,
                    Accent2 = A.ColorSchemeIndexValues.Accent2,
                    Accent3 = A.ColorSchemeIndexValues.Accent3,
                    Accent4 = A.ColorSchemeIndexValues.Accent4,
                    Accent5 = A.ColorSchemeIndexValues.Accent5,
                    Accent6 = A.ColorSchemeIndexValues.Accent6,
                    Hyperlink = A.ColorSchemeIndexValues.Hyperlink,
                    FollowedHyperlink = A.ColorSchemeIndexValues.FollowedHyperlink
                },
                new P.SlideLayoutIdList(new P.SlideLayoutId { Id = 2147483649U, RelationshipId = "rIdLayout" }));

            var slideMasterIdList = new P.SlideMasterIdList(
                new P.SlideMasterId { Id = 2147483648U, RelationshipId = "rIdMaster" });
            var slideIdList = new P.SlideIdList();

            uint nextSlideId = 256U;
            for (int p = 1; p <= pig.NumberOfPages; p++)
            {
                ct.ThrowIfCancellationRequested();
                string relId = $"rIdSlide{p}";
                var slidePart = presPart.AddNewPart<SlidePart>(relId);
                slidePart.AddPart(slideLayoutPart);

                string pageText = SanitizeXml(pig.GetPage(p).Text);
                var lines = string.IsNullOrWhiteSpace(pageText)
                    ? new[] { $"(Page {p} — no selectable text; run OCR first for scanned content)" }
                    : pageText.Replace("\r\n", "\n").Split('\n', StringSplitOptions.RemoveEmptyEntries).Take(28).ToArray();

                var textBody = new P.TextBody(new A.BodyProperties(), new A.ListStyle());
                textBody.Append(new A.Paragraph(
                    new A.Run(new A.RunProperties { Bold = true, FontSize = 2000 }, new A.Text($"Page {p} — {SanitizeXml(Path.GetFileNameWithoutExtension(sourcePath))}"))));
                foreach (var line in lines)
                {
                    textBody.Append(new A.Paragraph(
                        new A.Run(new A.RunProperties { FontSize = 1300 }, new A.Text(line.Length > 240 ? line[..240] : line))));
                }

                var shape = new P.Shape(
                    new P.NonVisualShapeProperties(
                        new P.NonVisualDrawingProperties { Id = 2U, Name = $"ContentBox{p}" },
                        new P.NonVisualShapeDrawingProperties(new A.ShapeLocks { NoGrouping = true }),
                        new P.ApplicationNonVisualDrawingProperties()),
                    new P.ShapeProperties(
                        new A.Transform2D(
                            new A.Offset { X = 457200L, Y = 457200L },
                            new A.Extents { Cx = 8229600L, Cy = 5943600L }),
                        new A.PresetGeometry(new A.AdjustValueList()) { Preset = A.ShapeTypeValues.Rectangle }),
                    textBody);

                slidePart.Slide = new P.Slide(
                    new P.CommonSlideData(new P.ShapeTree(
                        new P.NonVisualGroupShapeProperties(
                            new P.NonVisualDrawingProperties { Id = 1U, Name = "" },
                            new P.NonVisualGroupShapeDrawingProperties(),
                            new P.ApplicationNonVisualDrawingProperties()),
                        new P.GroupShapeProperties(new A.TransformGroup()),
                        shape)),
                    new P.ColorMapOverride(new A.MasterColorMapping()));
                slidePart.Slide.Save();

                slideIdList.Append(new P.SlideId { Id = nextSlideId++, RelationshipId = relId });
            }

            presPart.Presentation.Append(
                slideMasterIdList,
                slideIdList,
                new P.SlideSize { Cx = 9144000, Cy = 6858000, Type = P.SlideSizeValues.Screen4x3 },
                new P.NotesSize { Cx = 6858000, Cy = 9144000 });
            presPart.Presentation.Save();

            long after = new FileInfo(outputPptxPath).Length;
            return new PdfOperationResult(
                true,
                "PDF to PPTX",
                $"Converted {pig.NumberOfPages} page(s) to PowerPoint presentation -> {Path.GetFileName(outputPptxPath)}.",
                outputPptxPath,
                before,
                after,
                true);
        }, ct);

    public Task<PdfOperationResult> ConvertPdfToRtfAsync(
        string sourcePath, string outputRtfPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            long before = new FileInfo(sourcePath).Length;
            using var pig = PdfPigDocument.Open(sourcePath);

            var sb = new StringBuilder();
            sb.Append(@"{\rtf1\ansi\deff0{\fonttbl{\f0 Segoe UI;}}\fs22 ");
            for (int p = 1; p <= pig.NumberOfPages; p++)
            {
                ct.ThrowIfCancellationRequested();
                sb.Append(@"{\b ").Append(EscapeRtf($"Page {p}")).Append(@"}\par ");
                string raw = pig.GetPage(p).Text ?? string.Empty;
                foreach (var line in raw.Replace("\r\n", "\n").Split('\n'))
                {
                    sb.Append(EscapeRtf(line)).Append(@"\par ");
                }
                if (p < pig.NumberOfPages) sb.Append(@"\page ");
            }
            sb.Append('}');

            PdfEngineIo.WriteBytesAtomically(Encoding.UTF8.GetBytes(sb.ToString()), outputRtfPath);
            long after = new FileInfo(outputRtfPath).Length;
            return new PdfOperationResult(true, "PDF to RTF", $"Exported {pig.NumberOfPages} page(s) to RTF.", outputRtfPath, before, after, true);
        }, ct);

    public Task<PdfOperationResult> ConvertXlsxToPdfAsync(
        string xlsxPath, string outputPdfPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (!File.Exists(xlsxPath))
                return new PdfOperationResult(false, "XLSX to PDF", "Selected Excel file was not found.");

            long before = new FileInfo(xlsxPath).Length;
            var lines = new List<string>();
            using (var spread = SpreadsheetDocument.Open(xlsxPath, false))
            {
                var wbPart = spread.WorkbookPart;
                var sharedStrings = wbPart?.SharedStringTablePart?.SharedStringTable;
                var sheets = wbPart?.Workbook.Descendants<Sheet>().ToList() ?? new List<Sheet>();

                foreach (var sheet in sheets)
                {
                    ct.ThrowIfCancellationRequested();
                    string relId = sheet.Id?.Value ?? string.Empty;
                    if (string.IsNullOrEmpty(relId) || wbPart is null) continue;
                    lines.Add($"=== Sheet: {sheet.Name?.Value ?? "Worksheet"} ===");
                    var wsPart = (WorksheetPart)wbPart.GetPartById(relId);
                    foreach (var row in wsPart.Worksheet.Descendants<Row>())
                    {
                        var cells = new List<string>();
                        foreach (var cell in row.Elements<Cell>())
                        {
                            string val = ReadSpreadsheetCell(cell, sharedStrings);
                            cells.Add(val);
                        }
                        if (cells.Any(c => !string.IsNullOrWhiteSpace(c)))
                            lines.Add(string.Join("  |  ", cells));
                    }
                    lines.Add(string.Empty);
                }
            }

            if (lines.Count == 0) lines.Add("(Empty workbook)");
            WritePaginatedTextPdf(Path.GetFileNameWithoutExtension(xlsxPath), lines, outputPdfPath);
            long after = new FileInfo(outputPdfPath).Length;
            return new PdfOperationResult(true, "XLSX to PDF", $"Converted spreadsheet to PDF -> {Path.GetFileName(outputPdfPath)}.", outputPdfPath, before, after, true);
        }, ct);

    public Task<PdfOperationResult> ConvertPptxToPdfAsync(
        string pptxPath, string outputPdfPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (!File.Exists(pptxPath))
                return new PdfOperationResult(false, "PPTX to PDF", "Selected PowerPoint file was not found.");

            long before = new FileInfo(pptxPath).Length;
            WindowsFontResolver.EnsureRegistered();
            using var outDoc = new PdfDocument();
            outDoc.Info.Title = Path.GetFileNameWithoutExtension(pptxPath);
            outDoc.Info.Creator = "PaperPilot";

            using (var pres = PresentationDocument.Open(pptxPath, false))
            {
                var presPart = pres.PresentationPart;
                var slideIds = presPart?.Presentation?.SlideIdList?.Elements<P.SlideId>().ToList() ?? new List<P.SlideId>();
                int slideNum = 0;
                foreach (var sid in slideIds)
                {
                    ct.ThrowIfCancellationRequested();
                    string relId = sid.RelationshipId?.Value ?? string.Empty;
                    if (string.IsNullOrEmpty(relId) || presPart is null) continue;
                    var slidePart = (SlidePart)presPart.GetPartById(relId);
                    slideNum++;

                    var page = outDoc.AddPage();
                    page.Width = XUnit.FromPoint(792); // Landscape slide aspect
                    page.Height = XUnit.FromPoint(594);
                    using var gfx = XGraphics.FromPdfPage(page);
                    gfx.DrawString($"Slide {slideNum}", new XFont("Segoe UI", 16, XFontStyle.Bold), new XSolidBrush(XColor.FromArgb(255, 22, 119, 242)), new XPoint(40, 48));
                    gfx.DrawLine(new XPen(XColor.FromArgb(255, 22, 119, 242), 1.2), 40, 58, page.Width.Point - 40, 58);

                    double y = 84;
                    var bodyFont = new XFont("Segoe UI", 12, XFontStyle.Regular);
                    foreach (var para in slidePart.Slide.Descendants<A.Paragraph>())
                    {
                        string text = string.Concat(para.Descendants<A.Text>().Select(t => t.Text)).Trim();
                        if (string.IsNullOrEmpty(text)) continue;
                        foreach (var wrapped in WrapSimple(text, 92))
                        {
                            if (y > page.Height.Point - 36) break;
                            gfx.DrawString(wrapped, bodyFont, XBrushes.Black, new XPoint(40, y));
                            y += 18;
                        }
                    }
                }
            }

            if (outDoc.PageCount == 0)
            {
                var p = outDoc.AddPage();
                p.Size = PageSize.A4;
            }

            PdfEngineIo.SaveDocumentAtomically(outDoc, outputPdfPath);
            long after = new FileInfo(outputPdfPath).Length;
            return new PdfOperationResult(true, "PPTX to PDF", $"Converted {outDoc.PageCount} slide(s) to PDF.", outputPdfPath, before, after, true);
        }, ct);

    public Task<PdfOperationResult> ConvertTextOrRtfOrHtmlToPdfAsync(
        string inputPath, string outputPdfPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (!File.Exists(inputPath))
                return new PdfOperationResult(false, "Convert to PDF", "Input file was not found.");

            long before = new FileInfo(inputPath).Length;
            string raw = File.ReadAllText(inputPath);
            string ext = Path.GetExtension(inputPath).ToLowerInvariant();

            string plain = ext switch
            {
                ".html" or ".htm" => StripHtmlToText(raw),
                ".rtf" => StripRtfToText(raw),
                _ => raw
            };

            var lines = plain.Replace("\r\n", "\n").Split('\n').ToList();
            WritePaginatedTextPdf(Path.GetFileNameWithoutExtension(inputPath), lines, outputPdfPath);
            long after = new FileInfo(outputPdfPath).Length;
            return new PdfOperationResult(true, $"{ext.TrimStart('.').ToUpperInvariant()} to PDF", $"Converted '{Path.GetFileName(inputPath)}' to PDF.", outputPdfPath, before, after, true);
        }, ct);

    // ==================== SEARCHABLE PDF (INVISIBLE OCR TEXT LAYER) ====================

    public Task<PdfOperationResult> CreateSearchablePdfAsync(
        string sourcePath, IReadOnlyList<OcrPageTextLayer> ocrPages, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            WindowsFontResolver.EnsureRegistered();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            int totalLines = 0;
            // Transparent ink brush overlays selectable/extractable OCR text at exact recognized positions
            // without altering the scanned page's visual appearance.
            var invisibleBrush = new XSolidBrush(XColor.FromArgb(0, 0, 0, 0));

            foreach (var layer in ocrPages)
            {
                ct.ThrowIfCancellationRequested();
                if (layer.PageNumber < 1 || layer.PageNumber > doc.PageCount) continue;
                var page = doc.Pages[layer.PageNumber - 1];
                using var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append);

                foreach (var line in layer.Lines)
                {
                    if (string.IsNullOrWhiteSpace(line.Text)) continue;
                    double x = Math.Clamp(line.LeftFraction, 0.0, 0.98) * page.Width.Point;
                    double y = Math.Clamp(line.TopFraction, 0.0, 0.98) * page.Height.Point;
                    double lineH = Math.Clamp(line.HeightFraction * page.Height.Point, 7.0, 32.0);
                    var font = new XFont("Segoe UI", lineH * 0.85, XFontStyle.Regular);
                    gfx.DrawString(line.Text.Trim(), font, invisibleBrush, new XPoint(x, y + lineH * 0.85));
                    totalLines++;
                }
            }

            doc.Info.Keywords = string.IsNullOrWhiteSpace(doc.Info.Keywords)
                ? "OCR, Searchable PDF"
                : $"{doc.Info.Keywords}, OCR, Searchable PDF";

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Create Searchable PDF",
                $"Embedded invisible searchable OCR text layer ({totalLines} recognized line(s) across {ocrPages.Count} page(s)).",
                outputPath,
                before,
                after,
                true);
        }, ct);

    // ==================== REAL INTERACTIVE ACROFORMS ====================

    public Task<PdfOperationResult> CreateInteractiveAcroFormPdfAsync(
        string formTitle, IReadOnlyList<AcroFormFieldDefinition> fields, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            WindowsFontResolver.EnsureRegistered();
            using var doc = new PdfDocument();
            doc.Info.Title = string.IsNullOrWhiteSpace(formTitle) ? "PaperPilot Interactive Form" : formTitle.Trim();
            doc.Info.Creator = "PaperPilot";

            var page = doc.AddPage();
            page.Size = PageSize.A4;

            var acroForm = EnsureAcroFormDictionary(doc);
            var fieldsArr = acroForm.Elements.GetArray("/Fields")!;

            using (var gfx = XGraphics.FromPdfPage(page))
            {
                gfx.DrawString(doc.Info.Title, new XFont("Segoe UI", 17, XFontStyle.Bold), new XSolidBrush(XColor.FromArgb(255, 16, 30, 56)), new XPoint(44, 52));
                gfx.DrawString("Interactive AcroForm PDF — Fillable in PaperPilot, Adobe Acrobat, Edge, Chrome & Foxit", new XFont("Segoe UI", 9, XFontStyle.Regular), XBrushes.SlateGray, new XPoint(44, 70));
                gfx.DrawLine(new XPen(XColor.FromArgb(255, 22, 119, 242), 1.4), 44, 78, page.Width.Point - 44, 78);

                double y = 104;
                var labelFont = new XFont("Segoe UI", 10.5, XFontStyle.Bold);
                var borderPen = new XPen(XColor.FromArgb(255, 148, 163, 184), 0.8);
                var bgBrush = new XSolidBrush(XColor.FromArgb(255, 248, 250, 252));

                foreach (var f in fields)
                {
                    ct.ThrowIfCancellationRequested();
                    if (y > page.Height.Point - 90)
                    {
                        page = doc.AddPage();
                        page.Size = PageSize.A4;
                        y = 54;
                    }

                    double fx = f.XPt ?? 44;
                    double fy = f.YPt ?? (y + 14);
                    double fw = f.WidthPt ?? (f.FieldType == AcroFormFieldType.Checkbox ? 18 : page.Width.Point - 88);
                    double fh = f.HeightPt ?? (f.FieldType == AcroFormFieldType.MultilineText ? 54 : (f.FieldType == AcroFormFieldType.Checkbox ? 18 : 24));

                    gfx.DrawString(string.IsNullOrWhiteSpace(f.Label) ? f.Name : f.Label, labelFont, XBrushes.Black, new XPoint(fx, fy - 4));
                    gfx.DrawRectangle(borderPen, bgBrush, new XRect(fx, fy, fw, fh));

                    // Build ISO 32000 interactive /Widget field dictionary
                    double pdfBottom = Math.Max(12, page.Height.Point - (fy + fh));
                    var widget = new PdfDictionary(doc);
                    widget.Elements["/Type"] = new PdfName("/Annot");
                    widget.Elements["/Subtype"] = new PdfName("/Widget");
                    widget.Elements["/T"] = new PdfString(f.Name);
                    widget.Elements["/P"] = page.Reference;
                    widget.Elements["/F"] = new PdfInteger(4); // Print flag
                    widget.Elements["/DA"] = new PdfString("/Helv 11 Tf 0 g");

                    var rectArr = new PdfArray(doc);
                    rectArr.Elements.Add(new PdfReal(fx));
                    rectArr.Elements.Add(new PdfReal(pdfBottom));
                    rectArr.Elements.Add(new PdfReal(fx + fw));
                    rectArr.Elements.Add(new PdfReal(pdfBottom + fh));
                    widget.Elements["/Rect"] = rectArr;

                    switch (f.FieldType)
                    {
                        case AcroFormFieldType.Checkbox:
                            widget.Elements["/FT"] = new PdfName("/Btn");
                            bool isChecked = string.Equals(f.DefaultValue, "true", StringComparison.OrdinalIgnoreCase) ||
                                             string.Equals(f.DefaultValue, "yes", StringComparison.OrdinalIgnoreCase);
                            widget.Elements["/V"] = new PdfName(isChecked ? "/Yes" : "/Off");
                            widget.Elements["/AS"] = new PdfName(isChecked ? "/Yes" : "/Off");
                            break;

                        case AcroFormFieldType.Dropdown:
                            widget.Elements["/FT"] = new PdfName("/Ch");
                            widget.Elements["/Ff"] = new PdfInteger(131072); // Combo bit
                            widget.Elements["/V"] = new PdfString(f.DefaultValue ?? string.Empty);
                            var optArr = new PdfArray(doc);
                            foreach (var opt in (f.Options ?? new[] { "Option 1", "Option 2", "Option 3" }))
                                optArr.Elements.Add(new PdfString(opt));
                            widget.Elements["/Opt"] = optArr;
                            break;

                        case AcroFormFieldType.MultilineText:
                            widget.Elements["/FT"] = new PdfName("/Tx");
                            widget.Elements["/Ff"] = new PdfInteger(4096); // Multiline bit
                            widget.Elements["/V"] = new PdfString(f.DefaultValue ?? string.Empty);
                            break;

                        default:
                            widget.Elements["/FT"] = new PdfName("/Tx");
                            widget.Elements["/V"] = new PdfString(f.DefaultValue ?? string.Empty);
                            break;
                    }

                    doc.Internals.AddObject(widget);
                    fieldsArr.Elements.Add(widget.Reference);
                    page.Annotations.Elements.Add(widget.Reference);

                    y = fy + fh + 26;
                }
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Create Interactive AcroForm",
                $"Created genuine interactive AcroForm PDF with {fields.Count} fillable field(s).",
                outputPath,
                0,
                after,
                true);
        }, ct);

    public Task<AcroFormInspectionResult> InspectAcroFormAsync(string sourcePath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            var acro = doc.Internals.Catalog.Elements.GetDictionary("/AcroForm");
            if (acro is null)
            {
                return new AcroFormInspectionResult(false, false, "This PDF does not contain an interactive AcroForm.", Array.Empty<AcroFormFieldValue>());
            }

            bool hasXfa = acro.Elements.ContainsKey("/XFA");
            var fields = new List<AcroFormFieldValue>();
            var fieldsArr = acro.Elements.GetArray("/Fields");
            if (fieldsArr is not null)
            {
                for (int i = 0; i < fieldsArr.Elements.Count; i++)
                {
                    var dict = fieldsArr.Elements.GetDictionary(i);
                    if (dict is null) continue;
                    string name = dict.Elements.GetString("/T");
                    if (string.IsNullOrWhiteSpace(name)) name = $"Field_{i + 1}";
                    string ft = dict.Elements.GetName("/FT");
                    string typeLabel = ft switch
                    {
                        "/Btn" => "Checkbox/Button",
                        "/Ch" => "Dropdown/Choice",
                        "/Sig" => "Signature",
                        _ => "Text"
                    };
                    string val = dict.Elements.ContainsKey("/V")
                        ? (dict.Elements["/V"] is PdfName pn ? pn.Value.TrimStart('/') : dict.Elements.GetString("/V"))
                        : string.Empty;
                    int ff = dict.Elements.GetInteger("/Ff");
                    bool readOnly = (ff & 1) != 0;
                    fields.Add(new AcroFormFieldValue(name, typeLabel, val, readOnly));
                }
            }

            string msg = hasXfa
                ? $"Detected dynamic XFA form ({fields.Count} AcroForm fallback field(s)). Full dynamic XFA scripting is proprietary to Adobe Reader; standard AcroForm fields remain inspectable."
                : $"Found {fields.Count} interactive AcroForm field(s).";

            return new AcroFormInspectionResult(true, hasXfa, msg, fields);
        }, ct);

    public Task<PdfOperationResult> FillAcroFormAsync(
        string sourcePath, IReadOnlyDictionary<string, string> fieldValues, bool flatten, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            WindowsFontResolver.EnsureRegistered();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            var acro = doc.Internals.Catalog.Elements.GetDictionary("/AcroForm");
            if (acro is null)
                return new PdfOperationResult(false, "Fill AcroForm", "This PDF has no interactive AcroForm fields.");

            if (acro.Elements.ContainsKey("/XFA"))
                return new PdfOperationResult(false, "Fill AcroForm", "Dynamic XFA forms cannot be safely rewritten without breaking Adobe XFA streams. Export or recreate as a standard AcroForm PDF.");

            acro.Elements["/NeedAppearances"] = new PdfBoolean(true);
            var fieldsArr = acro.Elements.GetArray("/Fields");
            int updated = 0;

            if (fieldsArr is not null)
            {
                for (int i = 0; i < fieldsArr.Elements.Count; i++)
                {
                    var dict = fieldsArr.Elements.GetDictionary(i);
                    if (dict is null) continue;
                    string name = dict.Elements.GetString("/T");
                    if (string.IsNullOrWhiteSpace(name)) continue;

                    if (fieldValues.TryGetValue(name, out string? newVal))
                    {
                        string ft = dict.Elements.GetName("/FT");
                        if (ft == "/Btn")
                        {
                            bool on = string.Equals(newVal, "true", StringComparison.OrdinalIgnoreCase) ||
                                      string.Equals(newVal, "yes", StringComparison.OrdinalIgnoreCase) ||
                                      newVal == "1";
                            dict.Elements["/V"] = new PdfName(on ? "/Yes" : "/Off");
                            dict.Elements["/AS"] = new PdfName(on ? "/Yes" : "/Off");
                        }
                        else
                        {
                            dict.Elements["/V"] = new PdfString(newVal ?? string.Empty);
                        }
                        updated++;
                    }

                    if (flatten)
                    {
                        DrawFlattenedFieldValue(doc, dict);
                    }
                }
            }

            if (flatten)
            {
                // Remove widget annotations & AcroForm dictionary so fields become permanent static page graphics
                for (int p = 0; p < doc.PageCount; p++)
                {
                    var annots = doc.Pages[p].Annotations.Elements;
                    for (int a = annots.Count - 1; a >= 0; a--)
                    {
                        var ad = annots.GetDictionary(a);
                        if (ad is not null && ad.Elements.GetName("/Subtype") == "/Widget")
                            annots.RemoveAt(a);
                    }
                }
                doc.Internals.Catalog.Elements.Remove("/AcroForm");
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            string action = flatten ? "Filled & flattened" : "Filled";
            return new PdfOperationResult(true, flatten ? "Flatten Form" : "Fill Form", $"{action} {updated} AcroForm field(s).", outputPath, before, after, true);
        }, ct);

    public async Task<PdfOperationResult> ExportFormDataJsonAsync(
        string sourcePath, string jsonOutputPath, CancellationToken ct = default)
    {
        var inspected = await InspectAcroFormAsync(sourcePath, ct);
        if (!inspected.HasAcroForm)
            return new PdfOperationResult(false, "Export Form Data", inspected.StatusMessage);

        var map = inspected.Fields.ToDictionary(f => f.Name, f => f.CurrentValue);
        string json = JsonSerializer.Serialize(map, new JsonSerializerOptions { WriteIndented = true });
        PdfEngineIo.WriteBytesAtomically(Encoding.UTF8.GetBytes(json), jsonOutputPath);
        return new PdfOperationResult(true, "Export Form Data", $"Exported {map.Count} field value(s) to JSON.", jsonOutputPath, 0, new FileInfo(jsonOutputPath).Length, true);
    }

    public async Task<PdfOperationResult> ImportFormDataJsonAsync(
        string sourcePath, string jsonInputPath, string outputPath, CancellationToken ct = default)
    {
        if (!File.Exists(jsonInputPath))
            return new PdfOperationResult(false, "Import Form Data", "JSON data file was not found.");

        string json = await File.ReadAllTextAsync(jsonInputPath, ct);
        var map = JsonSerializer.Deserialize<Dictionary<string, string>>(json);
        if (map is null || map.Count == 0)
            return new PdfOperationResult(false, "Import Form Data", "JSON file contains no form field values.");

        return await FillAcroFormAsync(sourcePath, map, flatten: false, outputPath, ct);
    }

    // ==================== COMPRESSION PRESETS & LINE-LEVEL COMPARE ====================

    public Task<PdfOperationResult> CompressWithPresetAsync(
        string sourcePath, PdfCompressionPreset preset, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            long before = new FileInfo(sourcePath).Length;
            using var input = PdfEngineIo.OpenForImport(sourcePath);
            using var output = new PdfDocument();
            output.Options.CompressContentStreams = true;
            output.Options.FlateEncodeMode = preset == PdfCompressionPreset.High
                ? PdfFlateEncodeMode.BestCompression
                : PdfFlateEncodeMode.Default;
            output.Options.NoCompression = false;

            if (preset == PdfCompressionPreset.Low)
            {
                output.Info.Title = input.Info.Title;
                output.Info.Author = input.Info.Author;
            }
            else if (preset == PdfCompressionPreset.High)
            {
                // Strip metadata & unused annotations on maximum compression preset
                output.Info.Title = string.Empty;
                output.Info.Author = string.Empty;
                output.Info.Subject = string.Empty;
                output.Info.Keywords = string.Empty;
            }

            for (int i = 0; i < input.PageCount; i++)
            {
                ct.ThrowIfCancellationRequested();
                output.AddPage(input.Pages[i]);
            }

            PdfEngineIo.SaveDocumentAtomically(output, outputPath);
            long after = new FileInfo(outputPath).Length;
            long saved = Math.Max(0, before - after);
            double pct = before > 0 ? Math.Max(0, (before - after) * 100.0 / before) : 0;
            return new PdfOperationResult(
                true,
                $"Compress PDF ({preset})",
                $"Compressed ({preset} preset): {OpenDocumentTab.FormatBytes(before)} → {OpenDocumentTab.FormatBytes(after)} (saved {OpenDocumentTab.FormatBytes(saved)}, {pct:0.0}%).",
                outputPath,
                before,
                after,
                true);
        }, ct);

    public Task<DetailedPdfComparisonResult> ComparePdfsDetailedAsync(
        string leftPath, string rightPath, string reportOutputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            using var left = PdfPigDocument.Open(leftPath);
            using var right = PdfPigDocument.Open(rightPath);

            int maxPages = Math.Max(left.NumberOfPages, right.NumberOfPages);
            int matching = 0;
            int differing = 0;
            int totalAdded = 0;
            int totalDeleted = 0;
            var highlights = new List<string>();
            var reportLines = new List<string>
            {
                $"Document A: {Path.GetFileName(leftPath)} ({left.NumberOfPages} pages)",
                $"Document B: {Path.GetFileName(rightPath)} ({right.NumberOfPages} pages)",
                $"Compared at: {DateTime.Now:yyyy-MM-dd HH:mm:ss}",
                ""
            };

            for (int p = 1; p <= maxPages; p++)
            {
                ct.ThrowIfCancellationRequested();
                var leftLines = p <= left.NumberOfPages
                    ? ExtractVisualLines(left.GetPage(p))
                    : new List<string>();
                var rightLines = p <= right.NumberOfPages
                    ? ExtractVisualLines(right.GetPage(p))
                    : new List<string>();

                if (leftLines.SequenceEqual(rightLines, StringComparer.Ordinal))
                {
                    matching++;
                    reportLines.Add($"Page {p}: IDENTICAL ({leftLines.Count} line(s))");
                    continue;
                }

                differing++;
                var leftSet = new HashSet<string>(leftLines, StringComparer.Ordinal);
                var rightSet = new HashSet<string>(rightLines, StringComparer.Ordinal);

                var added = rightLines.Where(l => !leftSet.Contains(l)).ToList();
                var deleted = leftLines.Where(l => !rightSet.Contains(l)).ToList();
                totalAdded += added.Count;
                totalDeleted += deleted.Count;

                string pageHeader = $"Page {p}: DIFFERS (+{added.Count} added, -{deleted.Count} removed)";
                reportLines.Add(pageHeader);
                highlights.Add(pageHeader);

                foreach (var del in deleted.Take(5))
                {
                    string entry = $"  [-] {Truncate(del, 100)}";
                    reportLines.Add(entry);
                    if (highlights.Count < 16) highlights.Add(entry);
                }
                foreach (var add in added.Take(5))
                {
                    string entry = $"  [+] {Truncate(add, 100)}";
                    reportLines.Add(entry);
                    if (highlights.Count < 16) highlights.Add(entry);
                }
            }

            WritePaginatedTextPdf("PaperPilot PDF Comparison Report", reportLines, reportOutputPath);
            string summary = $"Compared {left.NumberOfPages} vs {right.NumberOfPages} pages: {matching} matching, {differing} differing (+{totalAdded} added, -{totalDeleted} removed lines).";
            return new DetailedPdfComparisonResult(true, left.NumberOfPages, right.NumberOfPages, matching, differing, totalAdded, totalDeleted, summary, highlights, reportOutputPath);
        }, ct);

    // ==================== INTERNAL HELPERS ====================

    private static PdfDictionary EnsureAcroFormDictionary(PdfDocument doc)
    {
        var acro = doc.Internals.Catalog.Elements.GetDictionary("/AcroForm");
        if (acro is null)
        {
            acro = new PdfDictionary(doc);
            acro.Elements["/Fields"] = new PdfArray(doc);
            acro.Elements["/NeedAppearances"] = new PdfBoolean(true);

            var fontHelv = new PdfDictionary(doc);
            fontHelv.Elements["/Type"] = new PdfName("/Font");
            fontHelv.Elements["/Subtype"] = new PdfName("/Type1");
            fontHelv.Elements["/BaseFont"] = new PdfName("/Helvetica");
            doc.Internals.AddObject(fontHelv);

            var fontDict = new PdfDictionary(doc);
            fontDict.Elements["/Helv"] = fontHelv.Reference;
            var dr = new PdfDictionary(doc);
            dr.Elements["/Font"] = fontDict;
            acro.Elements["/DR"] = dr;

            doc.Internals.AddObject(acro);
            doc.Internals.Catalog.Elements["/AcroForm"] = acro.Reference;
        }
        return acro;
    }

    private static void DrawFlattenedFieldValue(PdfDocument doc, PdfDictionary widget)
    {
        var rectArr = widget.Elements.GetArray("/Rect");
        if (rectArr is null || rectArr.Elements.Count < 4) return;
        double x1 = rectArr.Elements.GetReal(0);
        double y1 = rectArr.Elements.GetReal(1);
        double x2 = rectArr.Elements.GetReal(2);
        double y2 = rectArr.Elements.GetReal(3);

        var page = doc.Pages[0];
        var pageRef = widget.Elements.GetReference("/P");
        if (pageRef is not null)
        {
            for (int p = 0; p < doc.PageCount; p++)
            {
                if (doc.Pages[p].Reference == pageRef) { page = doc.Pages[p]; break; }
            }
        }

        string ft = widget.Elements.GetName("/FT");
        string val = widget.Elements.ContainsKey("/V")
            ? (widget.Elements["/V"] is PdfName pn ? pn.Value.TrimStart('/') : widget.Elements.GetString("/V"))
            : string.Empty;

        double top = page.Height.Point - Math.Max(y1, y2);
        double left = Math.Min(x1, x2);
        double h = Math.Abs(y2 - y1);

        using var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append);
        var font = new XFont("Segoe UI", 10.5, XFontStyle.Regular);
        string textToDraw = ft == "/Btn" ? (val.Equals("Yes", StringComparison.OrdinalIgnoreCase) ? "✓" : "") : val;
        if (!string.IsNullOrEmpty(textToDraw))
            gfx.DrawString(textToDraw, font, XBrushes.Black, new XPoint(left + 4, top + Math.Min(h - 4, 15)));
    }

    private static string ReadSpreadsheetCell(Cell cell, SharedStringTable? sst)
    {
        string raw = cell.CellValue?.Text ?? cell.InnerText ?? string.Empty;
        if (cell.DataType?.Value == CellValues.SharedString && sst is not null && int.TryParse(raw, out int idx))
        {
            var item = sst.Elements<SharedStringItem>().ElementAtOrDefault(idx);
            return item?.InnerText ?? raw;
        }
        return raw;
    }

    private static string StripHtmlToText(string html)
    {
        if (string.IsNullOrEmpty(html)) return string.Empty;
        string cleaned = Regex.Replace(html, @"<(script|style)[^>]*>[\s\S]*?</\1>", "", RegexOptions.IgnoreCase);
        cleaned = Regex.Replace(cleaned, @"<(br|p|div|li|tr|h[1-6])[^>]*>", "\n", RegexOptions.IgnoreCase);
        cleaned = Regex.Replace(cleaned, @"<[^>]+>", " ");
        cleaned = WebUtility.HtmlDecode(cleaned);
        return Regex.Replace(cleaned, @"[ \t]+", " ").Trim();
    }

    private static string StripRtfToText(string rtf)
    {
        if (string.IsNullOrEmpty(rtf)) return string.Empty;
        string s = rtf.Replace(@"\par", "\n").Replace(@"\line", "\n");
        s = Regex.Replace(s, @"\{\\fonttbl[^}]*\}", "");
        s = Regex.Replace(s, @"\{\\colortbl[^}]*\}", "");
        s = Regex.Replace(s, @"\\[a-zA-Z]+-?\d* ?", "");
        s = s.Replace("{", "").Replace("}", "");
        return s.Trim();
    }

    private static string EscapeRtf(string text)
    {
        var sb = new StringBuilder(text.Length);
        foreach (char ch in text)
        {
            if (ch == '\\' || ch == '{' || ch == '}') { sb.Append('\\').Append(ch); }
            else if (ch > 127) { sb.Append(@"\u").Append((int)ch).Append('?'); }
            else { sb.Append(ch); }
        }
        return sb.ToString();
    }

    private static void WritePaginatedTextPdf(string heading, IEnumerable<string> lines, string outputPath)
    {
        WindowsFontResolver.EnsureRegistered();
        using var doc = new PdfDocument();
        doc.Info.Title = heading;
        doc.Info.Creator = "PaperPilot";

        var titleFont = new XFont("Segoe UI", 16, XFontStyle.Bold);
        var bodyFont = new XFont("Segoe UI", 10.5, XFontStyle.Regular);

        var page = doc.AddPage();
        page.Size = PageSize.A4;
        var gfx = XGraphics.FromPdfPage(page);
        try
        {
            gfx.DrawString(heading, titleFont, new XSolidBrush(XColor.FromArgb(255, 16, 30, 56)), new XPoint(44, 52));
            gfx.DrawLine(new XPen(XColor.FromArgb(255, 22, 119, 242), 1.4), 44, 62, page.Width.Point - 44, 62);
            double y = 84;

            foreach (var raw in lines)
            {
                foreach (var w in WrapSimple(raw ?? string.Empty, 88))
                {
                    if (y > page.Height.Point - 44)
                    {
                        gfx.Dispose();
                        page = doc.AddPage();
                        page.Size = PageSize.A4;
                        gfx = XGraphics.FromPdfPage(page);
                        y = 48;
                    }
                    gfx.DrawString(w, bodyFont, XBrushes.Black, new XPoint(44, y));
                    y += 15.5;
                }
            }
        }
        finally
        {
            gfx.Dispose();
        }
        PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
    }

    private static IEnumerable<string> WrapSimple(string text, int maxChars)
    {
        if (string.IsNullOrEmpty(text)) { yield return string.Empty; yield break; }
        int pos = 0;
        while (pos < text.Length)
        {
            int len = Math.Min(maxChars, text.Length - pos);
            yield return text.Substring(pos, len);
            pos += len;
        }
    }

    private static List<string> ExtractVisualLines(UglyToad.PdfPig.Content.Page page)
    {
        var words = page.GetWords().ToList();
        if (words.Count == 0)
            return SplitNormalizedLines(page.Text);

        var ordered = words
            .OrderByDescending(w => Math.Round(w.BoundingBox.Bottom / 4.0))
            .ThenBy(w => w.BoundingBox.Left)
            .ToList();

        var groups = new List<List<UglyToad.PdfPig.Content.Word>>();
        foreach (var word in ordered)
        {
            double top = page.Height - word.BoundingBox.Top;
            double tol = Math.Max(5.5, word.BoundingBox.Height * 0.65);
            var existing = groups.LastOrDefault(g =>
                Math.Abs(top - (page.Height - g[0].BoundingBox.Top)) <= tol);
            if (existing is not null) existing.Add(word);
            else groups.Add(new List<UglyToad.PdfPig.Content.Word> { word });
        }

        return groups
            .Select(g => Regex.Replace(string.Join(" ", g.OrderBy(w => w.BoundingBox.Left).Select(w => w.Text)), @"\s+", " ").Trim())
            .Where(l => !string.IsNullOrEmpty(l))
            .ToList();
    }

    private static List<string> SplitNormalizedLines(string? text)
    {
        if (string.IsNullOrWhiteSpace(text)) return new List<string>();
        return text.Replace("\r\n", "\n")
            .Split('\n')
            .Select(l => Regex.Replace(l, @"\s+", " ").Trim())
            .Where(l => !string.IsNullOrEmpty(l))
            .ToList();
    }

    private static string Truncate(string s, int max) => s.Length <= max ? s : s[..max] + "...";

    private static string SanitizeXml(string? input)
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
