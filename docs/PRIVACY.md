# PaperPilot Android — Privacy & Security Specification

## 1. Local-First Processing Guarantee

- **18 of 19 tools run 100% locally offline** on the user's Android device: PDF Reader, PDF Editor, Annotate PDF, Organize Pages, Merge PDF, Split PDF, Compress PDF, Convert PDF, Scan to PDF, OCR, Create Fillable Forms, Protect PDF, Redact PDF, Watermark & Page Number, Compare PDF, Local File Manager, Batch Processing, and PDF Templates.
- **No Accounts or Login**: PaperPilot never requires user registration, authentication, email collection, or profiles.
- **No Cloud Storage**: PaperPilot never uploads, mirrors, or syncs documents to any cloud drive.
- **No Advertising or Tracking SDKs**: Zero AdMob, analytics trackers, or monetization SDKs are included.
- **No Signatures**: Zero signature capture, handwritten signature storage, or e-signature metadata exists.

## 2. Explicit Per-Document Consent for Online AI

- Tool 16 (**AI PDF Assistant**) is clearly badged `Online AI`.
- Before sending any extracted text excerpt to Firebase AI Logic (Gemini), PaperPilot presents an explicit per-document consent prompt explaining what text will be transmitted.
- If the device is offline or the user declines remote upload, PaperPilot provides **Local Offline Analysis** (`LocalDocumentAnalyzer`) with zero network traffic.

## 3. Security & Redaction Standards

- **AES-128 Encryption (`Protect PDF`)**: Encrypts PDFs locally with `StandardProtectionPolicy` and optional metadata scrubbing.
- **Verified Permanent Redaction (`Redact PDF`)**:
  1. Removes targeted text tokens directly from PDF content streams (`Tj`/`TJ`) and scrubs Info dictionary + XMP metadata.
  2. Flattens affected pages to raster images if any targeted text survives complex glyph encodings or region redaction is requested.
  3. Re-opens the output PDF via `PDFTextStripper` and verifies `remainingOccurrences == 0`, surfacing an honest verification audit card.
- **Zero Broad Storage Permissions**: Uses Android Storage Access Framework (`OpenDocument`, `CreateDocument`) and Android Photo Picker (`PickVisualMedia`). Camera permission is requested at runtime only when the user opens Scanner live capture.
