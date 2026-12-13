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

    // Edit & Annotate (Legacy + Full Text/Image/Annotation Suite)
    Task<PdfOperationResult> AddTextOverlayAsync(string sourcePath, int page1Based, string text, double xPts, double yPts, double fontSize, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> AddAnnotationAsync(string sourcePath, int page1Based, string annotationKind, string noteText, string outputPath, CancellationToken ct = default);
    Task<PdfPageTextLayout> ExtractPageTextBlocksAsync(string sourcePath, int pageNumber1Based, CancellationToken ct = default);
    Task<PdfOperationResult> ReplaceExistingTextAsync(string sourcePath, TextReplaceRequest request, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> AddStyledTextAsync(string sourcePath, TextEditRequest request, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> InsertImageAsync(string sourcePath, ImageInsertRequest request, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> AddRichAnnotationAsync(string sourcePath, PdfAnnotationRequest request, string outputPath, CancellationToken ct = default);

    // Organize, Merge, Split, Compress & Full Page Management
    Task<PdfOperationResult> OrganizePagesAsync(string sourcePath, IReadOnlyList<int> pageOrder1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> RotatePageAsync(string sourcePath, int pageIndex0Based, int degrees, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> MergeAsync(IReadOnlyList<string> inputPaths, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> SplitRangeAsync(string sourcePath, int startPage1Based, int endPage1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> CompressAsync(string sourcePath, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> CompressWithPresetAsync(string sourcePath, PdfCompressionPreset preset, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> CreateBlankPdfAsync(int pageCount, double widthPt, double heightPt, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> DeletePagesAsync(string sourcePath, IReadOnlyList<int> pageNumbers1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> InsertBlankPageAsync(string sourcePath, int insertAt1Based, double? widthPt, double? heightPt, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> InsertPagesFromPdfAsync(string targetPath, string insertFromPath, int insertAt1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> ReplacePageAsync(string targetPath, int pageNumber1Based, string replacementPdfPath, int replacementPage1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> DuplicatePageAsync(string sourcePath, int pageNumber1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> ReversePagesAsync(string sourcePath, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> CropOrResizePagesAsync(string sourcePath, PageCropResizeRequest request, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> AddHeaderFooterBatesBackgroundAsync(string sourcePath, HeaderFooterBatesRequest request, string outputPath, CancellationToken ct = default);

    // Convert, Scan & Searchable OCR PDF
    Task<PdfOperationResult> ConvertPdfToDocxAsync(string sourcePath, string outputDocxPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertPdfToXlsxAsync(string sourcePath, string outputXlsxPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertPdfToPptxAsync(string sourcePath, string outputPptxPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertPdfToTextAsync(string sourcePath, string outputTxtPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertPdfToRtfAsync(string sourcePath, string outputRtfPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertPdfToHtmlAsync(string sourcePath, string outputHtmlPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertDocxToPdfAsync(string sourceDocxPath, string outputPdfPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertXlsxToPdfAsync(string xlsxPath, string outputPdfPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertPptxToPdfAsync(string pptxPath, string outputPdfPath, CancellationToken ct = default);
    Task<PdfOperationResult> ConvertTextOrRtfOrHtmlToPdfAsync(string inputPath, string outputPdfPath, CancellationToken ct = default);
    Task<PdfOperationResult> ImagesToPdfAsync(IReadOnlyList<string> imagePaths, string outputPdfPath, CancellationToken ct = default);
    Task<PdfOperationResult> CreateSearchablePdfAsync(string sourcePath, IReadOnlyList<OcrPageTextLayer> ocrPages, string outputPath, CancellationToken ct = default);

    // Sign (Visual + Cryptographic X.509 Certificate), Bulk Sign & Real AcroForms
    Task<PdfOperationResult> SignPdfAsync(string sourcePath, int page1Based, string signerName, string? signatureImagePath, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> PlaceVisualSignatureAsync(string sourcePath, SignaturePlacementRequest request, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> SignWithCertificateAsync(string sourcePath, DigitalSignatureRequest request, string outputPath, CancellationToken ct = default);
    Task<DigitalSignatureVerificationResult> VerifyDigitalSignaturesAsync(string sourcePath, CancellationToken ct = default);
    IReadOnlyList<InstalledCertificateItem> ListInstalledUserCertificates();
    Task<IReadOnlyList<PdfOperationResult>> BulkSignPdfsAsync(IReadOnlyList<string> sourcePaths, string signerName, string? signatureImagePath, string outputDirectory, CancellationToken ct = default);
    Task<PdfOperationResult> CreateFillableFormPdfAsync(string title, IReadOnlyList<(string Label, string FieldType, string Value)> fields, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> CreateInteractiveAcroFormPdfAsync(string formTitle, IReadOnlyList<AcroFormFieldDefinition> fields, string outputPath, CancellationToken ct = default);
    Task<AcroFormInspectionResult> InspectAcroFormAsync(string sourcePath, CancellationToken ct = default);
    Task<PdfOperationResult> FillAcroFormAsync(string sourcePath, IReadOnlyDictionary<string, string> fieldValues, bool flatten, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> ExportFormDataJsonAsync(string sourcePath, string jsonOutputPath, CancellationToken ct = default);
    Task<PdfOperationResult> ImportFormDataJsonAsync(string sourcePath, string jsonInputPath, string outputPath, CancellationToken ct = default);

    // Protect, Unlock, Metadata, Redact, Watermark, Compare
    Task<PdfOperationResult> ProtectPdfAsync(string sourcePath, string userPassword, string ownerPassword, bool allowPrint, bool allowCopy, bool allowModify, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> UnlockPdfAsync(string sourcePath, string password, string outputPath, CancellationToken ct = default);
    Task<DocumentMetadataModel> ReadMetadataAsync(string sourcePath, CancellationToken ct = default);
    Task<PdfOperationResult> UpdateMetadataAsync(string sourcePath, DocumentMetadataModel metadata, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> ScrubMetadataAsync(string sourcePath, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> RedactTermsPermanentlyAsync(string sourcePath, IReadOnlyList<string> sensitiveTerms, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> AddWatermarkAndPageNumbersAsync(string sourcePath, string? watermarkText, bool addPageNumbers, string outputPath, CancellationToken ct = default);
    Task<PdfCompareResult> ComparePdfsAsync(string leftPdfPath, string rightPdfPath, string? reportOutputPath = null, CancellationToken ct = default);
    Task<DetailedPdfComparisonResult> ComparePdfsDetailedAsync(string leftPath, string rightPath, string reportOutputPath, CancellationToken ct = default);

    // Bookmarks, Hyperlinks, Attachments, Offline Analyzer, Templates & Batch
    Task<IReadOnlyList<PdfBookmarkItem>> ReadBookmarksAsync(string sourcePath, CancellationToken ct = default);
    Task<PdfOperationResult> AddBookmarkAsync(string sourcePath, string title, int pageNumber1Based, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> AddHyperlinkAsync(string sourcePath, PdfHyperlinkRequest request, string outputPath, CancellationToken ct = default);
    Task<IReadOnlyList<PdfAttachmentItem>> ListAttachmentsAsync(string sourcePath, CancellationToken ct = default);
    Task<PdfOperationResult> EmbedAttachmentAsync(string sourcePath, string attachmentFilePath, string outputPath, CancellationToken ct = default);
    Task<PdfOperationResult> ExtractAttachmentAsync(string sourcePath, string attachmentName, string outputFilePath, CancellationToken ct = default);
    Task<string> RunLocalDocumentAnalysisAsync(string sourcePath, string prompt, CancellationToken ct = default);
    Task<PdfOperationResult> CreateFromTemplateAsync(PdfTemplateDefinition template, string customTitle, string bodyNotes, string outputPath, CancellationToken ct = default);
    Task<IReadOnlyList<PdfOperationResult>> RunBatchOperationAsync(IReadOnlyList<string> sourcePaths, string operation, string outputDirectory, string? parameter = null, CancellationToken ct = default);
}
