using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.UI.Xaml.Media.Imaging;
using PaperPilot.Windows.Models;
using Windows.Globalization;
using Windows.Graphics.Imaging;
using Windows.Media.Core;
using Windows.Media.Ocr;
using Windows.Media.Playback;
using Windows.Media.SpeechSynthesis;
using Windows.Storage;
using Windows.Storage.Streams;
using Windows.UI;
using WinPdfDocument = Windows.Data.Pdf.PdfDocument;
using WinPdfRenderOptions = Windows.Data.Pdf.PdfPageRenderOptions;

namespace PaperPilot.Windows.Services;

/// <summary>
/// Native Windows 10/11 visual PDF page & thumbnail renderer (Windows.Data.Pdf),
/// multi-format image exporter (PNG, JPG, TIFF), 100% offline structured OCR engine (Windows.Media.Ocr),
/// and offline Windows Speech Synthesis Read Aloud player.
/// </summary>
public sealed class WindowsPdfRendererService
{
    public sealed record RenderedPageResult(BitmapImage Image, double DisplayWidth, double DisplayHeight, double PageWidthPt, double PageHeightPt);

    private MediaPlayer? _speechPlayer;

    public async Task<RenderedPageResult> RenderPageAsync(string filePath, int pageNumber1Based, double zoomFactor)
    {
        var storageFile = await StorageFile.GetFileFromPathAsync(filePath);
        WinPdfDocument pdfDoc = await WinPdfDocument.LoadFromFileAsync(storageFile);

        uint pageIdx = (uint)Math.Clamp(pageNumber1Based - 1, 0, Math.Max(0, (int)pdfDoc.PageCount - 1));
        using var page = pdfDoc.GetPage(pageIdx);

        double pageWidthPt = page.Size.Width;
        double pageHeightPt = page.Size.Height;
        double displayWidth = Math.Max(220, pageWidthPt * zoomFactor);
        double displayHeight = Math.Max(220, pageHeightPt * zoomFactor);
        uint renderWidth = (uint)Math.Clamp((int)Math.Round(displayWidth * 1.5), 480, 3200);

        var options = new WinPdfRenderOptions
        {
            DestinationWidth = renderWidth,
            BackgroundColor = Color.FromArgb(255, 255, 255, 255)
        };

        using var stream = new InMemoryRandomAccessStream();
        await page.RenderToStreamAsync(stream, options);
        stream.Seek(0);

        var bitmap = new BitmapImage();
        await bitmap.SetSourceAsync(stream);
        return new RenderedPageResult(bitmap, displayWidth, displayHeight, pageWidthPt, pageHeightPt);
    }

    public async Task<BitmapImage> RenderThumbnailAsync(string filePath, int pageNumber1Based, uint maxWidth = 140)
    {
        var storageFile = await StorageFile.GetFileFromPathAsync(filePath);
        WinPdfDocument pdfDoc = await WinPdfDocument.LoadFromFileAsync(storageFile);

        uint pageIdx = (uint)Math.Clamp(pageNumber1Based - 1, 0, Math.Max(0, (int)pdfDoc.PageCount - 1));
        using var page = pdfDoc.GetPage(pageIdx);

        var options = new WinPdfRenderOptions
        {
            DestinationWidth = Math.Clamp(maxWidth, 64U, 260U),
            BackgroundColor = Color.FromArgb(255, 255, 255, 255)
        };

        using var stream = new InMemoryRandomAccessStream();
        await page.RenderToStreamAsync(stream, options);
        stream.Seek(0);

        var bitmap = new BitmapImage();
        await bitmap.SetSourceAsync(stream);
        return bitmap;
    }

    public Task<int> ExportAllPagesToPngAsync(string filePath, string outputFolder, CancellationToken ct = default) =>
        ExportAllPagesToImageAsync(filePath, outputFolder, "png", ct);

