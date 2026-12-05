# PaperPilot — Complete Tool & Platform Verification Checklist

**Last Verified:** Current milestone build  
**Policy:** Every entry below states the actual verified implementation and build/test status. Nothing is marked verified before code exists and passes compilation/tests.

---

## Platform Build & Test Status

| Platform | Target Stack | Build Status | Test Status |
| --- | --- | --- | --- |
| **Android** | Kotlin + Jetpack Compose + Material 3 + PDFBox-Android + ML Kit + CameraX + Firebase AI Logic + Firestore + AdMob (Android only) | **Verified** (`compile_applet` succeeds) | **Verified** (Robolectric JVM unit/engine suite passes; Firestore rules emulator tests 4/4 pass) |
| **Windows** | C# + `.NET 8` + WinUI 3 + MVVM + PdfSharpCore + PdfPig + OpenXml (Ad-Free) | **Not Built in Container** (`dotnet` SDK not installed on Linux container; requires Windows 10/11 host with `.NET 8 SDK` + Windows App SDK) | **Pending Windows Host** (XAML/ViewModel/Service architecture authored under `/windows/PaperPilot.Windows/`) |

---

## Core 20 Independent PDF Tools

| # | Tool Name | Android Engine & UI Module | Android Status | Windows Companion Status |
| --- | --- | --- | --- | --- |
| **01** | **PDF Reader** | `PdfReaderRenderer.kt` + `PdfWorkspaceScreen.kt` (zoom, thumbnails, bookmarks, search, single/continuous/two-page, dark reading, Read Aloud, properties) | Implemented & Verified | Architecture & Multi-Tab Reader Shell Authored |
| **02** | **PDF Editor** | `PdfEditorAndAnnotator.kt` + `PdfWorkspaceScreen.kt` (formatted text, fonts, bold/italic/underline, links, Find & Replace, image insert/rotate) | Implemented & Verified | 10-Tab Ribbon + Inspector Shell Authored |
| **03** | **PDF Annotation** | `PdfEditorAndAnnotator.kt` + `PdfWorkspaceScreen.kt` (highlight, underline, strikethrough, sticky notes, freehand, shapes, stamps, text box) | Implemented & Verified | Tool Definition & Ribbon Tab Authored |
| **04** | **Organize Pages** | `PdfPageManager.kt` + `OrganizeMergeSplitTools.kt` (reorder, rotate, crop, duplicate, delete, insert blank, reverse) | Implemented & Verified | Tool Definition & Service Contract Authored |
| **05** | **Merge PDF** | `PdfPageManager.kt` + `OrganizeMergeSplitTools.kt` (multi-file selection, ordering, safe non-destructive merge) | Implemented & Verified | `MergeAsync` Service & ViewModel Command Authored |
| **06** | **Split PDF** | `PdfPageManager.kt` + `OrganizeMergeSplitTools.kt` (split by page range, equal parts, max file size, single pages) | Implemented & Verified | Tool Definition & Service Contract Authored |
| **07** | **Compress PDF** | `PdfCompressRepairCompareEngine.kt` + `CompressConvertOcrTools.kt` (High/Standard/Custom presets, target KB, size savings report) | Implemented & Verified | Tool Definition & Service Contract Authored |
| **08** | **Convert PDF** | `ConversionAndImageEngine.kt` + `CompressConvertOcrTools.kt` (PDF ↔ DOCX/XLSX/PPTX/JPG/PNG, PDF/A-1b, Images → PDF) | Implemented & Verified | Tool Definition & OpenXml Package Configured |
| **09** | **Scan to PDF** | `OcrAndScanEngine.kt` + `ScannerScreen.kt` (CameraX, Document/ID Card/Book/Business Card modes, quad preview, Auto Crop, filters) | Implemented & Verified | Tool Definition Authored |
| **10** | **OCR (Text Recognition)** | `OcrAndScanEngine.kt` + `CompressConvertOcrTools.kt` (ML Kit on-device OCR, Searchable PDF layer, `.txt` export, confidence & tables) | Implemented & Verified | Tool Definition Authored |
| **11** | **Fill & Sign** | `PdfSecurityAndFormsEngine.kt` + `PdfWorkspaceScreen.kt` (form filling, touch signature pad, initials, date, SHA-256 audit metadata) | Implemented & Verified | Tool Definition Authored |
| **12** | **Create Form** | `PdfSecurityAndFormsEngine.kt` + `PdfWorkspaceScreen.kt` (AcroForm text, checkbox, radio, dropdown, signature, date fields) | Implemented & Verified | Tool Definition Authored |
| **13** | **Protect PDF** | `PdfSecurityAndFormsEngine.kt` + `SecurityCompareTools.kt` (AES-128 user/owner passwords, print/copy/modify flags, unlock) | Implemented & Verified | Tool Definition Authored |
| **14** | **Redact PDF** | `PdfSecurityAndFormsEngine.kt` + `PdfWorkspaceScreen.kt` (live Mark-for-Redaction preview, permanent stream removal + `PDFTextStripper` audit) | Implemented & Verified | Tool Definition Authored |
| **15** | **Watermark & Page Number** | `PdfEditorAndAnnotator.kt` + `PdfWorkspaceScreen.kt` (live watermark preview, text/image watermarks, opacity/angle, page & Bates numbers) | Implemented & Verified | Tool Definition Authored |
| **16** | **Compare PDFs** | `PdfCompressRepairCompareEngine.kt` + `SecurityCompareTools.kt` (text diff, visual pixel diff %, generated Change Report PDF) | Implemented & Verified | Tool Definition Authored |
| **17** | **AI Assistant (Online + Offline Fallback)** | `AiWorkspaceService.kt` (Firebase AI Logic Gemini) + `LocalDocumentAnalyzer.kt` + `AiWorkspaceScreen.kt` (Chat, Summarize, Translate, Explain, Notes, Flashcards, Quiz, Mind Map, Slides, clickable `[Page X]` citations) | Implemented & Verified | AI Workspace Sidebar & Ribbon Tab Authored |
| **18** | **Cloud & Sync (Guest Default + Optional Drives)** | `FilesScreen.kt` + `CloudAndSettingsScreen.kt` + `CloudCollabRepository.kt` (Google Drive, OneDrive, Dropbox via SAF in Guest Mode + optional Google Sign-In PaperPilot Cloud reviews/comments/e-sign) | Implemented & Verified | Cloud Drives Sidebar (Drive/OneDrive/Dropbox/PaperPilot Cloud) Authored |
| **19** | **Batch Processing** | `TemplateAndBatchEngine.kt` + `BatchTemplatesImageTools.kt` (Convert DOCX, Compress, Watermark, Rename Prefix, Page Numbers, Merge, PNG, OCR with per-file error isolation) | Implemented & Verified | Tool Definition Authored |
| **20** | **Templates** | `TemplateAndBatchEngine.kt` + `BatchTemplatesImageTools.kt` (8 built-in editable templates across Business, Education & Personal + interactive AcroForm fields) | Implemented & Verified | Tool Definition Authored |

