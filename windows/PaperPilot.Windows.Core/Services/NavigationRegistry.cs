using System;
using System.Collections.Generic;
using System.Linq;
using PaperPilot.Windows.Models;

namespace PaperPilot.Windows.Services;

/// <summary>
/// Central registry mapping every visible navigation item, quick action, PDF tool, and editor
/// studio action in PaperPilot Windows so zero dead buttons exist and automated tests can assert
/// 100% route & handler coverage.
/// </summary>
public static class NavigationRegistry
{
    public static IReadOnlyList<NavigationRegistryEntry> AllEntries { get; } = new[]
    {
        // Primary Sidebar Sections
        new NavigationRegistryEntry("nav_home", "Home", "\uE80F", "Home", "Sidebar", false, "PaperPilot dashboard, quick actions, storage & recent activity"),
        new NavigationRegistryEntry("nav_all_docs", "All Documents", "\uE8A5", "AllDocuments", "Sidebar", false, "Browse, search, sort and manage local PDF documents"),
        new NavigationRegistryEntry("nav_recent", "Recent", "\uE823", "Recent", "Sidebar", false, "Recently opened and processed PDF files"),
        new NavigationRegistryEntry("nav_favorites", "Favorites", "\uE734", "Favorites", "Sidebar", false, "Starred local PDF documents"),
        new NavigationRegistryEntry("nav_pdf_tools", "PDF Tools", "\uE90F", "PdfTools", "Sidebar", false, "All local PDF tools categorized by workflow"),
        new NavigationRegistryEntry("nav_editor", "PDF Editor", "\uE70F", "Workspace", "Sidebar", false, "Interactive PDF viewer, text/image editor, annotations & forms"),
        new NavigationRegistryEntry("nav_batch", "Batch Processing", "\uE8F9", "Batch", "Sidebar", false, "Dedicated multi-file batch queue with pause, cancel & retry"),
        new NavigationRegistryEntry("nav_settings", "Settings", "\uE713", "Settings", "Sidebar", false, "Theme, default output folder, OCR language & local storage"),
        new NavigationRegistryEntry("nav_help", "Help & Support", "\uE897", "Help", "Sidebar", false, "Keyboard shortcuts, offline privacy guide & diagnostics"),

        // Quick Actions (Home Dashboard 2x5 Grid)
        new NavigationRegistryEntry("qa_read", "Read PDF", "\uE736", "read", "QuickAction", false, "Open and view PDF with thumbnails, zoom, search & Read Aloud"),
        new NavigationRegistryEntry("qa_edit", "Edit PDF", "\uE70F", "edit", "QuickAction", false, "Click & edit existing PDF text, add styled text & insert images"),
        new NavigationRegistryEntry("qa_merge", "Merge PDF", "\uE8FD", "merge", "QuickAction", false, "Combine multiple PDF documents into one"),
        new NavigationRegistryEntry("qa_split", "Split PDF", "\uE8C6", "split", "QuickAction", false, "Extract or split page ranges into new PDFs"),
        new NavigationRegistryEntry("qa_compress", "Compress PDF", "\uE73F", "compress", "QuickAction", false, "Optimize PDF size with Low, Medium, or High presets"),
        new NavigationRegistryEntry("qa_convert", "Convert PDF", "\uE8AB", "convert", "QuickAction", false, "Convert PDF ↔ DOCX, XLSX, PPTX, TXT, RTF, HTML & images"),
        new NavigationRegistryEntry("qa_scan_ocr", "Scan & OCR", "\uE722", "scan_ocr", "QuickAction", false, "Scan images to PDF, offline Windows OCR & Searchable PDF"),
        new NavigationRegistryEntry("qa_sign_fill", "Sign & Fill", "\uEE56", "sign_fill", "QuickAction", false, "Draw, Type, Upload PNG/JPG signature or X.509 certificate sign"),
        new NavigationRegistryEntry("qa_protect", "Protect PDF", "\uE72E", "protect", "QuickAction", false, "Encrypt, unlock, redact permanently & edit PDF metadata"),
        new NavigationRegistryEntry("qa_compare", "Compare PDF", "\uE9A1", "compare", "QuickAction", false, "Compare two PDFs with line-level additions/deletions report"),

        // Dedicated Studios & Workspace Actions
        new NavigationRegistryEntry("studio_signature", "Signature Studio", "\uEE56", "signature_studio", "Workspace", true, "Draw, Type, Upload PNG/JPG signature, Saved library & X.509 Certs"),
        new NavigationRegistryEntry("studio_text_edit", "Text Content Editor", "\uE8D2", "text_editor", "Workspace", true, "Select & edit existing PDF text blocks or add formatted text"),
        new NavigationRegistryEntry("studio_image_insert", "Insert Image", "\uEB9F", "insert_image", "Workspace", true, "Upload PNG/JPG/BMP image with crop, resize, rotate & opacity"),
        new NavigationRegistryEntry("studio_annotations", "Annotations & Drawing", "\uE7E6", "annotate", "Workspace", true, "Highlight, underline, strikethrough, pen, shapes, notes & stamps"),
        new NavigationRegistryEntry("studio_page_ops", "Page Management", "\uE8A9", "organize", "Workspace", true, "Delete, insert, replace, duplicate, reverse, crop, resize & Bates"),
        new NavigationRegistryEntry("studio_acroforms", "Interactive Forms", "\uE9D5", "create_form", "Workspace", false, "Create, inspect, fill, JSON export/import & flatten AcroForms"),
        new NavigationRegistryEntry("studio_searchable_ocr", "Searchable OCR PDF", "\uE8C1", "ocr_searchable", "Workspace", true, "Run offline Windows OCR across all pages & embed invisible text layer"),
        new NavigationRegistryEntry("studio_metadata_sec", "Security & Metadata", "\uE72E", "security_meta", "Workspace", true, "Encrypt, authorized unlock, redact & edit PDF metadata"),
        new NavigationRegistryEntry("studio_bookmarks_attach", "Bookmarks, Links & Files", "\uE723", "bookmarks_attachments", "Workspace", true, "Edit outline bookmarks, web hyperlinks & embedded file attachments"),
        new NavigationRegistryEntry("studio_read_aloud", "Read Aloud", "\uE767", "read_aloud", "Workspace", true, "Offline Windows speech synthesis for active PDF page")
    };

    public static bool IsActionAvailable(string controlId, bool hasActiveDocument)
    {
        var entry = AllEntries.FirstOrDefault(e => string.Equals(e.ControlId, controlId, StringComparison.OrdinalIgnoreCase));
        if (entry is null) return false;
        return !entry.RequiresActiveDocument || hasActiveDocument;
    }

    public static (bool IsValid, IReadOnlyList<string> Issues) ValidateIntegrity()
    {
        var issues = new List<string>();
        var ids = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        foreach (var entry in AllEntries)
        {
            if (string.IsNullOrWhiteSpace(entry.ControlId))
                issues.Add("Entry found with empty ControlId.");
            else if (!ids.Add(entry.ControlId))
                issues.Add($"Duplicate ControlId '{entry.ControlId}'.");

            if (string.IsNullOrWhiteSpace(entry.Label))
                issues.Add($"Entry '{entry.ControlId}' has empty Label.");

            if (entry.Category == "Sidebar" && !NavigationCoordinator.ValidSections.Contains(entry.SectionOrToolId))
                issues.Add($"Sidebar entry '{entry.ControlId}' points to unknown section '{entry.SectionOrToolId}'.");
        }

        return (issues.Count == 0, issues);
    }
}
