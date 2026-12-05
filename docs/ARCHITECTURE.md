# PaperPilot Architecture Specification

**Product:** PaperPilot — *One Workspace. Every PDF Tool.*  
**Architecture Model:** Online-Enabled & Cloud-Connected, **Guest Access by Default** (zero mandatory PaperPilot login or signup), Offline-Ready for all local PDF tools.  
**Target Platforms:**
- **Android:** Kotlin + Jetpack Compose + Material 3 + Google AdMob (Android only, non-intrusive placements, UMP consent)
- **Windows:** C# + `.NET 8` + WinUI 3 + MVVM (`CommunityToolkit.Mvvm`) — strictly ad-free

---

## 1. Inspected Build Environment Status

| Component | Detected Value in Current Workspace Container |
| --- | --- |
| Operating System | `Linux localhost 4.19.0-gvisor #1 SMP x86_64 GNU/Linux` |
| Java JDK | OpenJDK 21.0.13.1 LTS (Temurin) |
| Gradle | Gradle 9.3.1 |
| Android SDK | Configured (`ANDROID_SDK_ROOT=/opt/android/sdk`) — **Android APK builds & Robolectric tests verified locally** |
| .NET 8 / Windows App SDK | `dotnet` NOT installed in this Linux container — **Windows `.NET 8 WinUI 3` source project is maintained under `/windows/PaperPilot.Windows/` and must be compiled & packaged on a Windows 10/11 host with `.NET 8 SDK` + Windows App SDK** |

---

## 2. Layered Clean / MVVM Architecture

PaperPilot separates UI from PDF processing engines, local storage, online AI, and optional cloud providers:

1. **Presentation Layer**
   - **Android (`app/src/main/java/com/example/paperpilot/ui/`)**:
     - Adaptive Material 3 navigation (`Compact` bottom `NavigationBar` with `Home | Files | Tools | Scanner | Settings`; `Medium/Expanded` `NavigationRail`).
     - Brand identity matching PaperPilot visual references (`#5146C7` primary indigo, `#7467E8` accent violet, `#F4F5F9` light canvas, `#151923` dark canvas, `#17113F` deep navy, official PaperPilot adaptive launcher icon & splash).
     - Independent modular tool screens under `ui/tools/` (`OrganizeMergeSplitTools.kt`, `CompressConvertOcrTools.kt`, `SecurityCompareTools.kt`, `BatchTemplatesImageTools.kt`, `ToolSharedComponents.kt`) and primary screens under `ui/screens/` (`HomeDashboardScreen.kt`, `FilesScreen.kt`, `AllToolsScreen.kt`, `PdfWorkspaceScreen.kt`, `ScannerScreen.kt`, `AiWorkspaceScreen.kt`, `CloudAndSettingsScreen.kt`).
     - Driven by `PaperPilotViewModel` (guest-default local & AI state) and strictly opt-in user-scoped `CloudCollabViewModel` (created inside `key(uid)` only if the user connects Google Sign-In for PaperPilot Cloud Sync).
   - **Windows (`windows/PaperPilot.Windows/`)**:
     - `.NET 8 WinUI 3` four-pane desktop workspace (`Views/MainWindow.xaml` + `ViewModels/MainWorkspaceViewModel.cs`) with 10-tab editor ribbon (`File | Home | Edit | Annotate | Convert | Organize | Protect | Form & Sign | AI | View`), Cloud Drives sidebar (`PaperPilot Cloud`, `Google Drive`, `OneDrive`, `Dropbox`), multi-document tab bar, drag-and-drop PDF opening, and `Format | Object | Page` properties inspector. Strictly ad-free and account-free.

