# PaperPilot Release Notes & Milestone Progress Report

## v1.1.0 — Official Branding, Reference-Aligned UI & Independent 20-Tool Modularity

### Completed Milestones
- **Official Brand Assets & Launcher Icons**: Applied the supplied official PaperPilot icon (`ic_paperpilot_official.png`, `ic_paperpilot_launcher_art.png`, `img_paperpilot_wordmark.png`) across Splash, Onboarding, Home Dashboard, Adaptive Launcher Icon (`#4201CB` background), and all 5 density mipmaps (`mdpi`–`xxxhdpi` square + circular).
- **Reference-Aligned Android Home, Scanner, Workspace & AI Chat**:
  - Home Dashboard upgraded to match the supplied Mobile Home Reference: official brand header, rounded search bar, 4 pastel quick-action tiles (`Edit PDF`, `Scan`, `Convert`, `AI Chat`), 3×3 `All PDF Tools` grid, red-badge `Recent Files` shelf, and online-only adaptive banner.
  - Scanner upgraded with purple corner-node document overlay quad, `Auto Crop` toggle, circular shutter + gallery dock, and multi-page filmstrip.
  - AI Chat upgraded with lavender prompt bubble, white AI response card, clickable `[Page X]` citation pills jumping directly into the PDF Reader at that page, 3-up `Summary | Translate | Explain` + `Generate Notes` buttons, bottom rounded prompt bar, and 100% Offline Local Analyzer tab.
  - Workspace upgraded with live Mark-for-Redaction preview (Tool 14) and live diagonal Watermark preview (Tool 15).
- **Independent 20-Tool Modular UI Architecture**: Refactored standalone tools into dedicated modular files under `com.example.paperpilot.ui.tools` (`OrganizeMergeSplitTools.kt`, `CompressConvertOcrTools.kt`, `SecurityCompareTools.kt`, `BatchTemplatesImageTools.kt`, `ToolSharedComponents.kt`) + Tool 18 `Cloud Drives` provider rows in `CloudAndSettingsScreen.kt`.
- **New Engine Features from 20-Tool Reference**:
  - Tool 6: `PdfPageManager.splitByMaxFileSize` (Split by file size in KB)
  - Tool 10: `OcrAndScanEngine.exportOcrTextToTxt` (`Extract text (TXT)` checkbox)
  - Tool 19: `BatchOperation.CONVERT_DOCX` & `BatchOperation.RENAME_PREFIX`
  - Tool 20: 8 templates grouped across `Business`, `Education`, and `Personal` tabs.
- **Windows Companion Sync**: Updated `/windows/PaperPilot.Windows/Views/MainWindow.xaml` with `Cloud Drives` sidebar section and `Format | Object | Page` inspector tabs (account-free, ad-free).

### Platform Packaging Honesty Note
- **Android**: Compiled and verified via `compile_applet` and Robolectric JVM QA suite (`gradle :app:testDebugUnitTest`).
- **Windows**: Complete C# `.NET 8 WinUI 3` source project delivered under `/windows/PaperPilot.Windows/`; `.exe` / MSIX binaries require building on a Windows 10/11 host with `.NET 8 SDK` & Windows App SDK (not compilable in this Linux container).
