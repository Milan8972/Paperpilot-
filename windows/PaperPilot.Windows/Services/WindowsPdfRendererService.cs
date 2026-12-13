using System;
using System.IO;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.UI.Xaml.Media.Imaging;
using Windows.Globalization;
using Windows.Graphics.Imaging;
using Windows.Media.Ocr;
using Windows.Storage;
using Windows.Storage.Streams;
using Windows.UI;
using WinPdfDocument = Windows.Data.Pdf.PdfDocument;
using WinPdfRenderOptions = Windows.Data.Pdf.PdfPageRenderOptions;

namespace PaperPilot.Windows.Services;

/// <summary>
/// Native Windows 10/11 visual PDF page renderer (Windows.Data.Pdf), PNG exporter,
/// and 100% offline OCR engine (Windows.Media.Ocr).
/// </summary>
public sealed class WindowsPdfRendererService
{
    public sealed record RenderedPageResult(BitmapImage Image, double DisplayWidth, double DisplayHeight);

    public async Task<RenderedPageResult> RenderPageAsync(string filePath, int pageNumber1Based, double zoomFactor)
    {
        var storageFile = await StorageFile.GetFileFromPathAsync(filePath);
        WinPdfDocument pdfDoc = await WinPdfDocument.LoadFromFileAsync(storageFile);

        uint pageIdx = (uint)Math.Clamp(pageNumber1Based - 1, 0, Math.Max(0, (int)pdfDoc.PageCount - 1));
        using var page = pdfDoc.GetPage(pageIdx);

        double displayWidth = Math.Max(220, page.Size.Width * zoomFactor);
        double displayHeight = Math.Max(220, page.Size.Height * zoomFactor);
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
        return new RenderedPageResult(bitmap, displayWidth, displayHeight);
    }

    public async Task<int> ExportAllPagesToPngAsync(string filePath, string outputFolder, CancellationToken ct = default)
    {
        Directory.CreateDirectory(outputFolder);
        var storageFile = await StorageFile.GetFileFromPathAsync(filePath);
        WinPdfDocument pdfDoc = await WinPdfDocument.LoadFromFileAsync(storageFile);
        string baseName = Path.GetFileNameWithoutExtension(filePath);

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

            string pngPath = Path.Combine(outputFolder, $"{baseName}_page_{i + 1:D3}.png");
            using var memStream = new InMemoryRandomAccessStream();
            await page.RenderToStreamAsync(memStream, options);
            memStream.Seek(0);

            using var outFile = File.Create(pngPath);
            using var netStream = memStream.AsStreamForRead();
            await netStream.CopyToAsync(outFile, ct);
            exported++;
        }
        return exported;
    }

    public async Task<string> RunOfflineWindowsOcrAsync(string filePath, int pageNumber1Based, string languageTag = "en-US")
    {
        OcrEngine? engine = null;
        try
        {
            var lang = new Language(languageTag);
            if (OcrEngine.IsLanguageSupported(lang))
                engine = OcrEngine.TryCreateFromLanguage(lang);
        }
        catch
        {
            // Fall back to user profile language below
        }

        engine ??= OcrEngine.TryCreateFromUserProfileLanguages();
        if (engine is null)
            return "Windows OCR language pack is not installed on this PC. Install an English/Windows OCR language pack in Windows Settings -> Time & Language.";

        var storageFile = await StorageFile.GetFileFromPathAsync(filePath);
        WinPdfDocument pdfDoc = await WinPdfDocument.LoadFromFileAsync(storageFile);
        uint pageIdx = (uint)Math.Clamp(pageNumber1Based - 1, 0, Math.Max(0, (int)pdfDoc.PageCount - 1));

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

        var sb = new StringBuilder();
        foreach (var line in ocrResult.Lines)
        {
            sb.AppendLine(line.Text);
        }
        return sb.ToString().Trim();
    }
}
