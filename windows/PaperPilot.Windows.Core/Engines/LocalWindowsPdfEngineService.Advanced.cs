using System.Collections.Generic;
using System.Threading;
using System.Threading.Tasks;
using PaperPilot.Windows.Models;

namespace PaperPilot.Windows.Engines;

/// <summary>
/// Partial facade delegating all advanced PDF editor, signature, certificate, annotation,
/// page management, bidirectional conversion, AcroForm, bookmark, hyperlink, and attachment
/// operations to dedicated modular engine classes.
/// </summary>
public sealed partial class LocalWindowsPdfEngineService
{
    private readonly PdfTextContentEditor _textEditor = new();
    private readonly PdfSignatureAndSecurityEngine _signatureSecurity = new();
    private readonly PdfAnnotationsAndImagesEngine _annotationsImages = new();
    private readonly PdfPageManagementEngine _pageManager = new();
    private readonly PdfConversionAndFormsEngine _conversionForms = new();

    // Text Editing
    public Task<PdfPageTextLayout> ExtractPageTextBlocksAsync(string sourcePath, int pageNumber1Based, CancellationToken ct = default) =>
        _textEditor.ExtractPageTextBlocksAsync(sourcePath, pageNumber1Based, ct);

    public Task<PdfOperationResult> ReplaceExistingTextAsync(string sourcePath, TextReplaceRequest request, string outputPath, CancellationToken ct = default) =>
        _textEditor.ReplaceExistingTextAsync(sourcePath, request, outputPath, ct);

    public Task<PdfOperationResult> AddStyledTextAsync(string sourcePath, TextEditRequest request, string outputPath, CancellationToken ct = default) =>
        _textEditor.AddStyledTextAsync(sourcePath, request, outputPath, ct);

    // Images & Rich Annotations
    public Task<PdfOperationResult> InsertImageAsync(string sourcePath, ImageInsertRequest request, string outputPath, CancellationToken ct = default) =>
        _annotationsImages.InsertImageAsync(sourcePath, request, outputPath, ct);

    public Task<PdfOperationResult> AddRichAnnotationAsync(string sourcePath, PdfAnnotationRequest request, string outputPath, CancellationToken ct = default) =>
        _annotationsImages.AddRichAnnotationAsync(sourcePath, request, outputPath, ct);

    // Page Management, Blank PDF, Bookmarks, Hyperlinks, Attachments
    public Task<PdfOperationResult> CreateBlankPdfAsync(int pageCount, double widthPt, double heightPt, string outputPath, CancellationToken ct = default) =>
        _pageManager.CreateBlankPdfAsync(pageCount, widthPt, heightPt, outputPath, ct);

    public Task<PdfOperationResult> DeletePagesAsync(string sourcePath, IReadOnlyList<int> pageNumbers1Based, string outputPath, CancellationToken ct = default) =>
        _pageManager.DeletePagesAsync(sourcePath, pageNumbers1Based, outputPath, ct);

    public Task<PdfOperationResult> InsertBlankPageAsync(string sourcePath, int insertAt1Based, double? widthPt, double? heightPt, string outputPath, CancellationToken ct = default) =>
        _pageManager.InsertBlankPageAsync(sourcePath, insertAt1Based, widthPt, heightPt, outputPath, ct);

    public Task<PdfOperationResult> InsertPagesFromPdfAsync(string targetPath, string insertFromPath, int insertAt1Based, string outputPath, CancellationToken ct = default) =>
        _pageManager.InsertPagesFromPdfAsync(targetPath, insertFromPath, insertAt1Based, outputPath, ct);

    public Task<PdfOperationResult> ReplacePageAsync(string targetPath, int pageNumber1Based, string replacementPdfPath, int replacementPage1Based, string outputPath, CancellationToken ct = default) =>
        _pageManager.ReplacePageAsync(targetPath, pageNumber1Based, replacementPdfPath, replacementPage1Based, outputPath, ct);

