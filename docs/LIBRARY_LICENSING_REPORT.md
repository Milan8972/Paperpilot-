# PaperPilot Android — Library & Licensing Report

All third-party dependencies in PaperPilot Android are vetted, properly licensed, and compatible with a 100% free local-first Android PDF application.

## 1. Core PDF & Document Libraries

| Library | Maven Artifact | License | Role in PaperPilot |
|---|---|---|---|
| **PDFBox-Android** | `com.tom-roush:pdfbox-android` | Apache License 2.0 | PDF parsing, text extraction (`PDFTextStripper`), content stream editing, annotations, page organize/merge/split, AcroForm creation/filling, AES-128 encryption, permanent content-stream redaction, watermarks, PDF/A metadata |
| **Android `PdfRenderer`** | Android Framework SDK (`android.graphics.pdf.PdfRenderer`) | Apache License 2.0 (AOSP) | Fast native page rendering to `Bitmap` for PDF Reader, Compare PDF visual diff, Compression rasterization, and OCR input |
| **Android `PrintManager`** | Android Framework SDK (`android.print.*`) | Apache License 2.0 (AOSP) | Native Android PDF printing directly from PDF Reader |
| **Pure-Kotlin OOXML Generator** | Internal (`ConversionAndImageEngine.kt` using `java.util.zip`) | Original Project Code | Zero-dependency offline DOCX, XLSX, and PPTX generation & text extraction |

## 2. Scanner, OCR & On-Device ML

| Library | Maven Artifact | License | Role in PaperPilot |
|---|---|---|---|
| **AndroidX CameraX** | `androidx.camera:camera-{core,camera2,lifecycle,view}` | Apache License 2.0 | Document scanner live camera preview & image capture |
| **ML Kit Text Recognition** | `com.google.mlkit:text-recognition` | Google ML Kit Terms of Service (Free on-device) | On-device OCR recognition for scanned PDFs and camera captures |

## 3. UI, Storage & Architecture

| Library | Maven Artifact | License | Role in PaperPilot |
|---|---|---|---|
| **Jetpack Compose + Material 3** | `androidx.compose.*`, `androidx.compose.material3.*` | Apache License 2.0 | Declarative adaptive UI, Material 3 components, Window Size Classes |
| **AndroidX Navigation Compose** | `androidx.navigation:navigation-compose` | Apache License 2.0 | 6-tab navigation (`Home`, `Files`, `Tools`, `Scanner`, `AI Assistant`, `Settings`) + workspace & tool routing |
| **AndroidX Room** | `androidx.room:room-{runtime,ktx,compiler}` | Apache License 2.0 | Local SQLite metadata, bookmarks, reading position persistence, processing history |
| **AndroidX DataStore** | `androidx.datastore:datastore-preferences` | Apache License 2.0 | Theme, language, default reader layout, default save location, first-launch notice state |
| **Kotlin Coroutines & Serialization** | `org.jetbrains.kotlinx:*` | Apache License 2.0 | Asynchronous non-blocking PDF pipelines and state flows |

## 4. Optional Online AI (Explicit Consent Required)

| Library | Maven Artifact | License | Role in PaperPilot |
|---|---|---|---|
| **Firebase AI Logic (Gemini)** | `com.google.firebase:firebase-ai` | Apache License 2.0 (SDK) / Google APIs Terms | Optional Online AI PDF Assistant (Summarize, Q&A, Explain, Extract, Translate) behind explicit per-document consent |
| **Firebase App Check** | `com.google.firebase:firebase-appcheck-*` | Apache License 2.0 | Protects optional Firebase AI Logic requests |

## 5. Excluded SDKs & Policy Compliance

- **Zero Signature / E-Signature SDKs**: No e-sign libraries, PKCS#7 signing toolkits, or signature pads exist anywhere in the build.
- **Zero Monetization / Billing / Ad SDKs**: Google Play Billing, AdMob (`play-services-ads`), and UMP are excluded/disabled; 100% of tools are completely free.
- **Zero Cloud Drive / Auth SDKs**: Firebase Auth, Firestore, Credential Manager, Google Drive, OneDrive, and Dropbox SDKs are not bundled.
- **Zero Broad Storage Permissions**: Uses Android Storage Access Framework (`OpenDocument`, `CreateDocument`) and Android Photo Picker (`PickVisualMedia`).

## 6. Known Honest Technical Limitations

- **PDF Text Editing**: Appending formatted text/hyperlinks and replacing simple WinAnsi `Tj`/`TJ` stream tokens works reliably; complex subsetted CID-font reflow editing is not possible with PDFBox-Android without rebuilding page layout.
- **Office Conversions (`PDF ↔ DOCX/XLSX/PPTX`)**: Produces genuine OOXML archives locally offline with clean paragraph/sheet/slide extraction, rather than pixel-identical desktop Word/Excel/PowerPoint layout rendering.
- **PDF Permission Flags**: AES-128 open-password encryption cryptographically protects file access; print/copy/modify permission flags rely on compliant third-party PDF viewers honoring the standard PDF AccessPermission bits.
- **OCR Confidence**: ML Kit Latin text recognition runs on-device without network uploads; handwritten cursive or heavily skewed low-light scans reduce character accuracy.