    public async Task<int> ExportAllPagesToImageAsync(
        string filePath, string outputFolder, string format = "png", CancellationToken ct = default)
    {
        Directory.CreateDirectory(outputFolder);
        var storageFile = await StorageFile.GetFileFromPathAsync(filePath);
        WinPdfDocument pdfDoc = await WinPdfDocument.LoadFromFileAsync(storageFile);
        string baseName = Path.GetFileNameWithoutExtension(filePath);

        string norm = (format ?? "png").Trim().TrimStart('.').ToLowerInvariant();
        Guid encoderId = norm switch
        {
            "jpg" or "jpeg" => BitmapEncoder.JpegEncoderId,
            "tif" or "tiff" => BitmapEncoder.TiffEncoderId,
            _ => BitmapEncoder.PngEncoderId
        };
        string ext = norm switch
        {
            "jpg" or "jpeg" => "jpg",
            "tif" or "tiff" => "tiff",
            _ => "png"
        };

        int exported = 0;
        for (uint i = 0; i < pdfDoc.PageCount; i++)
        {
            ct.ThrowIfCancellationRequested();
            using var page = pdfDoc.GetPage(i);
            uint width = (uint)Math.Clamp((int)Math.Round(page.Size.Width * 2.0), 800, 2400);
            var options = new WinPdfRenderOptions
            {
                DestinationWidth = width,
                BackgroundColor = Color.FromArgb(255, 255, 255, 255)
            };

            string outPath = Path.Combine(outputFolder, $"{baseName}_page_{i + 1:D3}.{ext}");
            using var memStream = new InMemoryRandomAccessStream();
            await page.RenderToStreamAsync(memStream, options);
            memStream.Seek(0);

            if (ext == "png")
            {
                using var outFile = File.Create(outPath);
                using var netStream = memStream.AsStreamForRead();
                await netStream.CopyToAsync(outFile, ct);
            }
            else
            {
                var decoder = await BitmapDecoder.CreateAsync(memStream);
                using var sbmp = await decoder.GetSoftwareBitmapAsync();
                using var encodedStream = new InMemoryRandomAccessStream();
                var encoder = await BitmapEncoder.CreateAsync(encoderId, encodedStream);
                encoder.SetSoftwareBitmap(sbmp);
                await encoder.FlushAsync();
                encodedStream.Seek(0);
                using var outFile = File.Create(outPath);
                using var netStream = encodedStream.AsStreamForRead();
                await netStream.CopyToAsync(outFile, ct);
            }
            exported++;
        }
        return exported;
    }

    public IReadOnlyList<string> GetInstalledOcrLanguages()
    {
        try
        {
            return OcrEngine.AvailableRecognizerLanguages
                .Select(l => $"{l.DisplayName} ({l.LanguageTag})")
                .ToList();
        }
        catch
        {
            return Array.Empty<string>();
        }
    }

    public async Task<string> RunOfflineWindowsOcrAsync(string filePath, int pageNumber1Based, string languageTag = "en-US")
    {
        var engine = CreateOcrEngine(languageTag);
        if (engine is null)
            return "Windows OCR language pack is not installed on this PC. Install a language pack in Windows Settings -> Time & Language -> Language & region.";

        var storageFile = await StorageFile.GetFileFromPathAsync(filePath);
        WinPdfDocument pdfDoc = await WinPdfDocument.LoadFromFileAsync(storageFile);
        uint pageIdx = (uint)Math.Clamp(pageNumber1Based - 1, 0, Math.Max(0, (int)pdfDoc.PageCount - 1));

        var layer = await RecognizeSinglePageAsync(pdfDoc, pageIdx, engine);
        var sb = new StringBuilder();
        foreach (var line in layer.Lines)
            sb.AppendLine(line.Text);
        return sb.ToString().Trim();
    }

