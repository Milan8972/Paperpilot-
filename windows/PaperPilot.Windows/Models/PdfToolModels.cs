namespace PaperPilot.Windows.Models;

public enum PdfToolCategory
{
    ReadAndEdit,
    OrganizeAndDesign,
    ConvertAndOcr,
    FormsAndSecurity,
    AiCloudAndBatch
}

public sealed record PdfToolDefinition(
    string Id,
    string Title,
    string Description,
    PdfToolCategory Category,
    string TierLabel
);

public sealed record OpenDocumentTab(
    string FilePath,
    string FileName,
    int PageCount,
    long FileSizeBytes,
    bool IsEncrypted,
    string ExtractedPreviewText
);

public sealed record PdfOperationResult(
    bool Success,
    string OperationName,
    string Message,
    string? OutputPath = null,
    long InputBytes = 0,
    long OutputBytes = 0,
    bool Verified = false
);
