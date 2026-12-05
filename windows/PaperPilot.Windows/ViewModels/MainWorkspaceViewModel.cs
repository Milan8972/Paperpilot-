using System.Collections.ObjectModel;
using System.IO;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using PaperPilot.Windows.Models;
using PaperPilot.Windows.Services;

namespace PaperPilot.Windows.ViewModels;

public partial class MainWorkspaceViewModel : ObservableObject
{
    private readonly IPdfEngineService _pdfEngine;

    public ObservableCollection<OpenDocumentTab> OpenTabs { get; } = new();
    public ObservableCollection<PdfToolDefinition> Tools { get; } = new()
    {
        new("reader", "PDF Reader", "Multi-tab viewing, zoom, search & bookmarks", PdfToolCategory.ReadAndEdit, "Offline"),
        new("editor", "PDF Editor", "Text boxes, fonts, images, links & headers", PdfToolCategory.ReadAndEdit, "Offline"),
        new("annotate", "PDF Annotation", "Highlight, sticky notes, ink & stamps", PdfToolCategory.ReadAndEdit, "Offline"),
        new("organize", "Organize Pages", "Reorder, rotate, crop & extract pages", PdfToolCategory.OrganizeAndDesign, "Offline"),
        new("merge", "Merge PDF", "Combine multiple PDFs cleanly", PdfToolCategory.OrganizeAndDesign, "Offline"),
        new("split", "Split PDF", "Split by range, equal parts or single pages", PdfToolCategory.OrganizeAndDesign, "Offline"),
        new("compress", "Compress PDF", "Reduce file size & validate integrity", PdfToolCategory.OrganizeAndDesign, "Offline"),
        new("convert", "Convert PDF", "PDF <-> DOCX, XLSX, PPTX, JPG, PNG, PDF/A", PdfToolCategory.ConvertAndOcr, "Offline"),
        new("scan", "Scan PDF", "Camera & image import with auto enhancement", PdfToolCategory.ConvertAndOcr, "Offline"),
        new("ocr", "OCR Recognition", "Searchable text layer & table extraction", PdfToolCategory.ConvertAndOcr, "Offline"),
        new("fill_sign", "Fill & Sign", "Fill forms, draw signatures & dates", PdfToolCategory.FormsAndSecurity, "Local"),
        new("bulk_sign", "Bulk PDF Signature", "Upload multiple PDFs, draw/type/upload signature & sign in bulk", PdfToolCategory.FormsAndSecurity, "Local"),
        new("create_form", "Create Form", "Text, checkbox, radio & dropdown fields", PdfToolCategory.FormsAndSecurity, "Local"),
        new("protect", "Protect PDF", "AES encryption, permissions & metadata scrub", PdfToolCategory.FormsAndSecurity, "Local"),
        new("redact", "Redact PDF", "Permanent underlying content removal", PdfToolCategory.FormsAndSecurity, "Local"),
        new("watermark", "Watermark & Numbers", "Text/image watermarks, page & Bates numbers", PdfToolCategory.OrganizeAndDesign, "Local"),
        new("compare", "Compare PDF", "Text & visual diff with Change Report", PdfToolCategory.ReadAndEdit, "Local"),
        new("ai", "AI Assistant", "Online AI assistant with local offline fallback", PdfToolCategory.AiFilesAndBatch, "Online+Offline"),
        new("local_files", "Local File Manager", "Local folders, recent, starred, copy, rename & export", PdfToolCategory.AiFilesAndBatch, "Local"),
        new("batch", "Batch Processing", "Multi-file merge, compress, watermark & OCR", PdfToolCategory.AiFilesAndBatch, "Local"),
        new("templates", "Templates", "Invoice, Report, Resume, Agreement & Forms", PdfToolCategory.AiFilesAndBatch, "Local")
    };

    [ObservableProperty]
    private OpenDocumentTab? _activeTab;

    [ObservableProperty]
    private bool _isDarkTheme;

    [ObservableProperty]
    private bool _isBusy;

    [ObservableProperty]
    private string _statusMessage = "Local Document Workspace Ready — Guest Mode (No Login Required) • Online AI Available.";

    public MainWorkspaceViewModel(IPdfEngineService pdfEngine)
    {
        _pdfEngine = pdfEngine;
    }

    public async Task OpenFileAsync(string filePath)
    {
        try
        {
            IsBusy = true;
            StatusMessage = $"Validating {Path.GetFileName(filePath)}...";
            var tab = await _pdfEngine.InspectDocumentAsync(filePath);
            var existing = OpenTabs.FirstOrDefault(t => string.Equals(t.FilePath, filePath, StringComparison.OrdinalIgnoreCase));
            if (existing is not null)
            {
                ActiveTab = existing;
            }
            else
            {
                OpenTabs.Add(tab);
                ActiveTab = tab;
            }
            StatusMessage = $"Opened {tab.FileName} ({tab.PageCount} page(s)) — original file preserved.";
        }
        catch (Exception ex)
        {
            StatusMessage = $"Error opening PDF: {ex.Message}";
        }
        finally
        {
            IsBusy = false;
        }
    }

    public async Task MergeOpenTabsToPathAsync(string outputPath)
    {
        if (OpenTabs.Count < 2)
        {
            StatusMessage = "Open at least 2 PDF tabs to merge them.";
            return;
        }
        try
        {
            IsBusy = true;
            var result = await _pdfEngine.MergeAsync(OpenTabs.Select(t => t.FilePath).ToList(), outputPath);
            StatusMessage = result.Message;
            if (result.Success && result.OutputPath is not null)
            {
                await OpenFileAsync(result.OutputPath);
            }
        }
        finally
        {
            IsBusy = false;
        }
    }

    [RelayCommand]
    public async Task ScrubActiveMetadataAsync()
    {
        if (ActiveTab is null) return;
        var outPath = Path.Combine(
            Path.GetDirectoryName(ActiveTab.FilePath) ?? Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments),
            $"{Path.GetFileNameWithoutExtension(ActiveTab.FilePath)}_clean.pdf"
        );
        try
        {
            IsBusy = true;
            var result = await _pdfEngine.ScrubMetadataAsync(ActiveTab.FilePath, outPath);
            StatusMessage = result.Message;
        }
        finally
        {
            IsBusy = false;
        }
    }

    [RelayCommand]
    public void CloseTab(OpenDocumentTab? tab)
    {
        if (tab is null) return;
        OpenTabs.Remove(tab);
        if (ActiveTab == tab) ActiveTab = OpenTabs.Count > 0 ? OpenTabs[^1] : null;
    }

    [RelayCommand]
    public void ToggleTheme() => IsDarkTheme = !IsDarkTheme;
}