    public Task<PdfOperationResult> DuplicatePageAsync(string sourcePath, int pageNumber1Based, string outputPath, CancellationToken ct = default) =>
        _pageManager.DuplicatePageAsync(sourcePath, pageNumber1Based, outputPath, ct);

    public Task<PdfOperationResult> ReversePagesAsync(string sourcePath, string outputPath, CancellationToken ct = default) =>
        _pageManager.ReversePagesAsync(sourcePath, outputPath, ct);

    public Task<PdfOperationResult> CropOrResizePagesAsync(string sourcePath, PageCropResizeRequest request, string outputPath, CancellationToken ct = default) =>
        _pageManager.CropOrResizePagesAsync(sourcePath, request, outputPath, ct);

    public Task<PdfOperationResult> AddHeaderFooterBatesBackgroundAsync(string sourcePath, HeaderFooterBatesRequest request, string outputPath, CancellationToken ct = default) =>
        _pageManager.AddHeaderFooterBatesBackgroundAsync(sourcePath, request, outputPath, ct);

    public Task<IReadOnlyList<PdfBookmarkItem>> ReadBookmarksAsync(string sourcePath, CancellationToken ct = default) =>
        _pageManager.ReadBookmarksAsync(sourcePath, ct);

    public Task<PdfOperationResult> AddBookmarkAsync(string sourcePath, string title, int pageNumber1Based, string outputPath, CancellationToken ct = default) =>
        _pageManager.AddBookmarkAsync(sourcePath, title, pageNumber1Based, outputPath, ct);

    public Task<PdfOperationResult> AddHyperlinkAsync(string sourcePath, PdfHyperlinkRequest request, string outputPath, CancellationToken ct = default) =>
        _pageManager.AddHyperlinkAsync(sourcePath, request, outputPath, ct);

    public Task<IReadOnlyList<PdfAttachmentItem>> ListAttachmentsAsync(string sourcePath, CancellationToken ct = default) =>
        _pageManager.ListAttachmentsAsync(sourcePath, ct);

    public Task<PdfOperationResult> EmbedAttachmentAsync(string sourcePath, string attachmentFilePath, string outputPath, CancellationToken ct = default) =>
        _pageManager.EmbedAttachmentAsync(sourcePath, attachmentFilePath, outputPath, ct);

    public Task<PdfOperationResult> ExtractAttachmentAsync(string sourcePath, string attachmentName, string outputFilePath, CancellationToken ct = default) =>
        _pageManager.ExtractAttachmentAsync(sourcePath, attachmentName, outputFilePath, ct);

    // Conversions, Searchable PDF, AcroForms, Compression Presets, Detailed Compare
    public Task<PdfOperationResult> ConvertPdfToPptxAsync(string sourcePath, string outputPptxPath, CancellationToken ct = default) =>
        _conversionForms.ConvertPdfToPptxAsync(sourcePath, outputPptxPath, ct);

    public Task<PdfOperationResult> ConvertPdfToRtfAsync(string sourcePath, string outputRtfPath, CancellationToken ct = default) =>
        _conversionForms.ConvertPdfToRtfAsync(sourcePath, outputRtfPath, ct);

    public Task<PdfOperationResult> ConvertXlsxToPdfAsync(string xlsxPath, string outputPdfPath, CancellationToken ct = default) =>
        _conversionForms.ConvertXlsxToPdfAsync(xlsxPath, outputPdfPath, ct);

    public Task<PdfOperationResult> ConvertPptxToPdfAsync(string pptxPath, string outputPdfPath, CancellationToken ct = default) =>
        _conversionForms.ConvertPptxToPdfAsync(pptxPath, outputPdfPath, ct);

    public Task<PdfOperationResult> ConvertTextOrRtfOrHtmlToPdfAsync(string inputPath, string outputPdfPath, CancellationToken ct = default) =>
        _conversionForms.ConvertTextOrRtfOrHtmlToPdfAsync(inputPath, outputPdfPath, ct);