---

## Additional Professional Tools (21–25)

| # | Tool Name | Android Engine & UI Module | Android Status | Windows Companion Status |
| --- | --- | --- | --- | --- |
| **21** | **PDF Repair & Integrity Checker** | `PdfCompressRepairCompareEngine.validateAndRepairPdf` + `CompressConvertOcrTools.kt` | Implemented & Verified | Planned for Windows Phase 2 |
| **22** | **Metadata Cleaner & Inspector** | `PdfSecurityAndFormsEngine.scrubMetadataOnly` + `PdfReaderRenderer.inspectProperties` + `SecurityCompareTools.kt` | Implemented & Verified | `ScrubMetadataAsync` Service & Button Authored |
| **23** | **Headers, Footers & Bates Numbering** | `PdfEditorAndAnnotator.applyPageDesign` + `PdfWorkspaceScreen.kt` | Implemented & Verified | Planned for Windows Phase 2 |
| **24** | **HTML & Text to PDF Generator** | `ConversionAndImageEngine.textOrHtmlToPdf` + `CompressConvertOcrTools.kt` | Implemented & Verified | Planned for Windows Phase 2 |
| **25** | **Image Utility Suite** | `ConversionAndImageEngine.processImageUtility` + `BatchTemplatesImageTools.kt` (compress, resize, format convert, background removal) | Implemented & Verified | Planned for Windows Phase 2 |
| **26** | **Bulk PDF Signature & Signature Upload** | `BulkSignatureEngine.kt` + `BulkSignatureViewModel.kt` + `ui/bulksign/*` (multi-PDF upload, 4 signature methods, editor, drag-and-drop placement, batch retry, ZIP & individual download) | Implemented & Verified | Planned for Windows Phase 2 |
