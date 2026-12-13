using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using PaperPilot.Windows.Models;
using PdfSharpCore.Drawing;
using PdfSharpCore.Pdf;
using PdfSharpCore.Pdf.Content;
using PdfSharpCore.Pdf.Content.Objects;
using PdfPigDocument = UglyToad.PdfPig.PdfDocument;
using PdfPigWord = UglyToad.PdfPig.Content.Word;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Genuine PDF text extraction (exact bounding boxes + font metrics) and PDF text editing engine.
/// Attempts true PDF content-stream token replacement via PdfSharpCore ContentReader/ContentWriter first;
/// if a font is subsetted or CID-encoded so raw stream strings cannot match literally, performs an explicit
/// styled block replacement and reports the exact mode transparently to the user.
/// </summary>
public sealed class PdfTextContentEditor
{
    public Task<PdfPageTextLayout> ExtractPageTextBlocksAsync(
        string sourcePath, int pageNumber1Based, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (!File.Exists(sourcePath))
                throw new FileNotFoundException("PDF file not found.", sourcePath);

            using var doc = PdfPigDocument.Open(sourcePath);
            int p = Math.Clamp(pageNumber1Based, 1, Math.Max(1, doc.NumberOfPages));
            var page = doc.GetPage(p);
            double pageW = page.Width;
            double pageH = page.Height;

            var words = page.GetWords().ToList();
            if (words.Count == 0)
            {
                return new PdfPageTextLayout(p, pageW, pageH, IsLikelyScanned: true, Array.Empty<PdfTextBlock>());
            }

            // Group words into visual horizontal lines based on baseline/top proximity (top-left coordinates).
            var ordered = words
                .OrderByDescending(w => Math.Round(w.BoundingBox.Bottom / 4.0))
                .ThenBy(w => w.BoundingBox.Left)
                .ToList();

            var lineGroups = new List<List<PdfPigWord>>();
            foreach (var word in ordered)
            {
                double topPt = pageH - word.BoundingBox.Top;
                double lineH = Math.Max(8.0, word.BoundingBox.Height);
                var existing = lineGroups.LastOrDefault(g =>
                {
                    var first = g[0];
                    double refTop = pageH - first.BoundingBox.Top;
                    double tolerance = Math.Max(6.0, lineH * 0.65);
                    return Math.Abs(topPt - refTop) <= tolerance;
                });

                if (existing is not null)
                    existing.Add(word);
                else
                    lineGroups.Add(new List<PdfPigWord> { word });
            }

            var blocks = new List<PdfTextBlock>();
            int idx = 0;
            foreach (var group in lineGroups)
            {
                ct.ThrowIfCancellationRequested();
                var sortedLine = group.OrderBy(w => w.BoundingBox.Left).ToList();
                string lineText = string.Join(" ", sortedLine.Select(w => w.Text)).Trim();
                if (string.IsNullOrEmpty(lineText)) continue;

                double minLeft = sortedLine.Min(w => w.BoundingBox.Left);
                double maxRight = sortedLine.Max(w => w.BoundingBox.Right);
                double maxTopPdf = sortedLine.Max(w => w.BoundingBox.Top);
                double minBottomPdf = sortedLine.Min(w => w.BoundingBox.Bottom);

                double topFromTop = Math.Max(0, pageH - maxTopPdf);
                double heightPt = Math.Max(10.0, maxTopPdf - minBottomPdf);
                double widthPt = Math.Max(16.0, maxRight - minLeft);

                var sampleLetter = sortedLine.SelectMany(w => w.Letters).FirstOrDefault();
                string fontName = sampleLetter?.FontName ?? "Segoe UI";
                double fontSize = sampleLetter is not null && sampleLetter.PointSize > 2
                    ? Math.Round(sampleLetter.PointSize, 1)
                    : Math.Round(Math.Clamp(heightPt * 0.85, 8.0, 48.0), 1);

                blocks.Add(new PdfTextBlock(
                    Id: $"p{p}_b{++idx}",
                    PageNumber: p,
                    Text: lineText,
                    LeftPt: Math.Round(minLeft, 2),
                    TopPt: Math.Round(topFromTop, 2),
                    WidthPt: Math.Round(widthPt, 2),
                    HeightPt: Math.Round(heightPt, 2),
                    PageWidthPt: pageW,
                    PageHeightPt: pageH,
                    FontName: fontName,
                    FontSizePt: fontSize));
            }

            return new PdfPageTextLayout(p, pageW, pageH, IsLikelyScanned: blocks.Count == 0, blocks);
        }, ct);

    public Task<PdfOperationResult> ReplaceExistingTextAsync(
        string sourcePath, TextReplaceRequest request, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (string.IsNullOrWhiteSpace(request.OriginalText) && request.TargetBlock is null)
                return new PdfOperationResult(false, "Edit PDF Text", "Select or specify existing text to edit.");

            WindowsFontResolver.EnsureRegistered();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            int pageIdx = Math.Clamp(request.PageNumber - 1, 0, doc.PageCount - 1);
            var page = doc.Pages[pageIdx];

            string searchTarget = !string.IsNullOrEmpty(request.OriginalText)
                ? request.OriginalText
                : request.TargetBlock?.Text ?? string.Empty;
            string replacement = request.DeleteOnly ? string.Empty : (request.ReplacementText ?? string.Empty);

            bool hasCustomStyleChanges =
                request.IsBold || request.IsItalic || request.IsUnderline || request.IsStrikethrough ||
                !string.IsNullOrWhiteSpace(request.HighlightColorHex) ||
                !string.IsNullOrWhiteSpace(request.BackgroundColorHex) ||
                Math.Abs(request.RotationDegrees) > 0.1 ||
                Math.Abs(request.OffsetDeltaXPt) > 0.5 ||
                Math.Abs(request.OffsetDeltaYPt) > 0.5 ||
                Math.Abs(request.CharacterSpacingPt) > 0.1 ||
                request.Opacity < 0.99 ||
                !string.Equals(request.TextColorHex, "#111827", StringComparison.OrdinalIgnoreCase);

            // Step 1: Attempt true in-stream PDF content modification via ContentReader/ContentWriter
            // when replacing/deleting plain text in-place (preserves exact PDF structure & font resources).
            int streamReplacements = 0;
            bool usedDirectStreamEdit = false;

            if (!hasCustomStyleChanges && !string.IsNullOrEmpty(searchTarget))
            {
                try
                {
                    var sequence = ContentReader.ReadContent(page);
                    streamReplacements = ReplaceTokensInSequence(sequence, searchTarget, replacement);
                    if (streamReplacements > 0)
                    {
                        using var ms = new MemoryStream();
                        var writer = new ContentWriter(ms);
                        foreach (var obj in sequence)
                        {
                            writer.WriteObject(obj);
                        }

                        page.Contents.Elements.Clear();
                        var newContent = page.Contents.AppendContent();
                        newContent.CreateStream(ms.ToArray());
                        usedDirectStreamEdit = true;
                    }
                }
                catch
                {
                    // Some PDFs use compressed/subsetted CID glyph streams where literal ASCII matching is not possible.
                    usedDirectStreamEdit = false;
                }
            }

            // Step 2: If custom formatting/move/rotation was requested OR font encoding was subsetted/CID,
            // remove/cover the original bounding box and render the newly formatted text cleanly.
            string modeNote;
            if (usedDirectStreamEdit)
            {
                modeNote = request.DeleteOnly
                    ? $"Deleted '{searchTarget}' directly in PDF content stream ({streamReplacements} occurrence(s)) on page {pageIdx + 1}."
                    : $"Replaced '{searchTarget}' with '{replacement}' directly in PDF content stream ({streamReplacements} occurrence(s)) on page {pageIdx + 1}.";
            }
            else if (request.TargetBlock is not null)
            {
                var blk = request.TargetBlock;
                // First try clearing matching tokens from the stream too so old text won't remain selectable underneath
                try
                {
                    var seq = ContentReader.ReadContent(page);
                    if (ReplaceTokensInSequence(seq, searchTarget, string.Empty) > 0)
                    {
                        using var ms = new MemoryStream();
                        var writer = new ContentWriter(ms);
                        foreach (var obj in seq) writer.WriteObject(obj);
                        page.Contents.Elements.Clear();
                        var newContent = page.Contents.AppendContent();
                        newContent.CreateStream(ms.ToArray());
                    }
                }
                catch { }

                using var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append);
                var coverRect = new XRect(
                    Math.Max(0, blk.LeftPt - 2),
                    Math.Max(0, blk.TopPt - 2),
                    blk.WidthPt + 6,
                    blk.HeightPt + 4);
                gfx.DrawRectangle(XBrushes.White, coverRect);

                if (!request.DeleteOnly && !string.IsNullOrEmpty(replacement))
                {
                    var drawReq = new TextEditRequest(
                        PageNumber: pageIdx + 1,
                        Text: replacement,
                        XPt: blk.LeftPt + request.OffsetDeltaXPt,
                        YPt: blk.TopPt + request.OffsetDeltaYPt,
                        BoxWidthPt: Math.Max(blk.WidthPt + 40, 220),
                        FontFamily: request.FontFamily,
                        FontSizePt: request.FontSizePt > 4 ? request.FontSizePt : blk.FontSizePt,
                        IsBold: request.IsBold,
                        IsItalic: request.IsItalic,
                        IsUnderline: request.IsUnderline,
                        IsStrikethrough: request.IsStrikethrough,
                        TextColorHex: request.TextColorHex,
                        HighlightColorHex: request.HighlightColorHex,
                        BackgroundColorHex: request.BackgroundColorHex,
                        Alignment: request.Alignment,
                        Opacity: request.Opacity,
                        CharacterSpacingPt: request.CharacterSpacingPt,
                        LineSpacingMultiplier: request.LineSpacingMultiplier,
                        RotationDegrees: request.RotationDegrees);
                    DrawStyledText(gfx, page, drawReq);
                }

                modeNote = request.DeleteOnly
                    ? $"Removed selected text block on page {pageIdx + 1} (subsetted/styled block mode)."
                    : $"Updated selected text block on page {pageIdx + 1} with {request.FontFamily} {request.FontSizePt:0.#}pt (styled layout replacement).";
            }
            else
            {
                return new PdfOperationResult(
                    false,
                    "Edit PDF Text",
                    $"Could not locate literal text '{searchTarget}' in page {pageIdx + 1} content stream (the PDF likely uses a subsetted CID font or scanned image). Click a detected text block on the canvas or run Offline OCR first.");
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(true, "Edit PDF Text", modeNote, outputPath, before, after, true);
        }, ct);

    public Task<PdfOperationResult> AddStyledTextAsync(
        string sourcePath, TextEditRequest request, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (string.IsNullOrWhiteSpace(request.Text))
                return new PdfOperationResult(false, "Add Styled Text", "Text content cannot be empty.");

            WindowsFontResolver.EnsureRegistered();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            int pageIdx = Math.Clamp(request.PageNumber - 1, 0, doc.PageCount - 1);
            var page = doc.Pages[pageIdx];

            using (var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append))
            {
                DrawStyledText(gfx, page, request);
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Add Styled Text",
                $"Added styled text ({request.FontFamily}, {request.FontSizePt:0.#}pt) on page {pageIdx + 1}.",
                outputPath,
                before,
                after,
                true);
        }, ct);

    private static void DrawStyledText(XGraphics gfx, PdfPage page, TextEditRequest req)
    {
        double fontSize = Math.Clamp(req.FontSizePt, 6.0, 96.0);
        var fontStyle = PdfColorHelpers.BuildFontStyle(req.IsBold, req.IsItalic, req.IsUnderline, req.IsStrikethrough);
        var font = new XFont(string.IsNullOrWhiteSpace(req.FontFamily) ? "Segoe UI" : req.FontFamily, fontSize, fontStyle);
        var textColor = PdfColorHelpers.ParseHexColor(req.TextColorHex, req.Opacity, XColors.Black);
        var textBrush = new XSolidBrush(textColor);

        double boxWidth = Math.Clamp(req.BoxWidthPt, 60.0, Math.Max(80.0, page.Width.Point - 24.0));
        double lineStep = fontSize * Math.Clamp(req.LineSpacingMultiplier, 0.85, 3.0);
        var wrappedLines = WrapByPixelWidth(gfx, font, req.Text, boxWidth, req.CharacterSpacingPt);
        double totalHeight = Math.Max(lineStep, wrappedLines.Count * lineStep + 6.0);

        var state = gfx.Save();
        try
        {
            double x = Math.Clamp(req.XPt, 8.0, Math.Max(8.0, page.Width.Point - 24.0));
            double y = Math.Clamp(req.YPt, 8.0, Math.Max(8.0, page.Height.Point - 24.0));

            if (Math.Abs(req.RotationDegrees) > 0.05)
            {
                gfx.TranslateTransform(x + boxWidth / 2.0, y + totalHeight / 2.0);
                gfx.RotateTransform(req.RotationDegrees);
                gfx.TranslateTransform(-(x + boxWidth / 2.0), -(y + totalHeight / 2.0));
            }

            if (!string.IsNullOrWhiteSpace(req.BackgroundColorHex))
            {
                var bgBrush = new XSolidBrush(PdfColorHelpers.ParseHexColor(req.BackgroundColorHex, Math.Min(req.Opacity, 0.92)));
                gfx.DrawRectangle(bgBrush, new XRect(x - 4, y - 3, boxWidth + 8, totalHeight + 4));
            }

            double cursorY = y;
            for (int i = 0; i < wrappedLines.Count; i++)
            {
                string line = wrappedLines[i];
                double lineWidth = MeasureLineWithSpacing(gfx, font, line, req.CharacterSpacingPt);
                double drawX = req.Alignment switch
                {
                    PdfTextAlignment.Center => x + Math.Max(0, (boxWidth - lineWidth) / 2.0),
                    PdfTextAlignment.Right => x + Math.Max(0, boxWidth - lineWidth),
                    _ => x
                };

                if (!string.IsNullOrWhiteSpace(req.HighlightColorHex) && !string.IsNullOrWhiteSpace(line))
                {
                    var hlBrush = new XSolidBrush(PdfColorHelpers.ParseHexColor(req.HighlightColorHex, 0.42));
                    gfx.DrawRectangle(hlBrush, new XRect(drawX - 1, cursorY, Math.Min(boxWidth, lineWidth + 2), fontSize * 1.15));
                }

                double baselineY = cursorY + fontSize;
                if (req.Alignment == PdfTextAlignment.Justify && i < wrappedLines.Count - 1 && line.Contains(' '))
                {
                    DrawJustifiedLine(gfx, font, textBrush, line, x, baselineY, boxWidth, req.CharacterSpacingPt);
                }
                else if (Math.Abs(req.CharacterSpacingPt) > 0.05)
                {
                    DrawSpacedLine(gfx, font, textBrush, line, drawX, baselineY, req.CharacterSpacingPt);
                }
                else
                {
                    gfx.DrawString(line, font, textBrush, new XPoint(drawX, baselineY));
                }

                cursorY += lineStep;
            }
        }
        finally
        {
            gfx.Restore(state);
        }
    }

    private static List<string> WrapByPixelWidth(XGraphics gfx, XFont font, string text, double maxWidth, double charSpacing)
    {
        var lines = new List<string>();
        foreach (var rawPara in text.Replace("\r\n", "\n").Split('\n'))
        {
            if (string.IsNullOrEmpty(rawPara))
            {
                lines.Add(string.Empty);
                continue;
            }
            var words = rawPara.Split(' ');
            var current = new StringBuilder();
            foreach (var word in words)
            {
                string candidate = current.Length == 0 ? word : $"{current} {word}";
                if (current.Length > 0 && MeasureLineWithSpacing(gfx, font, candidate, charSpacing) > maxWidth)
                {
                    lines.Add(current.ToString());
                    current.Clear();
                    current.Append(word);
                }
                else
                {
                    if (current.Length > 0) current.Append(' ');
                    current.Append(word);
                }
            }
            if (current.Length > 0) lines.Add(current.ToString());
        }
        return lines;
    }

    private static double MeasureLineWithSpacing(XGraphics gfx, XFont font, string line, double charSpacing)
    {
        if (string.IsNullOrEmpty(line)) return 0;
        double baseWidth = gfx.MeasureString(line, font).Width;
        return Math.Abs(charSpacing) <= 0.05 ? baseWidth : baseWidth + Math.Max(0, line.Length - 1) * charSpacing;
    }

    private static void DrawSpacedLine(XGraphics gfx, XFont font, XBrush brush, string line, double x, double baselineY, double charSpacing)
    {
        double curX = x;
        foreach (char ch in line)
        {
            string s = ch.ToString();
            gfx.DrawString(s, font, brush, new XPoint(curX, baselineY));
            curX += gfx.MeasureString(s, font).Width + charSpacing;
        }
    }

    private static void DrawJustifiedLine(XGraphics gfx, XFont font, XBrush brush, string line, double x, double baselineY, double boxWidth, double charSpacing)
    {
        var words = line.Split(' ', StringSplitOptions.RemoveEmptyEntries);
        if (words.Length <= 1)
        {
            gfx.DrawString(line, font, brush, new XPoint(x, baselineY));
            return;
        }
        double wordsWidth = words.Sum(w => MeasureLineWithSpacing(gfx, font, w, charSpacing));
        double gap = Math.Max(3.0, (boxWidth - wordsWidth) / (words.Length - 1));
        double curX = x;
        foreach (var word in words)
        {
            if (Math.Abs(charSpacing) > 0.05)
                DrawSpacedLine(gfx, font, brush, word, curX, baselineY, charSpacing);
            else
                gfx.DrawString(word, font, brush, new XPoint(curX, baselineY));
            curX += MeasureLineWithSpacing(gfx, font, word, charSpacing) + gap;
        }
    }

    private static int ReplaceTokensInSequence(CSequence sequence, string searchTarget, string replacement)
    {
        int count = 0;
        foreach (var obj in sequence)
        {
            if (obj is COperator op)
            {
                string opName = op.OpCode.Name;
                if (opName is "Tj" or "'" or "\"")
                {
                    foreach (var operand in op.Operands)
                    {
                        if (operand is CString cstr && cstr.Value.Contains(searchTarget, StringComparison.Ordinal))
                        {
                            cstr.Value = cstr.Value.Replace(searchTarget, replacement, StringComparison.Ordinal);
                            count++;
                        }
                    }
                }
                else if (opName == "TJ")
                {
                    foreach (var operand in op.Operands)
                    {
                        if (operand is CArray arr)
                        {
                            // Concatenate string fragments inside TJ array to catch kerning-split words
                            var combined = new StringBuilder();
                            var stringItems = new List<CString>();
                            foreach (var el in arr)
                            {
                                if (el is CString cs)
                                {
                                    combined.Append(cs.Value);
                                    stringItems.Add(cs);
                                }
                            }
                            string full = combined.ToString();
                            if (full.Contains(searchTarget, StringComparison.Ordinal) && stringItems.Count > 0)
                            {
                                string updated = full.Replace(searchTarget, replacement, StringComparison.Ordinal);
                                stringItems[0].Value = updated;
                                for (int k = 1; k < stringItems.Count; k++)
                                    stringItems[k].Value = string.Empty;
                                count++;
                            }
                        }
                    }
                }
            }
            else if (obj is CSequence nested)
            {
                count += ReplaceTokensInSequence(nested, searchTarget, replacement);
            }
        }
        return count;
    }
}
