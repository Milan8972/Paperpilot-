# PaperPilot Privacy & Security Disclosure

## 1. Account-Free & Offline-First Guarantee
- PaperPilot does **not** require account creation, email registration, passwords, or mandatory sign-in to use its PDF suite.
- All 20 core local PDF workflows (reading, editing, annotating, organizing, merging, splitting, compressing, converting, scanning, OCR, filling & signing, form creation, AES encryption, permanent redaction, watermarks/numbering, comparison, batch processing, local document analysis, and templates) execute locally on your device without an internet connection.

## 2. File Handling & Storage
- Original PDF files are never overwritten without explicit user approval.
- Android uses the system Storage Access Framework (`OpenDocument` / `CreateDocument`) and zero-permission Android Photo Picker (`PickVisualMedia`)—never requesting broad `READ_EXTERNAL_STORAGE` or `MANAGE_EXTERNAL_STORAGE` permissions.
- Camera access is requested strictly on demand when opening the Document Scanner.
- Temporary scratch files are purged automatically after processing and when clearing cache in Settings.

## 3. Optional Online Services & Explicit Upload Consent
- **Online Gemini AI Workspace**: Off by default. Local offline analysis runs with zero network calls. Before any document text excerpt is transmitted over HTTPS via Firebase AI Logic, PaperPilot displays an explicit per-document consent dialog.
- **Optional Cloud Sync & Review**: Completely optional and disabled when offline. Connecting Google Cloud Sync occurs only if explicitly initiated from Settings → Optional Cloud Sync.

## 4. Android Advertising & UMP Consent (Android Only)
- Google AdMob is integrated **exclusively on Android** via the official Google Mobile Ads SDK (`play-services-ads`) and Google User Messaging Platform (`user-messaging-platform`).
- Windows Desktop contains **zero** advertising SDKs.
- Ads are clearly labelled `"Sponsored · Ad"`, hidden automatically when offline, and **strictly prohibited** inside the PDF Reader/Editor canvas, Scanner, OCR, Conversion, Compression, Saving, Signing, and Security/Redaction workflows.
- Users can manage ad consent preferences at any time in **Settings → Ad Privacy Options**.