2. **PDF Processing & Media Engine Layer (`app/src/main/java/com/example/paperpilot/engine/`)**
   - `PdfEngineCore`: 8-step safe non-destructive processing pipeline.
   - `PdfReaderRenderer`: Android `PdfRenderer` page rendering with Dark Reading Mode inversion, full-text search, bookmark & link inspection, document properties, and page-marked text extraction.
   - `PdfPageManager`: Merge, split (page range, equal parts, max file size, single pages), reorder, rotate, crop, duplicate, delete, insert blank, and reverse order.
   - `PdfEditorAndAnnotator`: Formatted text insertion, hyperlink annotations, content-stream Find & Replace (with honest limitation reporting), image embedding, 10 annotation tools, and Page Design (text & image watermarks, page/Bates numbering, headers/footers, borders, background tint).
   - `PdfSecurityAndFormsEngine`: AES-128 encryption & viewer permission flags, unlock, metadata scrubbing, permanent redaction (content stream stripping + rasterization fallback + `PDFTextStripper` verification audit), AcroForm creation/filling, and visual touch signature embedding with SHA-256 audit metadata.
   - `PdfCompressRepairCompareEngine`: Standard/High/Custom/Target-size compression, structural validation & repair, and text + visual pixel delta comparison with generated Change Report PDF.
   - `ConversionAndImageEngine`: PDF ↔ JPG/PNG, Images → PDF, Text/HTML → PDF, PDF/A-1b XMP metadata tagging, pure-Kotlin OOXML (`DOCX`/`XLSX`/`PPTX`) export & import, and local image compression/resizing/format conversion/background removal.
   - `OcrAndScanEngine`: On-device ML Kit Text Recognition with invisible selectable text layer generation (`Searchable PDF`), plain-text `.txt` export, confidence & table reporting, and multi-mode scanner processing (`Document`, `ID Card`, `Book`, `Business Card`).
   - `TemplateAndBatchEngine`: 8 built-in editable PDF templates across `Business`, `Education`, and `Personal` categories (with optional AcroForm fields) and per-file error-isolated batch processing (`Convert DOCX`, `Compress`, `Watermark`, `Rename Prefix`, `Page Numbers`, `Merge`, `Export PNG`, `Batch OCR`).
   - `LocalDocumentAnalyzer`: Deterministic offline fallback analyzer for summaries, keywords, and Q&A when disconnected.

3. **Persistence, Online AI & Optional Cloud Layer**
   - **Guest Access by Default (Local Storage)**: Room (`PaperPilotDatabase`: documents, bookmarks, processing job history) + DataStore (`PreferencesRepository`: theme, reader layout, onboarding state). No mandatory login or signup.
   - **Online AI Assistant**: Firebase AI Logic (`Firebase.ai`) backed by App Check (`configureAppCheck` initialized first in `MainActivity.onCreate`), primary `gemini-4-hydrogen` with automatic `gemini-3.5-flash-lite` failover, clickable `[Page X]` citations, gated behind explicit per-document upload consent, with automatic local offline fallback when disconnected.
   - **Optional Cloud Drives & Sync**:
     - **Google Drive, OneDrive, Dropbox**: Accessible directly in Guest Mode via Android Storage Access Framework (`OpenDocument` / `CreateDocument`) from Home, Files, and Cloud Drives (Tool 18).
     - **Optional PaperPilot Cloud Sync**: Firebase Auth (Google Sign-In via Jetpack `CredentialManager` — never anonymous auth) + named Cloud Firestore database (`ai-studio-android-paperpil-382a8b5e-b9ab-40ed-981b-063bc7324b3b`) protected by zero-trust security rules (`firestore.rules`, validated 4/4 in emulator tests).

---

## 3. 8-Step Safe PDF Processing Pipeline

Every generative or mutating operation executes through `PdfEngineCore.runSafePdfPipeline`:
1. Validate file existence, `%PDF` header signature, and 150 MB safety limit.
2. Preserve original source PDF untouched (always write to unique versioned output or temp staging file).
3. Run on `Dispatchers.IO` with structured coroutine cancellation support.
4. Stream live progress updates with cancel support.
5. Verify generated output PDF opens cleanly (`verifyOutputPdf`) and calculate before/after byte sizes.
6. Record job telemetry in Room `ProcessingJobEntity` history.
7. Clean temporary scratch files on completion and `onCleared()`.
8. Report technical limitations transparently via `ProcessingOutcome.limitations`.

---

## 4. Privacy, Security & Advertising Contract

- **Guest Access by Default**: Zero mandatory login, signup, or paywall blocking core tools.
- **No Silent Uploads**: Local PDFs never leave the device unless the user confirms inside `ExplicitConsentDialog`.
- **Zero Broad Storage Permissions**: Uses Android Storage Access Framework (`OpenDocument` / `CreateDocument`) and zero-permission Photo Picker (`PickVisualMedia`).
- **True Permanent Redaction**: Strips underlying text streams and metadata, then verifies `remainingOccurrences == 0` via `PDFTextStripper`.
- **Google AdMob (Android Only)**: Uses official Google test ad unit IDs in development (`AdMobConfig.IS_TEST_MODE = true`), UMP privacy consent, automatic offline suppression, frequency-capped post-completion interstitials, and **strictly zero ads** over PDF reading/editing, scanning, OCR, conversion, compression, signing, or security workflows. Windows build has **zero AdMob integration**.
