using System.Collections.Generic;
using System.Threading;
using System.Threading.Tasks;
using PaperPilot.Windows.Models;

namespace PaperPilot.Windows.Engines;

public interface IPdfEngineService
{
    Task<OpenDocumentTab> InspectDocumentAsync(string filePath, CancellationToken ct = default);
    Task<string> ExtractPageTextAsync(string filePath, int pageNumber1Based, CancellationToken ct = default);
    Task<IReadOnlyList<int>> SearchTextPagesAsync(string filePath, string query, CancellationToken ct = default);

    // Edit & Annotate
    Task<PdfOperationResult> AddTextOverlayAsync(string sourcePath, int page1Based, string text, double xPts, double yPts, double fontSize, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> AddAnnotationAsync(string sourcePath, int page1Based, string annotationKind, string noteText, string outputPath, CancellationToken ct = default);

    // Organize, Merge, Split, Compress
    Task<PdfOperationResult> OrganizePagesAsync(string sourcePath, IReadOnlyList<int> pageOrder1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> RotatePageAsync(string sourcePath, int pageIndex0Based, int degrees, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> MergeAsync(IReadOnlyList<string> inputPaths, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> SplitRangeAsync(string sourcePath, int startPage1Based, int endPage1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> CompressAsync(string sourcePath, string outputPath, CancellationToken ct = default);

    // Convert & Scan
    Task<PdfOperationResult> ConvertPdfToDocxAsync(string sourcePath, string outputDocxPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertPdfToXlsxAsync(string sourcePath, string outputXlsxPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertPdfToTextAsync(string sourcePath, string outputTxtPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertPdfToHtmlAsync(string sourcePath, string outputHtmlPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertDocxToPdfAsync(string sourceDocxPath, string outputPdfPath, CancellationToken ct = default);
    Task<PdfOperationResult> ImagesToPdfAsync(IReadOnlyList<string> imagePaths, string outputPdfPath, CancellationToken ct = default);

    // Sign, Bulk Sign & Fillable Forms
    Task<PdfOperationResult> SignPdfAsync(string sourcePath, int page1Based, string signerName, string? signatureImagePath, string outputPath, CancellationToken ct = default);
    Task<IReadOnlyList<PdfOperationResult>> BulkSignPdfsAsync(IReadOnlyList<string> sourcePaths, string signerName, string? signatureImagePath, string outputDirectory, CancellationToken ct = default);
    Task<PdfOperationResult> CreateFillableFormPdfAsync(string title, IReadOnlyList<(string Label, string FieldType, string Value)> fields, string outputPath, CancellationToken ct = default);

    // Protect, Redact, Watermark, Compare
    Task<PdfOperationResult> ProtectPdfAsync(string sourcePath, string userPassword, string ownerPassword, bool allowPrint, bool allowCopy, bool allowModify, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> ScrubMetadataAsync(string sourcePath, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> RedactTermsPermanentlyAsync(string sourcePath, IReadOnlyList<string> sensitiveTerms, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> AddWatermarkAndPageNumbersAsync(string sourcePath, string? watermarkText, bool addPageNumbers, string outputPath, CancellationToken ct = default);
    Task<PdfCompareResult> ComparePdfsAsync(string leftPdfPath, string rightPdfPath, string? reportOutputPath = null, CancellationToken ct = default);

    // Offline AI Analyzer, Templates & Batch
    Task<string> RunLocalDocumentAnalysisAsync(string sourcePath, string prompt, CancellationToken ct = default);
    Task<PdfOperationResult> CreateFromTemplateAsync(PdfTemplateDefinition template, string customTitle, string bodyNotes, string outputPath, CancellationToken ct = default);
    Task<IReadOnlyList<PdfOperationResult>> RunBatchOperationAsync(IReadOnlyList<string> sourcePaths, string operation, string outputDirectory, string? parameter = null, CancellationToken ct = default);
}