    public Task<PdfOperationResult> CreateSearchablePdfAsync(string sourcePath, IReadOnlyList<OcrPageTextLayer> ocrPages, string outputPath, CancellationToken ct = default) =>
        _conversionForms.CreateSearchablePdfAsync(sourcePath, ocrPages, outputPath, ct);

    public Task<PdfOperationResult> CreateInteractiveAcroFormPdfAsync(string formTitle, IReadOnlyList<AcroFormFieldDefinition> fields, string outputPath, CancellationToken ct = default) =>
        _conversionForms.CreateInteractiveAcroFormPdfAsync(formTitle, fields, outputPath, ct);

    public Task<AcroFormInspectionResult> InspectAcroFormAsync(string sourcePath, CancellationToken ct = default) =>
        _conversionForms.InspectAcroFormAsync(sourcePath, ct);

    public Task<PdfOperationResult> FillAcroFormAsync(string sourcePath, IReadOnlyDictionary<string, string> fieldValues, bool flatten, string outputPath, CancellationToken ct = default) =>
        _conversionForms.FillAcroFormAsync(sourcePath, fieldValues, flatten, outputPath, ct);

    public Task<PdfOperationResult> ExportFormDataJsonAsync(string sourcePath, string jsonOutputPath, CancellationToken ct = default) =>
        _conversionForms.ExportFormDataJsonAsync(sourcePath, jsonOutputPath, ct);

    public Task<PdfOperationResult> ImportFormDataJsonAsync(string sourcePath, string jsonInputPath, string outputPath, CancellationToken ct = default) =>
        _conversionForms.ImportFormDataJsonAsync(sourcePath, jsonInputPath, outputPath, ct);

    public Task<PdfOperationResult> CompressWithPresetAsync(string sourcePath, PdfCompressionPreset preset, string outputPath, CancellationToken ct = default) =>
        _conversionForms.CompressWithPresetAsync(sourcePath, preset, outputPath, ct);

    public Task<DetailedPdfComparisonResult> ComparePdfsDetailedAsync(string leftPath, string rightPath, string reportOutputPath, CancellationToken ct = default) =>
        _conversionForms.ComparePdfsDetailedAsync(leftPath, rightPath, reportOutputPath, ct);

    // Visual Signatures, Digital Certificates, Unlock, Metadata
    public Task<PdfOperationResult> PlaceVisualSignatureAsync(string sourcePath, SignaturePlacementRequest request, string outputPath, CancellationToken ct = default) =>
        _signatureSecurity.PlaceVisualSignatureAsync(sourcePath, request, outputPath, ct);

    public Task<PdfOperationResult> SignWithCertificateAsync(string sourcePath, DigitalSignatureRequest request, string outputPath, CancellationToken ct = default) =>
        _signatureSecurity.SignWithCertificateAsync(sourcePath, request, outputPath, ct);

    public Task<DigitalSignatureVerificationResult> VerifyDigitalSignaturesAsync(string sourcePath, CancellationToken ct = default) =>
        _signatureSecurity.VerifyDigitalSignaturesAsync(sourcePath, ct);

    public IReadOnlyList<InstalledCertificateItem> ListInstalledUserCertificates() =>
        _signatureSecurity.ListInstalledUserCertificates();

    public Task<PdfOperationResult> UnlockPdfAsync(string sourcePath, string password, string outputPath, CancellationToken ct = default) =>
        _signatureSecurity.UnlockPdfAsync(sourcePath, password, outputPath, ct);

    public Task<DocumentMetadataModel> ReadMetadataAsync(string sourcePath, CancellationToken ct = default) =>
        _signatureSecurity.ReadMetadataAsync(sourcePath, ct);

    public Task<PdfOperationResult> UpdateMetadataAsync(string sourcePath, DocumentMetadataModel metadata, string outputPath, CancellationToken ct = default) =>
        _signatureSecurity.UpdateMetadataAsync(sourcePath, metadata, outputPath, ct);
}
