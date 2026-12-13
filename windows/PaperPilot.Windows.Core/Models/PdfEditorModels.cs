using System;
using System.Collections.Generic;
using System.IO;

namespace PaperPilot.Windows.Models;

public enum PdfTextAlignment
{
    Left,
    Center,
    Right,
    Justify
}

public sealed record PdfTextBlock(
    string Id,
    int PageNumber,
    string Text,
    double LeftPt,
    double TopPt,
    double WidthPt,
    double HeightPt,
    double PageWidthPt,
    double PageHeightPt,
    string FontName,
    double FontSizePt);

public sealed record PdfPageTextLayout(
    int PageNumber,
    double PageWidthPt,
    double PageHeightPt,
    bool IsLikelyScanned,
    IReadOnlyList<PdfTextBlock> Blocks);

public sealed record TextEditRequest(
    int PageNumber,
    string Text,
    double XPt,
    double YPt,
    double BoxWidthPt = 420,
    string FontFamily = "Segoe UI",
    double FontSizePt = 13,
    bool IsBold = false,
    bool IsItalic = false,
    bool IsUnderline = false,
    bool IsStrikethrough = false,
    string TextColorHex = "#111827",
    string? HighlightColorHex = null,
    string? BackgroundColorHex = null,
    PdfTextAlignment Alignment = PdfTextAlignment.Left,
    double Opacity = 1.0,
    double CharacterSpacingPt = 0.0,
    double LineSpacingMultiplier = 1.25,
    double RotationDegrees = 0.0);

public sealed record TextReplaceRequest(
    int PageNumber,
    string OriginalText,
    string ReplacementText,
    PdfTextBlock? TargetBlock = null,
    string FontFamily = "Segoe UI",
    double FontSizePt = 12,
    bool IsBold = false,
    bool IsItalic = false,
    bool IsUnderline = false,
    bool IsStrikethrough = false,
    string TextColorHex = "#111827",
    string? HighlightColorHex = null,
    string? BackgroundColorHex = null,
    PdfTextAlignment Alignment = PdfTextAlignment.Left,
    double Opacity = 1.0,
    double CharacterSpacingPt = 0.0,
    double LineSpacingMultiplier = 1.2,
    double RotationDegrees = 0.0,
    double OffsetDeltaXPt = 0.0,
    double OffsetDeltaYPt = 0.0,
    bool DeleteOnly = false);

public sealed record ImageInsertRequest(
    int PageNumber,
    string ImagePath,
    double XPt,
    double YPt,
    double WidthPt,
    double HeightPt,
    double RotationDegrees = 0.0,
    double Opacity = 1.0,
    double CropLeftFraction = 0.0,
    double CropTopFraction = 0.0,
    double CropRightFraction = 0.0,
    double CropBottomFraction = 0.0,
    bool CoverBackgroundRect = false);

public enum PdfAnnotationKind
{
    Highlight,
    Underline,
    Strikethrough,
    Squiggly,
    StickyNote,
    Comment,
    TextBox,
    Callout,
    FreehandPen,
    FreehandPencil,
    Rectangle,
    Circle,
    Arrow,
    Line,
    Polygon,
    Cloud,
    Stamp
}

public sealed record FreehandStrokePoint(double XPt, double YPt);

public sealed record PdfAnnotationRequest(
    int PageNumber,
    PdfAnnotationKind Kind,
    string Text = "",
    double XPt = 64,
    double YPt = 120,
    double WidthPt = 200,
    double HeightPt = 36,
    string ColorHex = "#F59E0B",
    string BorderColorHex = "#1D4ED8",
    double Opacity = 0.45,
    double StrokeThicknessPt = 2.0,
    string Author = "PaperPilot User",
    IReadOnlyList<FreehandStrokePoint>? FreehandPoints = null);

public sealed record SavedSignatureRecord(
    string Id,
    string Name,
    string Kind,
    string? ImagePath,
    string? TypedText,
    string FontFamily,
    string ColorHex,
    DateTimeOffset CreatedAt);

public sealed record SignaturePlacementRequest(
    int PageNumber,
    string SignerName,
    string? ImagePath,
    double XPt,
    double YPt,
    double WidthPt = 180,
    double HeightPt = 64,
    double RotationDegrees = 0.0,
    double Opacity = 1.0,
    string FontFamily = "Segoe Script",
    string ColorHex = "#0F172A",
    bool IncludeDateStamp = true,
    double CropLeftFraction = 0.0,
    double CropTopFraction = 0.0,
    double CropRightFraction = 0.0,
    double CropBottomFraction = 0.0);

