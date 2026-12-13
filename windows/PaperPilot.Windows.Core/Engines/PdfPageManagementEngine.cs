using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using PaperPilot.Windows.Models;
using PdfSharpCore;
using PdfSharpCore.Drawing;
using PdfSharpCore.Pdf;
using PdfSharpCore.Pdf.Annotations;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Full PDF page management & structural document tools:
/// delete, insert blank, insert from another PDF, replace, duplicate, reverse, crop, resize,
/// headers/footers/Bates numbering/background, blank PDF creation, bookmarks/outlines,
/// web hyperlinks (/Link /URI), and embedded file attachments (/Names /EmbeddedFiles).
/// </summary>
public sealed class PdfPageManagementEngine
{
    public Task<PdfOperationResult> CreateBlankPdfAsync(
        int pageCount, double widthPt, double heightPt, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            int count = Math.Clamp(pageCount, 1, 200);
            using var doc = new PdfDocument();
            doc.Info.Creator = "PaperPilot";
            doc.Info.Title = "New Document";
            for (int i = 0; i < count; i++)
            {
                ct.ThrowIfCancellationRequested();
                var p = doc.AddPage();
                if (widthPt > 50 && heightPt > 50)
                {
                    p.Width = XUnit.FromPoint(widthPt);
                    p.Height = XUnit.FromPoint(heightPt);
                }
                else
                {
                    p.Size = PageSize.A4;
                }
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(true, "Create Blank PDF", $"Created {count}-page blank PDF.", outputPath, 0, after, true);
        }, ct);

