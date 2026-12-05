# PaperPilot Features Matrix & Build Guide

## 1. Feature Parity Across All 15 Modules

| Module | Android Status | Windows Source Status | Notes |
| :--- | :--- | :--- | :--- |
| 01. PDF Reader | Implemented & Tested | Multi-tab preview & inspector | Zoom, Single/Continuous/Two-Page, Search, Bookmarks, Read Aloud TTS, Dark Reading Mode |
| 02. PDF Editor | Implemented & Tested | Tool catalog + MVVM shell | Formatted text, hyperlinks, Find & Replace, image embed, Undo/Redo |
| 03. Page Management | Implemented & Tested | Merge, Split, Rotate implemented | Merge, Split (range/singles), Reorder, Rotate, Crop, Duplicate, Delete, Insert, Reverse |
| 04. Conversion | Implemented & Tested | OpenXML package configured | PDF ↔ DOCX/XLSX/PPTX/JPG/PNG, Images/Text/HTML → PDF, PDF/A |
| 05. Compression & Repair | Implemented & Tested | Pipeline validated | Standard/High/Custom/Target KB compression, before/after sizes, integrity check & repair |
| 06. Scanner | Implemented (CameraX) | Image import workflow | Document, ID Card, Book, Business Card modes + Color/Enhanced/Grayscale/B&W filters |
| 07. OCR | Implemented (ML Kit) | Tool catalog | On-device OCR, Searchable PDF invisible text layer, confidence & table extraction |
| 08. Annotation | Implemented & Tested | Tool catalog | Highlight, Underline, Strikethrough, Sticky Note, Freehand, Shapes, Arrows, Stamps, Text Box |
| 09. Forms & Signatures | Implemented & Tested | Tool catalog | Create & fill AcroForm fields (Text, Checkbox, Radio, Dropdown, Date, Signature) + Touch Ink |
| 10. Security & Redaction | Implemented & Tested | Metadata scrub implemented | AES-128 encryption, permissions notice, unlock, metadata scrub, verified permanent redaction |
| 11. Page Design | Implemented & Tested | Tool catalog | Watermarks, page & Bates numbering, headers/footers, borders, background tint |
| 12. PDF Comparison | Implemented & Tested | Tool catalog | Text line diff + visual pixel diff % + Change Report PDF export |
| 13. AI Workspace | Implemented (Firebase AI) | Opt-in architecture | Explicit consent gate + 10 Gemini actions (Chat, Summary, Translate, Flashcards, Quiz, Slides, etc.) |
| 14. Cloud & File Manager | Implemented (Room + Firestore) | Local file picker & drag-drop | Offline Guest Mode + Google Sign-In opt-in shared links, comments, bulk e-sign, workspaces |
| 15. Batch, Templates & Images | Implemented & Tested | Tool catalog | Multi-file batch queue, 4 editable PDF templates, local image compress/resize/convert/bg-remove |

---

## 2. Build & Verification Instructions

### Android (Kotlin + Jetpack Compose)
- **Compile**: `gradle :app:assembleDebug`
- **Unit & Robolectric QA Suite**: `gradle :app:testDebugUnitTest`
- **Firestore Security Rules Verification**:
  ```bash
  FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
  ```

### Windows (.NET 8 WPF Desktop Companion)
> **Environment Note**: The cloud AI Studio build container is Linux-based and does not include the Windows `.NET 8 Desktop SDK` (`net8.0-windows` / WPF). All Windows C# / XAML MVVM source files are provided under `/windows/PaperPilot.Windows/` and ready to build on a Windows 10/11 host with the .NET 8 SDK installed:

```powershell
cd windows\PaperPilot.Windows
dotnet restore
dotnet build -c Release
dotnet run
```
