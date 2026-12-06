# PaperPilot — PDF Suite (Android + Windows)

**Tagline:** *One Workspace. Every PDF Tool.*

PaperPilot is a **100% free**, local-first PDF suite featuring a native **Android** app (Kotlin, Jetpack Compose, Material 3, MVVM, Room, DataStore, SAF, PDFBox-Android, CameraX, ML Kit, and optional Firebase AI Logic) plus a **Windows** desktop project (`windows/PaperPilot.Windows/`).

## Core Product Principles

1. **100% Free — Zero Paywalls**: No subscriptions, no Pro/Premium tiers, no in-app purchases, no credit systems, and no locked tools.
2. **Local-First Privacy**: All 19 local PDF tools (including Bulk PDF Signature) execute completely on-device with zero mandatory accounts, login, or third-party cloud uploads.
3. **Explicit AI Consent**: The optional Online AI PDF Assistant clearly distinguishes `Online AI` vs `Local` processing and never transmits document excerpts until you explicitly approve per-document consent. An offline local document analyzer is also included.

## 20 Functional Android PDF Tools

1. PDF Reader (reading-position persistence, bookmarks, Fit Width/Page, Dark Reading, Read Aloud & Android Print)
2. PDF Editor (formatted text, find/replace stream text, insert/rotate images, hyperlinks, undo/redo, Save As)
3. Annotate PDF (highlight, underline, strikethrough, pen/freehand, sticky notes, text comments, shapes, arrows, stamps)
4. Organize Pages (reorder, rotate CW/CCW, delete, extract, insert blank page, crop)
5. Merge PDF
6. Split PDF (page ranges, individual pages, equal sections, max file size)
7. Compress PDF (Small File, Balanced, High Quality / Custom + integrity check & repair)
8. Convert PDF (PDF ↔ DOCX, XLSX, PPTX, JPG, PNG, Text, HTML, PDF/A-1b)
9. Scan to PDF (CameraX + Photo Picker, Document/ID/Book/Business Card modes, filters & crop)
10. OCR (on-device ML Kit text recognition, searchable PDF & `.txt` export)
11. Create Fillable Forms (Text, Multiline, Checkbox, Radio, Dropdown, Date + Fill & Save AcroForm values)
12. Protect PDF (AES-128 encryption, permissions, unlock, metadata scrub)
13. Redact PDF (permanent content-stream removal, metadata scrub & zero-match verification audit)
14. Watermark & Page Number (text watermarks, opacity, size, rotation, page numbers, Bates numbers, headers & footers)
15. Compare PDF (page count, text diff, visual pixel diff % & summary PDF report)
16. AI PDF Assistant (optional Online AI with explicit consent + offline analyzer)
17. Local File Manager
18. Batch Processing (merge, compress, convert, watermark, rotate 90°, page numbers, rename, PNG, OCR)
19. PDF Templates (Letters, Applications, Business Forms, Invoices, Reports, Personal, Checklists & Blank)
20. **Bulk Sign PDF** (multi-PDF SAF queue, transparent PNG/JPG upload, touchscreen draw, styled typed signatures, saved signature library, background removal & crop editor, live drag-and-drop PDF placement, per-PDF overrides, batch progress/retry, and individual PDF or ZIP export)

## Automatic GitHub Debug, APK, AAB & Windows EXE Builds

Pushing this repository to GitHub automatically triggers **GitHub Actions** (`.github/workflows/auto-debug-build.yml`):

1. **Auto-Debug Android**:
   - Restores `debug.keystore` automatically from `debug.keystore.base64` and prepares `.env`.
   - Runs all unit & Robolectric acceptance tests (`./gradlew :app:testDebugUnitTest`).
   - Runs Android Lint diagnostics (`./gradlew :app:lintDebug`).
   - Builds and uploads downloadable **Debug APK** (`PaperPilot-Android-Debug-APK`), **Debug AAB** (`PaperPilot-Android-Debug-AAB`), and **Test + Lint Debug Reports** (`PaperPilot-Android-Debug-Reports`).
2. **Auto-Debug Windows EXE**:
   - Runs on `windows-latest` with `.NET 8`, builds `windows/PaperPilot.Windows/PaperPilot.Windows.csproj`, and uploads `PaperPilot-Windows-Debug-EXE` (`PaperPilot.exe`).
3. **Signed Release Builds (`.github/workflows/release-build.yml`)**:
   - Triggered on version tags (`git tag v1.0.0 && git push --tags`) or manually from the **Actions** tab.
   - To enable signed Play Store `.aab` / `.apk` releases, add `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` under **GitHub Repository → Settings → Secrets and variables → Actions**.

## Documentation

- [Master Test Report & Tool Checklist](docs/TOOL_CHECKLIST.md)
- [Library & Licensing Report](docs/LIBRARY_LICENSING_REPORT.md)
- [Architecture Specification](docs/ARCHITECTURE.md)
- [Privacy & Security Specification](docs/PRIVACY.md)