    public async Task<IReadOnlyList<OcrPageTextLayer>> RunOcrAllPagesStructuredAsync(
        string filePath, string languageTag = "en-US", Action<int, int>? onPageProgress = null, CancellationToken ct = default)
    {
        var engine = CreateOcrEngine(languageTag)
            ?? throw new InvalidOperationException("No Windows OCR language pack is installed. Install one in Windows Settings -> Time & Language.");

        var storageFile = await StorageFile.GetFileFromPathAsync(filePath);
        WinPdfDocument pdfDoc = await WinPdfDocument.LoadFromFileAsync(storageFile);

        var layers = new List<OcrPageTextLayer>();
        int total = (int)pdfDoc.PageCount;
        for (uint i = 0; i < pdfDoc.PageCount; i++)
        {
            ct.ThrowIfCancellationRequested();
            var layer = await RecognizeSinglePageAsync(pdfDoc, i, engine);
            layers.Add(layer);
            onPageProgress?.Invoke((int)i + 1, total);
        }
        return layers;
    }

    public async Task ReadAloudAsync(string text)
    {
        StopReadAloud();
        if (string.IsNullOrWhiteSpace(text)) return;

        string trimmed = text.Length > 4000 ? text[..4000] : text;
        using var synth = new SpeechSynthesizer();
        var stream = await synth.SynthesizeTextToStreamAsync(trimmed);
        _speechPlayer = new MediaPlayer
        {
            Source = MediaSource.CreateFromStream(stream, stream.ContentType)
        };
        _speechPlayer.Play();
    }

    public void StopReadAloud()
    {
        try
        {
            _speechPlayer?.Pause();
            _speechPlayer?.Dispose();
            _speechPlayer = null;
        }
        catch { }
    }

    private static OcrEngine? CreateOcrEngine(string languageTag)
    {
        try
        {
            var lang = new Language(languageTag);
            if (OcrEngine.IsLanguageSupported(lang))
                return OcrEngine.TryCreateFromLanguage(lang);
        }
        catch { }
        return OcrEngine.TryCreateFromUserProfileLanguages();
    }

    private static async Task<OcrPageTextLayer> RecognizeSinglePageAsync(WinPdfDocument pdfDoc, uint pageIdx, OcrEngine engine)
    {
        using var page = pdfDoc.GetPage(pageIdx);
        uint width = (uint)Math.Clamp((int)Math.Round(page.Size.Width * 2.0), 1000, 2600);
        var options = new WinPdfRenderOptions
        {
            DestinationWidth = width,
            BackgroundColor = Color.FromArgb(255, 255, 255, 255)
        };

        using var stream = new InMemoryRandomAccessStream();
        await page.RenderToStreamAsync(stream, options);
        stream.Seek(0);

        var decoder = await BitmapDecoder.CreateAsync(stream);
        using var softwareBitmap = await decoder.GetSoftwareBitmapAsync(BitmapPixelFormat.Bgra8, BitmapAlphaMode.Premultiplied);
        var ocrResult = await engine.RecognizeAsync(softwareBitmap);

        double imgW = Math.Max(1.0, softwareBitmap.PixelWidth);
        double imgH = Math.Max(1.0, softwareBitmap.PixelHeight);
        var lines = new List<OcrRecognizedLine>();
        foreach (var line in ocrResult.Lines)
        {
            if (line.Words.Count == 0) continue;
            double minL = line.Words.Min(w => w.BoundingRect.Left);
            double minT = line.Words.Min(w => w.BoundingRect.Top);
            double maxR = line.Words.Max(w => w.BoundingRect.Right);
            double maxB = line.Words.Max(w => w.BoundingRect.Bottom);
            lines.Add(new OcrRecognizedLine(
                Text: line.Text,
                LeftFraction: Math.Clamp(minL / imgW, 0.0, 0.99),
                TopFraction: Math.Clamp(minT / imgH, 0.0, 0.99),
                WidthFraction: Math.Clamp((maxR - minL) / imgW, 0.01, 1.0),
                HeightFraction: Math.Clamp((maxB - minT) / imgH, 0.01, 0.25)));
        }

        return new OcrPageTextLayer((int)pageIdx + 1, lines);
    }
}