public sealed record InstalledCertificateItem(
    string Thumbprint,
    string SubjectName,
    string IssuerName,
    DateTimeOffset NotBefore,
    DateTimeOffset NotAfter,
    bool HasPrivateKey)
{
    public string DisplayLabel => $"{SubjectName} (Expires {NotAfter:yyyy-MM-dd})";
}

public sealed record DigitalSignatureRequest(
    int PageNumber,
    string? PfxPath,
    string? PfxPassword,
    string? WindowsStoreThumbprint,
    string Reason = "Document Approved",
    string Location = "Local Windows Device",
    bool IncludeVisibleAppearance = true,
    double XPt = 48,
    double YPt = 680,
    double WidthPt = 240,
    double HeightPt = 72);

public sealed record DigitalSignatureVerificationResult(
    bool HasCryptographicSignature,
    bool IsSignatureValid,
    bool IsDocumentUnmodified,
    string SignerSubject,
    string Issuer,
    string CertificateThumbprint,
    DateTimeOffset? SignedAtUtc,
    string Reason,
    string Location,
    string StatusSummary);

public enum AcroFormFieldType
{
    Text,
    MultilineText,
    Checkbox,
    Dropdown
}

public sealed record AcroFormFieldDefinition(
    string Name,
    string Label,
    AcroFormFieldType FieldType,
    string DefaultValue = "",
    IReadOnlyList<string>? Options = null,
    int PageNumber = 1,
    double? XPt = null,
    double? YPt = null,
    double? WidthPt = null,
    double? HeightPt = null);

public sealed record AcroFormFieldValue(
    string Name,
    string FieldType,
    string CurrentValue,
    bool IsReadOnly);

public sealed record AcroFormInspectionResult(
    bool HasAcroForm,
    bool HasXfaForm,
    string StatusMessage,
    IReadOnlyList<AcroFormFieldValue> Fields);

public sealed record PageCropResizeRequest(
    IReadOnlyList<int>? PageNumbers1Based,
    double CropLeftPt = 0,
    double CropTopPt = 0,
    double CropRightPt = 0,
    double CropBottomPt = 0,
    double? TargetWidthPt = null,
    double? TargetHeightPt = null);

public sealed record HeaderFooterBatesRequest(
    string? HeaderText = null,
    string? FooterText = null,
    bool AddBatesNumbering = false,
    string BatesPrefix = "DOC-",
    int BatesStartNumber = 1,
    int BatesDigits = 6,
    string? BackgroundColorHex = null,
    double BackgroundOpacity = 0.12);

public enum PdfCompressionPreset
{
    Low,
    Medium,
    High
}

public sealed record DocumentMetadataModel(
    string Title,
    string Author,
    string Subject,
    string Keywords,
    string Creator,
    string Producer);

public sealed record PdfBookmarkItem(
    string Title,
    int PageNumber);

public sealed record PdfAttachmentItem(
    string FileName,
    long SizeBytes)
{
    public string SizeDisplay => OpenDocumentTab.FormatBytes(SizeBytes);
}

public sealed record PdfHyperlinkRequest(
    int PageNumber,
    string Url,
    string Label,
    double XPt,
    double YPt,
    double WidthPt = 180,
    double HeightPt = 20);

public sealed record OcrRecognizedLine(
    string Text,
    double LeftFraction,
    double TopFraction,
    double WidthFraction,
    double HeightFraction);

public sealed record OcrPageTextLayer(
    int PageNumber,
    IReadOnlyList<OcrRecognizedLine> Lines);

public sealed record DetailedPdfComparisonResult(
    bool Success,
    int LeftPageCount,
    int RightPageCount,
    int MatchingPages,
    int DifferingPages,
    int AddedLineCount,
    int DeletedLineCount,
    string Summary,
    IReadOnlyList<string> DiffHighlights,
    string? ReportOutputPath);

public enum BatchOperationKind
{
    CompressLow,
    CompressMedium,
    CompressHigh,
    Merge,
    Rotate90,
    Watermark,
    ScrubMetadata,
    BatesNumbering,
    ConvertToDocx,
    ConvertToXlsx,
    ConvertToPptx,
    ConvertToTxt,
    ConvertToRtf,
    ConvertToHtml,
    ProtectWithPassword
}

public enum BatchJobStatus
{
    Pending,
    Running,
    Succeeded,
    Failed,
    Canceled
}

public sealed record BatchJobItem(
    string Id,
    string SourcePath,
    string FileName,
    BatchJobStatus Status,
    string Message,
    string? OutputPath)
{
    public string StatusDisplay => Status.ToString();
}

public sealed record NavigationRegistryEntry(
    string ControlId,
    string Label,
    string Glyph,
    string SectionOrToolId,
    string Category,
    bool RequiresActiveDocument,
    string Description);
