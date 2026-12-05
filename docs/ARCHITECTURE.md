# PaperPilot Android — System Architecture

## 1. Layered MVVM Architecture

```text
app/src/main/java/com/example/
├── MainActivity.kt                        # Adaptive 6-tab NavigationBar / NavigationRail + NavHost + SAF launchers
└── paperpilot/
    ├── domain/model/
    │   └── PaperPilotModels.kt            # 19 PdfToolIds, ExecutionLocality, FormFieldType (zero signatures), BatchOperation
    ├── data/
    │   ├── local/
    │   │   ├── PaperPilotDatabase.kt      # Room v2: LocalDocumentEntity (with lastPageIndex), BookmarkEntity, ProcessingJobEntity
    │   │   └── PreferencesRepository.kt   # DataStore: ThemeMode, DefaultReaderMode, AppLanguage, DefaultSaveLocation
    │   └── firebase/
    │       ├── AppCheckSetup.kt           # Firebase App Check provider configuration
    │       └── PaperPilotAiService.kt     # Optional Firebase AI Logic (Gemini) streaming service
    ├── engine/                            # Pure local Kotlin PDF & OCR engines (IO dispatcher, non-destructive pipelines)
    │   ├── PdfEngineCore.kt               # Header validation, atomic safe pipeline, SHA-256, SAF import/export, temp cleanup
    │   ├── PdfReaderRenderer.kt           # Android PdfRenderer + PDFBox metadata/bookmarks/text search
    │   ├── PdfEditorAndAnnotator.kt       # Content-stream text/link/image editing, annotations, watermarks, headers/footers
    │   ├── PdfPageManager.kt              # Merge, Split (range/single/equal/size), Organize (reorder/rotate/crop/insert/delete)
    │   ├── PdfCompressRepairCompareEngine.kt # Compression presets, structural validation/repair, text & visual diff comparison
    │   ├── ConversionAndImageEngine.kt    # PDF ↔ DOCX/XLSX/PPTX/JPG/PNG/Text/HTML/PDF-A
    │   ├── OcrAndScanEngine.kt            # Scan filters/cropping & ML Kit OCR searchable PDF + TXT export
    │   ├── PdfSecurityAndFormsEngine.kt   # AcroForm creation/filling (zero signatures), AES-128 protection, verified redaction
    │   ├── TemplateAndBatchEngine.kt      # 10 templates across 8 categories + error-isolated Batch engine with retry support
    │   └── LocalDocumentAnalyzer.kt       # Offline extractive document summary & keyword Q&A
    ├── util/
    │   └── NetworkMonitor.kt              # Reactive ConnectivityManager status for Online AI availability
    └── ui/
        ├── viewmodel/PaperPilotViewModel.kt # StateFlow coordinator, undo/redo revision stack, reading-position persistence, PrintManager
        ├── components/PaperPilotSharedComponents.kt # LocalityBadgeChip, ToolIconBadge, ProcessingOverlayDialog, OutcomeSummaryDialog
        ├── screens/                       # Home, Files, Tools, Scanner, AI Assistant, Settings, Workspace, Splash/Privacy
        └── tools/                         # Modular independent screens for standalone tools
```

## 2. Non-Destructive File Safety Pipeline

Every PDF transformation flows through `PdfEngineCore.runSafePdfPipeline`:
1. Verifies input exists and starts with a valid `%PDF-` header.
2. Allocates a unique output file name inside the app-private local workspace (never overwrites original user files).
3. Executes PDFBox / PdfRenderer processing on `Dispatchers.IO` with cancellation support.
4. Re-opens and verifies output structural readability (`verifyOutputPdf`).
5. Cleans temporary scratch files on completion or failure.

## 3. Adaptive Responsive Design

- **Compact Screens (Phones)**: Bottom `NavigationBar` with 6 concise destinations (`Home`, `Files`, `Tools`, `Scan`, `AI`, `Settings`) and vertical Workspace layout (Canvas above Inspector).
- **Medium / Expanded Screens (Foldables & Tablets)**: Side `NavigationRail` and side-by-side split Workspace (Canvas left, Inspector right) using `calculateWindowSizeClass`.
