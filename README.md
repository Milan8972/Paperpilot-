# PaperPilot — Android PDF Suite

**Tagline:** *One Workspace. Every PDF Tool.*

PaperPilot is a **100% free**, native Android PDF application built with **Kotlin, Jetpack Compose, Material 3, MVVM, Room, DataStore, Storage Access Framework (SAF), PDFBox-Android, CameraX, ML Kit, and optional Firebase AI Logic**.

## Core Product Principles

1. **100% Free — Zero Paywalls**: No subscriptions, no Pro/Premium tiers, no in-app purchases, no credit systems, no ads, and no locked tools.
2. **Zero Signatures**: Strictly excludes signature and e-signature functionality across all screens, menus, forms, and engines.
3. **Local-First Privacy**: All 18 local PDF tools execute completely offline on-device with zero mandatory accounts, login, or third-party cloud storage.
4. **Explicit AI Consent**: The optional Online AI PDF Assistant clearly distinguishes `Online AI` vs `Local` processing and never transmits document excerpts until you explicitly approve per-document consent. An offline local document analyzer is also included.

## 6 Main Navigation Sections

1. **Home** — Brand header, search bar, pastel quick-action tiles, 3×3 core tools grid, and Recent / Starred / History shelves.
2. **Files** — Local File Manager with Storage Access Framework import/export, local folders, Sort by Date / Name / Size, rename, duplicate, move, delete confirmation, and Document Info.
3. **Tools** — Searchable, category-filterable directory of all **19 free functional PDF tools** clearly badged as `Local` or `Online AI`.
4. **Scanner** — CameraX live capture & Photo Picker import, Document/ID Card/Book/Business Card modes, crop framing, rotation, multi-page reorder/remove, and Color/Enhanced/Grayscale/B&W filters.
5. **AI Assistant** — Optional Gemini-powered Summarize, Ask PDF, Explain, Extract Info, Translate, and Structured Notes with explicit per-document consent + offline local fallback.
6. **Settings** — Theme, Default Reader Mode, Language, Default Save Location, Storage Information & Cache Clear, Privacy & Security Guarantee, and About PaperPilot.

## 19 Functional PDF Tools

1. PDF Reader (with reading-position persistence, bookmarks, Fit Width/Page, Dark Reading, Read Aloud & Android Print)
2. PDF Editor (add formatted text, find/replace stream text, insert/rotate images, hyperlinks, undo/redo, Save As)
3. Annotate PDF (highlight, underline, strikethrough, pen/freehand, sticky notes, text comments, shapes, arrows, stamps)
4. Organize Pages (reorder, rotate CW/CCW, delete, extract, insert blank page, crop)
5. Merge PDF
6. Split PDF (page ranges, individual pages, equal sections, max file size)
7. Compress PDF (Small File, Balanced, High Quality / Custom + integrity check & repair)
8. Convert PDF (PDF ↔ DOCX, XLSX, PPTX, JPG, PNG, Text, HTML, PDF/A-1b)
9. Scan to PDF
10. OCR (on-device ML Kit text recognition, searchable PDF & `.txt` export)
11. Create Fillable Forms (Text, Multiline, Checkbox, Radio, Dropdown, Date + Fill & Save AcroForm values — zero signature fields)
12. Protect PDF (AES-128 encryption, permissions, unlock, metadata scrub)
13. Redact PDF (permanent content-stream removal, metadata scrub & zero-match verification audit)
14. Watermark & Page Number (text watermarks, opacity, size, rotation, page numbers, Bates numbers, headers & footers)
15. Compare PDF (page count, text diff, visual pixel diff % & summary PDF report)
16. AI PDF Assistant (optional Online AI with explicit consent + offline analyzer)
17. Local File Manager
18. Batch Processing (merge, compress, convert, watermark, rotate 90°, page numbers, rename, PNG, OCR + retry failed)
19. PDF Templates (all 8 categories: Letters, Applications, Business Forms, Invoice Templates, Reports, Personal Documents, Checklists, Blank PDF Templates)

## Documentation

- [Master Test Report & Tool Checklist](docs/TOOL_CHECKLIST.md)
- [Library & Licensing Report](docs/LIBRARY_LICENSING_REPORT.md)
- [Architecture Specification](docs/ARCHITECTURE.md)
- [Privacy & Security Specification](docs/PRIVACY.md)
