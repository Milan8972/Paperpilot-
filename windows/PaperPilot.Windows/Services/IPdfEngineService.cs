using System.IO;
using PdfSharpCore.Pdf;
using PdfSharpCore.Pdf.IO;
using PaperPilot.Windows.Models;
using UglyToad.PdfPig;

namespace PaperPilot.Windows.Services;

public interface IPdfEngineService
{
    Task<OpenDocumentTab> InspectDocumentAsync(string filePath, CancellationToken ct = default);
    Task<PdfOperationResult> MergeAsync(IReadOnlyList<string> inputPaths, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> SplitRangeAsync(string sourcePath, int startPage1Based, int endPage1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> RotatePageAsync(string sourcePath, int pageIndex0Based, int degrees, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> ScrubMetadataAsync(string sourcePath, string outputPath, CancellationToken ct = default);
}

/// <summary>
/// Local-first Windows PDF engine using commercially permissive MIT/Apache-2.0 libraries
/// (PdfSharpCore + UglyToad.PdfPig), following PaperPilot's 8-step safe non-destructive pipeline.
/// </summary>
public sealed class LocalWindowsPdfEngineService : IPdfEngineService
{
    private const long MaxFileSizeBytes = 150L * 1024L * 1024L;

    private static void ValidateInput(string filePath)
    {
        if (!File.Exists(filePath))
            throw new FileNotFoundException("Selected PDF could not be found.", filePath);
        var info = new FileInfo(filePath);
        if (info.Length == 0 || info.Length > MaxFileSizeBytes)
            throw new InvalidOperationException("PDF file is empty or exceeds the 150 MB safe processing limit.");
        using var fs = File.OpenRead(filePath);
        Span<byte> header = stackalloc byte[4];
        if (fs.Read(header) < 4 || header[0] != '%' || header[1] != 'P' || header[2] != 'D' || header[3] != 'F')
            throw new InvalidDataException("Invalid PDF header (%PDF signature missing).");
    }

    public Task<OpenDocumentTab> InspectDocumentAsync(string filePath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidateInput(filePath);
            var info = new FileInfo(filePath);
            using var doc = UglyToad.PdfPig.PdfDocument.Open(filePath);
            var preview = doc.NumberOfPages > 0 ? doc.GetPage(1).Text : string.Empty;
            if (preview.Length > 4000) preview = preview[..4000];
            return new OpenDocumentTab(
                FilePath: filePath,
                FileName: info.Name,
                PageCount: doc.NumberOfPages,
                FileSizeBytes: info.Length,
                IsEncrypted: doc.IsEncrypted,
                ExtractedPreviewText: preview
            );
        }, ct);

    public Task<PdfOperationResult> MergeAsync(IReadOnlyList<string> inputPaths, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            if (inputPaths.Count < 2)
                return new PdfOperationResult(false, "Merge PDF", "Select at least two PDF files to merge.");

            long totalInput = 0;
            using var output = new PdfSharpCore.Pdf.PdfDocument();
            foreach (var path in inputPaths)
            {
                ct.ThrowIfCancellationRequested();
                ValidateInput(path);
                totalInput += new FileInfo(path).Length;
                using var input = PdfReader.Open(path, PdfDocumentOpenMode.Import);
                for (int i = 0; i < input.PageCount; i++)
                {
                    output.AddPage(input.Pages[i]);
                }
            }

            output.Save(outputPath);
            ValidateInput(outputPath);
            return new PdfOperationResult(
                Success: true,
                OperationName: "Merge PDF",
                Message: $"Merged {inputPaths.Count} files ({output.PageCount} total pages).",
                OutputPath: outputPath,
                InputBytes: totalInput,
                OutputBytes: new FileInfo(outputPath).Length,
                Verified: true
            );
        }, ct);

    public Task<PdfOperationResult> SplitRangeAsync(string sourcePath, int startPage1Based, int endPage1Based, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidateInput(sourcePath);
            using var input = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Import);
            int start = Math.Clamp(startPage1Based, 1, input.PageCount);
            int end = Math.Clamp(endPage1Based, start, input.PageCount);
            using var output = new PdfSharpCore.Pdf.PdfDocument();
            for (int p = start - 1; p < end; p++)
            {
                output.AddPage(input.Pages[p]);
            }
            output.Save(outputPath);
            ValidateInput(outputPath);
            return new PdfOperationResult(
                Success: true,
                OperationName: "Split PDF",
                Message: $"Extracted pages {start}-{end} into {Path.GetFileName(outputPath)}.",
                OutputPath: outputPath,
                InputBytes: new FileInfo(sourcePath).Length,
                OutputBytes: new FileInfo(outputPath).Length,
                Verified: true
            );
        }, ct);

    public Task<PdfOperationResult> RotatePageAsync(string sourcePath, int pageIndex0Based, int degrees, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidateInput(sourcePath);
            using var doc = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Modify);
            int idx = Math.Clamp(pageIndex0Based, 0, doc.PageCount - 1);
            doc.Pages[idx].Rotate = (doc.Pages[idx].Rotate + degrees) % 360;
            doc.Save(outputPath);
            ValidateInput(outputPath);
            return new PdfOperationResult(
                Success: true,
                OperationName: "Rotate Page",
                Message: $"Rotated page {idx + 1} by {degrees}°.",
                OutputPath: outputPath,
                InputBytes: new FileInfo(sourcePath).Length,
                OutputBytes: new FileInfo(outputPath).Length,
                Verified: true
            );
        }, ct);

    public Task<PdfOperationResult> ScrubMetadataAsync(string sourcePath, string outputPath, CancellationToken ct = default) =>
        Task.Run(() =>
        {
            ct.ThrowIfCancellationRequested();
            ValidateInput(sourcePath);
            using var doc = PdfReader.Open(sourcePath, PdfDocumentOpenMode.Modify);
            doc.Info.Author = string.Empty;
            doc.Info.Subject = string.Empty;
            doc.Info.Keywords = string.Empty;
            doc.Info.Creator = "PaperPilot";
            doc.Save(outputPath);
            ValidateInput(outputPath);
            return new PdfOperationResult(
                Success: true,
                OperationName: "Scrub Metadata",
                Message: "Removed author, subject, and keywords metadata cleanly.",
                OutputPath: outputPath,
                InputBytes: new FileInfo(sourcePath).Length,
                OutputBytes: new FileInfo(outputPath).Length,
                Verified: true
            );
        }, ct);
}