    public Task<PdfOperationResult> DeletePagesAsync(
        string sourcePath, IReadOnlyList<int> pageNumbers1Based, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (pageNumbers1Based is null || pageNumbers1Based.Count == 0)
                return new PdfOperationResult(false, "Delete Pages", "Specify at least one page number to delete.");

            long before = new FileInfo(sourcePath).Length;
            using var input = PdfEngineIo.OpenForImport(sourcePath);
            var toDelete = new HashSet<int>(pageNumbers1Based);
            var keepIndices = Enumerable.Range(1, input.PageCount).Where(p => !toDelete.Contains(p)).ToList();
            if (keepIndices.Count == 0)
                return new PdfOperationResult(false, "Delete Pages", "Cannot delete every page in a PDF — at least 1 page must remain.");

            using var output = new PdfDocument();
            output.Info.Creator = "PaperPilot";
            foreach (int p in keepIndices)
            {
                ct.ThrowIfCancellationRequested();
                output.AddPage(input.Pages[p - 1]);
            }

            PdfEngineIo.SaveDocumentAtomically(output, outputPath);
            long after = new FileInfo(outputPath).Length;
            int deleted = input.PageCount - output.PageCount;
            return new PdfOperationResult(true, "Delete Pages", $"Deleted {deleted} page(s); {output.PageCount} page(s) remaining.", outputPath, before, after, true);
        }, ct);

    public Task<PdfOperationResult> InsertBlankPageAsync(
        string sourcePath, int insertAt1Based, double? widthPt, double? heightPt, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            int idx = Math.Clamp(insertAt1Based - 1, 0, doc.PageCount);
            var refPage = doc.Pages[Math.Clamp(idx, 0, doc.PageCount - 1)];

            var blank = doc.InsertPage(idx);
            blank.Width = widthPt.HasValue && widthPt.Value > 50 ? XUnit.FromPoint(widthPt.Value) : refPage.Width;
            blank.Height = heightPt.HasValue && heightPt.Value > 50 ? XUnit.FromPoint(heightPt.Value) : refPage.Height;

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(true, "Insert Blank Page", $"Inserted blank page at position {idx + 1} (now {doc.PageCount} page(s)).", outputPath, before, after, true);
        }, ct);

    public Task<PdfOperationResult> InsertPagesFromPdfAsync(
        string targetPath, string insertFromPath, int insertAt1Based, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            long before = new FileInfo(targetPath).Length;
            using var target = PdfEngineIo.OpenForImport(targetPath);
            using var extra = PdfEngineIo.OpenForImport(insertFromPath);

            int insertIdx = Math.Clamp(insertAt1Based - 1, 0, target.PageCount);
            using var output = new PdfDocument();
            output.Info.Creator = "PaperPilot";

            for (int i = 0; i < insertIdx; i++)
                output.AddPage(target.Pages[i]);
            for (int j = 0; j < extra.PageCount; j++)
            {
                ct.ThrowIfCancellationRequested();
                output.AddPage(extra.Pages[j]);
            }
            for (int i = insertIdx; i < target.PageCount; i++)
                output.AddPage(target.Pages[i]);

            PdfEngineIo.SaveDocumentAtomically(output, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Insert Pages",
                $"Inserted {extra.PageCount} page(s) from '{Path.GetFileName(insertFromPath)}' at page {insertIdx + 1} (total: {output.PageCount} pages).",
                outputPath,
                before,
                after,
                true);
        }, ct);

    public Task<PdfOperationResult> ReplacePageAsync(
        string targetPath, int pageNumber1Based, string replacementPdfPath, int replacementPage1Based, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            long before = new FileInfo(targetPath).Length;
            using var target = PdfEngineIo.OpenForImport(targetPath);
            using var replacement = PdfEngineIo.OpenForImport(replacementPdfPath);

            int targetIdx = Math.Clamp(pageNumber1Based - 1, 0, target.PageCount - 1);
            int repIdx = Math.Clamp(replacementPage1Based - 1, 0, replacement.PageCount - 1);

            using var output = new PdfDocument();
            output.Info.Creator = "PaperPilot";
            for (int i = 0; i < target.PageCount; i++)
            {
                ct.ThrowIfCancellationRequested();
                output.AddPage(i == targetIdx ? replacement.Pages[repIdx] : target.Pages[i]);
            }

            PdfEngineIo.SaveDocumentAtomically(output, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Replace Page",
                $"Replaced page {targetIdx + 1} with page {repIdx + 1} of '{Path.GetFileName(replacementPdfPath)}'.",
                outputPath,
                before,
                after,
                true);
        }, ct);

    public Task<PdfOperationResult> DuplicatePageAsync(
        string sourcePath, int pageNumber1Based, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            long before = new FileInfo(sourcePath).Length;
            using var input = PdfEngineIo.OpenForImport(sourcePath);
            int targetIdx = Math.Clamp(pageNumber1Based - 1, 0, input.PageCount - 1);

            using var output = new PdfDocument();
            output.Info.Creator = "PaperPilot";
            for (int i = 0; i < input.PageCount; i++)
            {
                output.AddPage(input.Pages[i]);
                if (i == targetIdx)
                    output.AddPage(input.Pages[i]);
            }

            PdfEngineIo.SaveDocumentAtomically(output, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Duplicate Page",
                $"Duplicated page {targetIdx + 1} (now {output.PageCount} page(s)).",
                outputPath,
                before,
                after,
                true);
        }, ct);

    public Task<PdfOperationResult> ReversePagesAsync(
        string sourcePath, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            long before = new FileInfo(sourcePath).Length;
            using var input = PdfEngineIo.OpenForImport(sourcePath);
            using var output = new PdfDocument();
            output.Info.Creator = "PaperPilot";
            for (int i = input.PageCount - 1; i >= 0; i--)
            {
                ct.ThrowIfCancellationRequested();
                output.AddPage(input.Pages[i]);
            }

            PdfEngineIo.SaveDocumentAtomically(output, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(true, "Reverse Pages", $"Reversed order of all {output.PageCount} page(s).", outputPath, before, after, true);
        }, ct);

    public Task<PdfOperationResult> CropOrResizePagesAsync(
        string sourcePath, PageCropResizeRequest request, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            var targetSet = request.PageNumbers1Based is { Count: > 0 }
                ? new HashSet<int>(request.PageNumbers1Based)
                : null;

            int modified = 0;
            for (int i = 0; i < doc.PageCount; i++)
            {
                ct.ThrowIfCancellationRequested();
                if (targetSet is not null && !targetSet.Contains(i + 1)) continue;
                var page = doc.Pages[i];

                if (request.CropLeftPt > 0 || request.CropTopPt > 0 || request.CropRightPt > 0 || request.CropBottomPt > 0)
                {
                    double x1 = Math.Clamp(request.CropLeftPt, 0, page.Width.Point * 0.4);
                    double y1 = Math.Clamp(request.CropBottomPt, 0, page.Height.Point * 0.4);
                    double x2 = Math.Max(x1 + 36, page.Width.Point - Math.Clamp(request.CropRightPt, 0, page.Width.Point * 0.4));
                    double y2 = Math.Max(y1 + 36, page.Height.Point - Math.Clamp(request.CropTopPt, 0, page.Height.Point * 0.4));
                    page.CropBox = new PdfRectangle(new XPoint(x1, y1), new XPoint(x2, y2));
                }

                if (request.TargetWidthPt.HasValue && request.TargetWidthPt.Value > 72 &&
                    request.TargetHeightPt.HasValue && request.TargetHeightPt.Value > 72)
                {
                    page.Width = XUnit.FromPoint(request.TargetWidthPt.Value);
                    page.Height = XUnit.FromPoint(request.TargetHeightPt.Value);
                }

                modified++;
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(true, "Crop / Resize Pages", $"Updated geometry on {modified} page(s).", outputPath, before, after, true);
        }, ct);

    public Task<PdfOperationResult> AddHeaderFooterBatesBackgroundAsync(
        string sourcePath, HeaderFooterBatesRequest request, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            WindowsFontResolver.EnsureRegistered();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            var headerFont = new XFont("Segoe UI", 9.0, XFontStyle.Regular);
            var batesFont = new XFont("Consolas", 9.0, XFontStyle.Bold);
            var mutedBrush = new XSolidBrush(XColor.FromArgb(220, 71, 85, 105));
            var batesBrush = new XSolidBrush(XColor.FromArgb(240, 15, 23, 42));

            int digits = Math.Clamp(request.BatesDigits, 3, 10);
            int seq = Math.Max(1, request.BatesStartNumber);

            for (int i = 0; i < doc.PageCount; i++)
            {
                ct.ThrowIfCancellationRequested();
                var page = doc.Pages[i];

                if (!string.IsNullOrWhiteSpace(request.BackgroundColorHex))
                {
                    using var bgGfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Prepend);
                    var bgBrush = new XSolidBrush(PdfColorHelpers.ParseHexColor(request.BackgroundColorHex, Math.Clamp(request.BackgroundOpacity, 0.04, 0.6)));
                    bgGfx.DrawRectangle(bgBrush, new XRect(0, 0, page.Width.Point, page.Height.Point));
                }

                using var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append);
                if (!string.IsNullOrWhiteSpace(request.HeaderText))
                {
                    string hText = request.HeaderText.Replace("{page}", (i + 1).ToString()).Replace("{total}", doc.PageCount.ToString());
                    gfx.DrawString(hText, headerFont, mutedBrush, new XRect(36, 14, page.Width.Point - 72, 18), XStringFormats.TopCenter);
                }

                if (!string.IsNullOrWhiteSpace(request.FooterText))
                {
                    string fText = request.FooterText.Replace("{page}", (i + 1).ToString()).Replace("{total}", doc.PageCount.ToString());
                    gfx.DrawString(fText, headerFont, mutedBrush, new XRect(36, page.Height.Point - 28, page.Width.Point - 72, 18), XStringFormats.BottomLeft);
                }

                if (request.AddBatesNumbering)
                {
                    string bates = $"{request.BatesPrefix}{seq.ToString().PadLeft(digits, '0')}";
                    gfx.DrawString(bates, batesFont, batesBrush, new XRect(36, page.Height.Point - 28, page.Width.Point - 72, 18), XStringFormats.BottomRight);
                    seq++;
                }
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Headers / Footers / Bates",
                $"Applied page styling across {doc.PageCount} page(s).",
                outputPath,
                before,
                after,
                true);
        }, ct);

    public Task<IReadOnlyList<PdfBookmarkItem>> ReadBookmarksAsync(string sourcePath, CancellationToken ct = default) =>
        Task.Run<IReadOnlyList<PdfBookmarkItem>>(() =>
        {
            ct.ThrowIfCancellationRequested();
            var list = new List<PdfBookmarkItem>();
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            int ResolvePageNumber(PdfPage? destPage, PdfDictionary? outlineDict)
            {
                if (destPage is not null)
                {
                    for (int i = 0; i < doc.PageCount; i++)
                    {
                        if (doc.Pages[i] == destPage ||
                            (destPage.Reference is not null && doc.Pages[i].Reference == destPage.Reference))
                        {
                            return i + 1;
                        }
                    }
                }

                var destArr = outlineDict?.Elements.GetArray("/Dest");
                if (destArr is not null && destArr.Elements.Count > 0)
                {
                    var pageRef = destArr.Elements.GetReference(0);
                    var pageDict = destArr.Elements.GetDictionary(0);
                    for (int i = 0; i < doc.PageCount; i++)
                    {
                        if ((pageRef is not null && doc.Pages[i].Reference == pageRef) ||
                            (pageDict is not null && ReferenceEquals(doc.Pages[i], pageDict)))
                        {
                            return i + 1;
                        }
                    }
                }
                return 1;
            }

            void Walk(PdfOutlineCollection outlines)
            {
                foreach (var o in outlines)
                {
                    int pageNum = ResolvePageNumber(o.DestinationPage, o);
                    list.Add(new PdfBookmarkItem(o.Title ?? "Bookmark", pageNum));
                    if (o.Outlines.Count > 0) Walk(o.Outlines);
                }
            }

            Walk(doc.Outlines);

            // Fallback to low-level /Outlines catalog dictionary traversal for reopened external PDFs
            if (list.Count == 0)
            {
                var visited = new HashSet<PdfDictionary>();
                void WalkLowLevel(PdfDictionary? node)
                {
                    while (node is not null && visited.Add(node))
                    {
                        string title = node.Elements.GetString("/Title");
                        if (!string.IsNullOrWhiteSpace(title))
                        {
                            list.Add(new PdfBookmarkItem(title, ResolvePageNumber(null, node)));
                        }
                        WalkLowLevel(node.Elements.GetDictionary("/First"));
                        node = node.Elements.GetDictionary("/Next");
                    }
                }

                var outlinesRoot = doc.Internals.Catalog.Elements.GetDictionary("/Outlines");
                if (outlinesRoot is not null)
                    WalkLowLevel(outlinesRoot.Elements.GetDictionary("/First"));
            }

            return list;
        }, ct);

    public Task<PdfOperationResult> AddBookmarkAsync(
        string sourcePath, string title, int pageNumber1Based, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (string.IsNullOrWhiteSpace(title))
                return new PdfOperationResult(false, "Add Bookmark", "Enter a bookmark title.");

            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            int idx = Math.Clamp(pageNumber1Based - 1, 0, doc.PageCount - 1);
            doc.Outlines.Add(title.Trim(), doc.Pages[idx], true);

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(true, "Add Bookmark", $"Added bookmark '{title.Trim()}' pointing to page {idx + 1}.", outputPath, before, after, true);
        }, ct);

    public Task<PdfOperationResult> AddHyperlinkAsync(
        string sourcePath, PdfHyperlinkRequest request, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (string.IsNullOrWhiteSpace(request.Url) ||
                (!request.Url.StartsWith("https://", StringComparison.OrdinalIgnoreCase) &&
                 !request.Url.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
                 !request.Url.StartsWith("mailto:", StringComparison.OrdinalIgnoreCase)))
            {
                return new PdfOperationResult(false, "Add Hyperlink", "Enter a valid http://, https://, or mailto: URL.");
            }

            WindowsFontResolver.EnsureRegistered();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            int idx = Math.Clamp(request.PageNumber - 1, 0, doc.PageCount - 1);
            var page = doc.Pages[idx];

            double x = Math.Clamp(request.XPt, 12, page.Width.Point - 60);
            double y = Math.Clamp(request.YPt, 12, page.Height.Point - 28);
            double w = Math.Clamp(request.WidthPt, 48, page.Width.Point - x - 12);
            double h = Math.Clamp(request.HeightPt, 14, 48);

            using (var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append))
            {
                string label = string.IsNullOrWhiteSpace(request.Label) ? request.Url : request.Label.Trim();
                var linkFont = new XFont("Segoe UI", 11.0, XFontStyle.Underline);
                gfx.DrawString(label, linkFont, new XSolidBrush(XColor.FromArgb(255, 22, 119, 242)), new XPoint(x, y + 13));
            }

            double pdfBottom = Math.Max(0, page.Height.Point - (y + h));
            var linkRect = new PdfRectangle(new XPoint(x, pdfBottom), new XPoint(x + w, pdfBottom + h));
            page.AddWebLink(linkRect, request.Url.Trim());

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(true, "Add Hyperlink", $"Added clickable hyperlink to '{request.Url.Trim()}' on page {idx + 1}.", outputPath, before, after, true);
        }, ct);

    public Task<IReadOnlyList<PdfAttachmentItem>> ListAttachmentsAsync(string sourcePath, CancellationToken ct = default) =>
        Task.Run<IReadOnlyList<PdfAttachmentItem>>(() =>
        {
            ct.ThrowIfCancellationRequested();
            var items = new List<PdfAttachmentItem>();
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            var namesArr = GetEmbeddedFilesNamesArray(doc, createIfMissing: false);
            if (namesArr is null) return items;

            for (int i = 0; i + 1 < namesArr.Elements.Count; i += 2)
            {
                string name = namesArr.Elements.GetString(i);
                var fileSpec = namesArr.Elements.GetDictionary(i + 1);
                var efDict = fileSpec?.Elements.GetDictionary("/EF");
                var efStream = efDict?.Elements.GetDictionary("/F");
                long size = efStream?.Stream?.Value?.Length ?? 0;
                items.Add(new PdfAttachmentItem(string.IsNullOrWhiteSpace(name) ? $"Attachment_{i / 2 + 1}" : name, size));
            }
            return items;
        }, ct);

    public Task<PdfOperationResult> EmbedAttachmentAsync(
        string sourcePath, string attachmentFilePath, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            if (!File.Exists(attachmentFilePath))
                return new PdfOperationResult(false, "Embed Attachment", "Attachment file does not exist.");

            long before = new FileInfo(sourcePath).Length;
            byte[] data = File.ReadAllBytes(attachmentFilePath);
            string fileName = Path.GetFileName(attachmentFilePath);

            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            var efStream = new PdfDictionary(doc);
            efStream.Elements["/Type"] = new PdfName("/EmbeddedFile");
            var paramsDict = new PdfDictionary(doc);
            paramsDict.Elements["/Size"] = new PdfInteger(data.Length);
            efStream.Elements["/Params"] = paramsDict;
            efStream.CreateStream(data);
            doc.Internals.AddObject(efStream);

            var efDict = new PdfDictionary(doc);
            efDict.Elements["/F"] = efStream.Reference;

            var fileSpec = new PdfDictionary(doc);
            fileSpec.Elements["/Type"] = new PdfName("/Filespec");
            fileSpec.Elements["/F"] = new PdfString(fileName);
            fileSpec.Elements["/UF"] = new PdfString(fileName);
            fileSpec.Elements["/EF"] = efDict;
            doc.Internals.AddObject(fileSpec);

            var namesArr = GetEmbeddedFilesNamesArray(doc, createIfMissing: true)!;
            namesArr.Elements.Add(new PdfString(fileName));
            namesArr.Elements.Add(fileSpec.Reference);

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Embed Attachment",
                $"Embedded attachment '{fileName}' ({OpenDocumentTab.FormatBytes(data.Length)}) into PDF.",
                outputPath,
                before,
                after,
                true);
        }, ct);

    public Task<PdfOperationResult> ExtractAttachmentAsync(
        string sourcePath, string attachmentName, string outputFilePath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            var namesArr = GetEmbeddedFilesNamesArray(doc, createIfMissing: false);
            if (namesArr is null)
                return new PdfOperationResult(false, "Extract Attachment", "This PDF does not contain embedded attachments.");

            for (int i = 0; i + 1 < namesArr.Elements.Count; i += 2)
            {
                string name = namesArr.Elements.GetString(i);
                if (!string.Equals(name, attachmentName, StringComparison.OrdinalIgnoreCase)) continue;
                var fileSpec = namesArr.Elements.GetDictionary(i + 1);
                var efStream = fileSpec?.Elements.GetDictionary("/EF")?.Elements.GetDictionary("/F");
                var bytes = efStream?.Stream?.UnfilteredValue ?? efStream?.Stream?.Value;
                if (bytes is null)
                    return new PdfOperationResult(false, "Extract Attachment", $"Attachment '{attachmentName}' stream is empty.");

                PdfEngineIo.WriteBytesAtomically(bytes, outputFilePath);
                return new PdfOperationResult(true, "Extract Attachment", $"Extracted '{attachmentName}' ({OpenDocumentTab.FormatBytes(bytes.Length)}).", outputFilePath, 0, bytes.Length, true);
            }

            return new PdfOperationResult(false, "Extract Attachment", $"Attachment '{attachmentName}' was not found.");
        }, ct);

    private static PdfArray? GetEmbeddedFilesNamesArray(PdfDocument doc, bool createIfMissing)
    {
        var catalog = doc.Internals.Catalog;
        var namesDict = catalog.Elements.GetDictionary("/Names");
        if (namesDict is null)
        {
            if (!createIfMissing) return null;
            namesDict = new PdfDictionary(doc);
            doc.Internals.AddObject(namesDict);
            catalog.Elements["/Names"] = namesDict.Reference;
        }

        var efTree = namesDict.Elements.GetDictionary("/EmbeddedFiles");
        if (efTree is null)
        {
            if (!createIfMissing) return null;
            efTree = new PdfDictionary(doc);
            doc.Internals.AddObject(efTree);
            namesDict.Elements["/EmbeddedFiles"] = efTree.Reference;
        }

        var arr = efTree.Elements.GetArray("/Names");
        if (arr is null)
        {
            if (!createIfMissing) return null;
            arr = new PdfArray(doc);
            efTree.Elements["/Names"] = arr;
        }
        return arr;
    }
}
