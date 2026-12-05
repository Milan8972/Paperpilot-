# PaperPilot Release Notes & Milestone Progress Report

## v1.2.0 — 100% Local File Manager, Bulk PDF Signature Suite & Official Brand Kit

### Completed Milestones
- **Complete Removal of All Cloud Storage / Cloud Drives / Login Flows**:
  - Removed all cloud storage, cloud sync, cloud collaboration, and third-party drive repositories, ViewModels, UI cards, and Gradle auth/database dependencies across both Android and Windows.
  - Replaced Module 18 with **Local File Manager** (`FilesScreen.kt`): device storage summary (used & available bytes), local folder creation (`New Folder`), folder filtering, document duplication (`Duplicate Copy`), `Move to Folder`, rename, delete confirmation dialog, recent/starred/history shelves, and SAF import/export.
  - Rebuilt **Settings & Privacy** (`CloudAndSettingsScreen.kt`) as a 100% local settings center featuring Guest Mode privacy confirmation, theme & reader layout preferences, real device storage & cache clearing, Android-only AdMob UMP consent & rewarded bonus controls, and security notes.
- **Bulk PDF Signature & Signature Upload Suite (`PdfToolId.BULK_SIGN`)**:
  - Full 6-screen workflow (`Select PDFs` -> `Create Signature` [Upload PNG/JPG, Draw, Type, Saved] -> `Edit Signature` [white background removal, crop, rotation, opacity] -> `Live PDF Placement Preview` [drag-and-drop + preset corners + page selector] -> `Bulk Processing Dashboard` [progress, cancel, per-file retry] -> `Completed Downloads` [Open, Share, Save All as ZIP]).
- **Official Brand Kit (`docs/brand/`)**:
  - Delivered vector SVG brand assets (`paperpilot_icon.svg`, `paperpilot_logo_horizontal.svg`, `paperpilot_logo_monochrome.svg`, `paperpilot_logo_white.svg`) and `BRAND_GUIDE.md` alongside existing Android adaptive launcher icons (`ic_launcher.xml`, `mdpi`–`xxxhdpi` webps) and high-res in-app icons.
- **Online AI Assistant (Preserved)**:
  - Retained Firebase AI Logic (`Firebase.ai`) + App Check with explicit per-document upload consent and deterministic local offline fallback.
- **Windows Companion Sync (`/windows/PaperPilot.Windows/`)**:
  - Updated `MainWindow.xaml`, `MainWorkspaceViewModel.cs`, and `PdfToolModels.cs` to remove all cloud drives and reflect Local Storage folders, Local File Manager, Bulk Signature, and zero ads.

### Platform Packaging Honesty Note
- **Android**: Compiled and verified via `compile_applet` and Robolectric JVM test suite (`PaperPilotEngineRobolectricTest` + `BulkSignatureAcceptanceTest`).
- **Windows**: Complete C# `.NET 8 WinUI 3` source project delivered under `/windows/PaperPilot.Windows/`; `.exe` / MSIX binaries require building on a Windows 10/11 host with `.NET 8 SDK` & Windows App SDK (not installed in this Linux container).
