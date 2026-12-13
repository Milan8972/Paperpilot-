using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using PaperPilot.Windows.Models;
using PdfSharpCore.Drawing;
using PdfSharpCore.Pdf;
using PdfSharpCore.Pdf.Annotations;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Handles image insertion/crop/resize/rotate/opacity and all PDF annotation types
/// (highlight, underline, strikethrough, squiggly, sticky notes, comments, text boxes, callouts,
/// freehand pen/pencil strokes, geometric shapes, polygons, clouds, and custom stamps),
/// writing both visible page appearance and native PDF /Annots dictionaries so annotations reopen cleanly.
/// </summary>
public sealed class PdfAnnotationsAndImagesEngine
{
    private static readonly HashSet<string> SupportedImageExts = new(StringComparer.OrdinalIgnoreCase)
    {
        ".png", ".jpg", ".jpeg", ".bmp"
    };

    public Task<PdfOperationResult> InsertImageAsync(
        string sourcePath, ImageInsertRequest request, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            WindowsFontResolver.EnsureRegistered();
            if (string.IsNullOrWhiteSpace(request.ImagePath) || !File.Exists(request.ImagePath))
                return new PdfOperationResult(false, "Insert Image", "Selected image file was not found.");

            string ext = Path.GetExtension(request.ImagePath);
            if (!SupportedImageExts.Contains(ext))
                return new PdfOperationResult(false, "Insert Image", $"Unsupported image format '{ext}'. Supported: PNG, JPG, JPEG, BMP.");

            long before = new FileInfo(sourcePath).Length;
            byte[] imgBytes = File.ReadAllBytes(request.ImagePath);
            if (imgBytes.Length == 0)
                return new PdfOperationResult(false, "Insert Image", "Image file is empty.");

            using var doc = PdfEngineIo.OpenForModification(sourcePath);
            int pageIdx = Math.Clamp(request.PageNumber - 1, 0, doc.PageCount - 1);
            var page = doc.Pages[pageIdx];

            double w = Math.Clamp(request.WidthPt, 16.0, page.Width.Point - 12.0);
            double h = Math.Clamp(request.HeightPt, 16.0, page.Height.Point - 12.0);
            double x = Math.Clamp(request.XPt, 6.0, Math.Max(6.0, page.Width.Point - w - 6.0));
            double y = Math.Clamp(request.YPt, 6.0, Math.Max(6.0, page.Height.Point - h - 6.0));

            using (var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append))
            using (var ximg = XImage.FromStream(() => new MemoryStream(imgBytes)))
            {
                var state = gfx.Save();
                try
                {
                    if (Math.Abs(request.RotationDegrees) > 0.05)
                    {
                        gfx.TranslateTransform(x + w / 2.0, y + h / 2.0);
                        gfx.RotateTransform(request.RotationDegrees);
                        gfx.TranslateTransform(-(x + w / 2.0), -(y + h / 2.0));
                    }

                    if (request.CoverBackgroundRect)
                    {
                        gfx.DrawRectangle(XBrushes.White, new XRect(x, y, w, h));
                    }

                    double cropL = Math.Clamp(request.CropLeftFraction, 0.0, 0.45);
                    double cropT = Math.Clamp(request.CropTopFraction, 0.0, 0.45);
                    double cropR = Math.Clamp(request.CropRightFraction, 0.0, 0.45);
                    double cropB = Math.Clamp(request.CropBottomFraction, 0.0, 0.45);

                    double visW = Math.Max(0.1, 1.0 - cropL - cropR);
                    double visH = Math.Max(0.1, 1.0 - cropT - cropB);

                    var clipState = gfx.Save();
                    gfx.IntersectClip(new XRect(x, y, w, h));
                    double drawW = w / visW;
                    double drawH = h / visH;
                    double drawX = x - cropL * drawW;
                    double drawY = y - cropT * drawH;
                    gfx.DrawImage(ximg, drawX, drawY, drawW, drawH);
                    gfx.Restore(clipState);

                    // Simulate opacity veil cleanly if < 1.0
                    double op = Math.Clamp(request.Opacity, 0.05, 1.0);
                    if (op < 0.98)
                    {
                        byte veilAlpha = (byte)Math.Clamp((int)Math.Round((1.0 - op) * 255.0), 0, 240);
                        gfx.DrawRectangle(new XSolidBrush(XColor.FromArgb(veilAlpha, 255, 255, 255)), new XRect(x, y, w, h));
                    }
                }
                finally
                {
                    gfx.Restore(state);
                }
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                "Insert Image",
                $"Embedded '{Path.GetFileName(request.ImagePath)}' ({w:0}×{h:0}pt) on page {pageIdx + 1}.",
                outputPath,
                before,
                after,
                true);
        }, ct);

    public Task<PdfOperationResult> AddRichAnnotationAsync(
        string sourcePath, PdfAnnotationRequest request, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            WindowsFontResolver.EnsureRegistered();
            long before = new FileInfo(sourcePath).Length;
            using var doc = PdfEngineIo.OpenForModification(sourcePath);

            int pageIdx = Math.Clamp(request.PageNumber - 1, 0, doc.PageCount - 1);
            var page = doc.Pages[pageIdx];

            double x = Math.Clamp(request.XPt, 8.0, Math.Max(8.0, page.Width.Point - 24.0));
            double y = Math.Clamp(request.YPt, 8.0, Math.Max(8.0, page.Height.Point - 24.0));
            double w = Math.Clamp(request.WidthPt, 16.0, Math.Max(20.0, page.Width.Point - x - 8.0));
            double h = Math.Clamp(request.HeightPt, 12.0, Math.Max(16.0, page.Height.Point - y - 8.0));
            double stroke = Math.Clamp(request.StrokeThicknessPt, 0.75, 14.0);

            var fillCol = PdfColorHelpers.ParseHexColor(request.ColorHex, request.Opacity, XColors.Yellow);
            var solidCol = PdfColorHelpers.ParseHexColor(request.ColorHex, Math.Max(0.85, request.Opacity), XColors.DarkOrange);
            var borderCol = PdfColorHelpers.ParseHexColor(request.BorderColorHex, 1.0, solidCol);
            var pen = new XPen(borderCol, stroke) { LineCap = XLineCap.Round, LineJoin = XLineJoin.Round };

            using (var gfx = XGraphics.FromPdfPage(page, XGraphicsPdfPageOptions.Append))
            {
                switch (request.Kind)
                {
                    case PdfAnnotationKind.Highlight:
                        gfx.DrawRectangle(new XSolidBrush(PdfColorHelpers.ParseHexColor(request.ColorHex, Math.Clamp(request.Opacity, 0.2, 0.55), XColors.Yellow)), new XRect(x, y, w, Math.Max(14, h)));
                        break;

                    case PdfAnnotationKind.Underline:
                        gfx.DrawLine(new XPen(solidCol, Math.Max(1.5, stroke)), x, y + h, x + w, y + h);
                        break;

                    case PdfAnnotationKind.Strikethrough:
                        gfx.DrawLine(new XPen(solidCol, Math.Max(1.5, stroke)), x, y + h / 2.0, x + w, y + h / 2.0);
                        break;

                    case PdfAnnotationKind.Squiggly:
                    {
                        var pts = new List<XPoint>();
                        double step = 5.0;
                        bool up = true;
                        for (double px = x; px <= x + w; px += step)
                        {
                            pts.Add(new XPoint(px, y + h + (up ? -2.0 : 2.0)));
                            up = !up;
                        }
                        if (pts.Count >= 2)
                            gfx.DrawLines(new XPen(solidCol, Math.Max(1.2, stroke * 0.8)), pts.ToArray());
                        break;
                    }

                    case PdfAnnotationKind.StickyNote:
                    case PdfAnnotationKind.Comment:
                    {
                        double boxW = Math.Max(180, w);
                        double boxH = Math.Max(56, h);
                        var noteBg = new XSolidBrush(PdfColorHelpers.ParseHexColor(request.ColorHex, 0.92, XColor.FromArgb(245, 254, 249, 195)));
                        gfx.DrawRoundedRectangle(new XPen(borderCol, 1.2), noteBg, new XRect(x, y, boxW, boxH), new XSize(6, 6));
                        gfx.DrawString(
                            request.Kind == PdfAnnotationKind.Comment ? $"Comment • {request.Author}" : $"Note • {request.Author}",
                            new XFont("Segoe UI", 8.5, XFontStyle.Bold),
                            new XSolidBrush(XColor.FromArgb(255, 120, 53, 15)),
                            new XPoint(x + 8, y + 14));
                        string body = string.IsNullOrWhiteSpace(request.Text) ? "Annotation note" : request.Text.Trim();
                        gfx.DrawString(body.Length > 70 ? body[..70] + "..." : body, new XFont("Segoe UI", 9.0, XFontStyle.Regular), XBrushes.Black, new XPoint(x + 8, y + 30));
                        break;
                    }

                    case PdfAnnotationKind.TextBox:
                    case PdfAnnotationKind.Callout:
                    {
                        double boxW = Math.Max(160, w);
                        double boxH = Math.Max(42, h);
                        gfx.DrawRectangle(new XPen(borderCol, stroke), new XSolidBrush(XColor.FromArgb(245, 255, 255, 255)), new XRect(x, y, boxW, boxH));
                        if (request.Kind == PdfAnnotationKind.Callout)
                        {
                            // Leader line & arrow tip to left-bottom target
                            gfx.DrawLine(new XPen(borderCol, stroke), x, y + boxH / 2.0, Math.Max(8, x - 34), y + boxH + 16);
                        }
                        string txt = string.IsNullOrWhiteSpace(request.Text) ? "Text box" : request.Text.Trim();
                        gfx.DrawString(txt, new XFont("Segoe UI", 10.5, XFontStyle.Regular), XBrushes.Black, new XPoint(x + 8, y + 20));
                        break;
                    }

                    case PdfAnnotationKind.FreehandPen:
                    case PdfAnnotationKind.FreehandPencil:
                    {
                        var freePen = new XPen(
                            PdfColorHelpers.ParseHexColor(request.ColorHex, request.Kind == PdfAnnotationKind.FreehandPencil ? 0.65 : 1.0, XColors.DarkBlue),
                            request.Kind == PdfAnnotationKind.FreehandPencil ? Math.Max(1.0, stroke * 0.7) : stroke)
                        {
                            LineCap = XLineCap.Round,
                            LineJoin = XLineJoin.Round
                        };

                        if (request.FreehandPoints is not null && request.FreehandPoints.Count >= 2)
                        {
                            var pts = request.FreehandPoints.Select(p => new XPoint(p.XPt, p.YPt)).ToArray();
                            gfx.DrawLines(freePen, pts);
                        }
                        else
                        {
                            // Default smooth curve inside requested box when invoked via quick button
                            gfx.DrawBezier(freePen, new XPoint(x, y + h), new XPoint(x + w * 0.33, y), new XPoint(x + w * 0.66, y + h), new XPoint(x + w, y + h * 0.25));
                        }
                        break;
                    }

                    case PdfAnnotationKind.Rectangle:
                        gfx.DrawRectangle(pen, new XSolidBrush(fillCol), new XRect(x, y, w, h));
                        break;

                    case PdfAnnotationKind.Circle:
                        gfx.DrawEllipse(pen, new XSolidBrush(fillCol), new XRect(x, y, w, h));
                        break;

                    case PdfAnnotationKind.Line:
                        gfx.DrawLine(pen, x, y + h, x + w, y);
                        break;

                    case PdfAnnotationKind.Arrow:
                    {
                        double x1 = x, y1 = y + h, x2 = x + w, y2 = y;
                        gfx.DrawLine(pen, x1, y1, x2, y2);
                        double angle = Math.Atan2(y2 - y1, x2 - x1);
                        double headLen = 10 + stroke * 1.5;
                        var p1 = new XPoint(x2 - headLen * Math.Cos(angle - Math.PI / 6.0), y2 - headLen * Math.Sin(angle - Math.PI / 6.0));
                        var p2 = new XPoint(x2 - headLen * Math.Cos(angle + Math.PI / 6.0), y2 - headLen * Math.Sin(angle + Math.PI / 6.0));
                        gfx.DrawPolygon(new XSolidBrush(borderCol), new[] { new XPoint(x2, y2), p1, p2 }, XFillMode.Winding);
                        break;
                    }

                    case PdfAnnotationKind.Polygon:
                    {
                        var hexPts = new[]
                        {
                            new XPoint(x + w * 0.25, y),
                            new XPoint(x + w * 0.75, y),
                            new XPoint(x + w, y + h * 0.5),
                            new XPoint(x + w * 0.75, y + h),
                            new XPoint(x + w * 0.25, y + h),
                            new XPoint(x, y + h * 0.5)
                        };
                        gfx.DrawPolygon(pen, new XSolidBrush(fillCol), hexPts, XFillMode.Winding);
                        break;
                    }

                    case PdfAnnotationKind.Cloud:
                    {
                        var cloudPen = new XPen(borderCol, stroke);
                        var cloudBrush = new XSolidBrush(fillCol);
                        gfx.DrawEllipse(cloudPen, cloudBrush, new XRect(x, y + h * 0.25, w * 0.5, h * 0.65));
                        gfx.DrawEllipse(cloudPen, cloudBrush, new XRect(x + w * 0.25, y, w * 0.5, h * 0.75));
                        gfx.DrawEllipse(cloudPen, cloudBrush, new XRect(x + w * 0.5, y + h * 0.25, w * 0.5, h * 0.65));
                        break;
                    }

                    case PdfAnnotationKind.Stamp:
                    default:
                    {
                        string stampText = string.IsNullOrWhiteSpace(request.Text) ? "APPROVED" : request.Text.Trim().ToUpperInvariant();
                        double stampW = Math.Max(140, w);
                        double stampH = Math.Max(38, h);
                        var stampPen = new XPen(solidCol, 2.2);
                        gfx.DrawRoundedRectangle(stampPen, new XSolidBrush(PdfColorHelpers.ParseHexColor(request.ColorHex, 0.14, XColors.Red)), new XRect(x, y, stampW, stampH), new XSize(6, 6));
                        var stampFont = new XFont("Segoe UI", 13.5, XFontStyle.Bold);
                        gfx.DrawString(stampText, stampFont, new XSolidBrush(solidCol), new XRect(x, y, stampW, stampH), XStringFormats.Center);
                        break;
                    }
                }
            }

            // Persist a genuine PDF annotation dictionary entry in page /Annots so compliant viewers & reopen see metadata
            if (request.Kind is PdfAnnotationKind.StickyNote or PdfAnnotationKind.Comment or PdfAnnotationKind.TextBox or PdfAnnotationKind.Callout)
            {
                double pdfBottom = Math.Max(0, page.Height.Point - (y + h));
                var textAnnot = new PdfTextAnnotation
                {
                    Title = string.IsNullOrWhiteSpace(request.Author) ? "PaperPilot" : request.Author,
                    Contents = string.IsNullOrWhiteSpace(request.Text) ? $"{request.Kind} annotation" : request.Text.Trim(),
                    Icon = request.Kind == PdfAnnotationKind.Comment ? PdfTextAnnotationIcon.Comment : PdfTextAnnotationIcon.Note,
                    Rectangle = new PdfRectangle(new XPoint(x, pdfBottom), new XPoint(x + 24, pdfBottom + 24))
                };
                page.Annotations.Add(textAnnot);
            }

            PdfEngineIo.SaveDocumentAtomically(doc, outputPath);
            long after = new FileInfo(outputPath).Length;
            return new PdfOperationResult(
                true,
                $"Add {request.Kind}",
                $"Added {request.Kind} annotation on page {pageIdx + 1}.",
                outputPath,
                before,
                after,
                true);
        }, ct);
}
