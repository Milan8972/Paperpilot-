# PaperPilot Commercial Licensing & Engine Matrix

All core components in PaperPilot use commercially permissive open-source licenses (Apache 2.0, MIT, BSD) or official Google/Microsoft platform SDKs, avoiding AGPL/GPL copyleft restrictions.

## 1. Android Libraries

| Component | Library / Coordinate | License | Role in PaperPilot |
| :--- | :--- | :--- | :--- |
| PDF Manipulation & Forms | `com.tom-roush:pdfbox-android:2.0.27.0` | Apache 2.0 | PDF editing, merge, split, organize, AES-128 encryption, AcroForms, stream redaction, text extraction |
| Native PDF Rendering | `android.graphics.pdf.PdfRenderer` | Android Platform (Apache 2.0) | High-speed hardware-friendly page rendering, thumbnails, dark reading mode |
| Camera Scanning | `androidx.camera:*` (CameraX) | Apache 2.0 | Live document, ID card, book, and business card scanning |
| On-Device OCR | `com.google.mlkit:text-recognition:16.0.1` | Google ML Kit Terms | Offline text recognition, bounding boxes, searchable PDF text layer |
| OOXML Conversion | Pure Kotlin `java.util.zip` + XML | First-party PaperPilot | Standards-compliant `.docx`, `.xlsx`, `.pptx` generation and text extraction |
| Local Persistence | AndroidX Room + DataStore | Apache 2.0 | Local document index, bookmarks, job history, user preferences |
| Opt-In Cloud & AI | Firebase AI Logic, Firestore, Auth, App Check | Apache 2.0 / Firebase Terms | Explicit-consent Gemini AI Workspace & opt-in team collaboration |

## 2. Windows (.NET 8 WPF) Libraries

| Component | NuGet Package | License | Role |
| :--- | :--- | :--- | :--- |
| MVVM Architecture | `CommunityToolkit.Mvvm` 8.3.2 | MIT | Observable view models and relay commands |
| PDF Manipulation | `PdfSharpCore` 1.3.65 | MIT | Merge, split, rotate, page management, metadata scrub |
| PDF Text & Inspection | `UglyToad.PdfPig` 0.1.9 | Apache 2.0 | Fast local PDF inspection, page counting, text extraction |
| Office OOXML | `DocumentFormat.OpenXml` 3.1.1 | MIT | Native Word/Excel/PowerPoint conversion workflows |

## 3. Honest Technical Limitations

PaperPilot transparently surfaces technical constraints rather than faking results:
- **PDF Content-Stream Find & Replace**: Operates on standard WinAnsi/Type1 literal text streams (`Tj`/`TJ`); CID/subset-embedded custom fonts or flattened raster PDFs are reported clearly without corrupting the document.
- **PDF Viewer Permission Flags**: AES-128 password encryption cryptographically protects document opening; print/copy/edit permission flags rely on compliance by the receiving PDF viewer.
- **OOXML Round-Trip Conversions**: `PDF ↔ DOCX/XLSX/PPTX` preserves structured text, pages, tabular rows, and slides cleanly, while noting that intricate multi-column magazine layouts, vector drawings, or embedded macros are simplified.
- **PDF/A-1b Archival Tagging**: Writes valid PDF/A-1b XMP identification metadata and clean structure; complete ICC color profile & font subset embedding depends on source fonts.
- **Electronic Signatures**: Embeds drawn signatures, initials, signer metadata, timestamp, and SHA-256 document digest into the PDF; X.509 hardware PKI certificate signing requires user-supplied PKCS#12 credentials.
