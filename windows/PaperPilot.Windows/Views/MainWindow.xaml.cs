using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using PaperPilot.Windows.Services;
using PaperPilot.Windows.ViewModels;
using Windows.ApplicationModel.DataTransfer;
using Windows.Storage;
using Windows.Storage.Pickers;
using WinRT.Interop;

namespace PaperPilot.Windows.Views;

public sealed partial class MainWindow : Window
{
    public MainWorkspaceViewModel ViewModel { get; }

    public MainWindow()
    {
        ViewModel = new MainWorkspaceViewModel(new LocalWindowsPdfEngineService());
        InitializeComponent();
        ViewModel.PropertyChanged += (_, _) => UpdateInspectorUi();
    }

    private void UpdateInspectorUi()
    {
        StatusText.Text = ViewModel.StatusMessage;
        var tab = ViewModel.ActiveTab;
        if (tab is null) return;
        ActiveDocTitle.Text = tab.FileName;
        ActiveDocPreview.Text = string.IsNullOrWhiteSpace(tab.ExtractedPreviewText)
            ? "(Scanned or non-text PDF — run OCR to extract selectable text.)"
            : tab.ExtractedPreviewText;
        InspectorStats.Text = $"Path: {tab.FilePath}\nPages: {tab.PageCount}\nSize: {tab.FileSizeBytes:N0} bytes\nEncrypted: {(tab.IsEncrypted ? "Yes" : "No")}";
    }

    private async void OpenPdf_Click(object sender, RoutedEventArgs e)
    {
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".pdf");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var files = await picker.PickMultipleFilesAsync();
        if (files is null) return;
        foreach (var file in files)
        {
            await ViewModel.OpenFileAsync(file.Path);
        }
    }

    private async void MergeTabs_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel.OpenTabs.Count < 2)
        {
            StatusText.Text = "Open at least 2 PDF tabs to merge them.";
            return;
        }
        var savePicker = new FileSavePicker { SuggestedFileName = "PaperPilot_Merged" };
        savePicker.FileTypeChoices.Add("PDF Document", new List<string> { ".pdf" });
        InitializeWithWindow.Initialize(savePicker, WindowNative.GetWindowHandle(this));
        var dest = await savePicker.PickSaveFileAsync();
        if (dest is null) return;
        await ViewModel.MergeOpenTabsToPathAsync(dest.Path);
    }

    private async void ScrubMetadata_Click(object sender, RoutedEventArgs e)
    {
        await ViewModel.ScrubActiveMetadataAsync();
    }

    private void RibbonTab_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string tag)
        {
            StatusText.Text = $"Active ribbon section: {tag} (Local offline engine ready)";
        }
    }

    private void TabsList_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (sender is ListView lv && lv.SelectedItem is Models.OpenDocumentTab tab)
        {
            ViewModel.ActiveTab = tab;
        }
    }

    private void RootGrid_DragOver(object sender, DragEventArgs e)
    {
        e.AcceptedOperation = DataPackageOperation.Copy;
    }

    private async void RootGrid_Drop(object sender, DragEventArgs e)
    {
        if (!e.DataView.Contains(StandardDataFormats.StorageItems)) return;
        var items = await e.DataView.GetStorageItemsAsync();
        foreach (var item in items.OfType<StorageFile>())
        {
            if (item.FileType.Equals(".pdf", StringComparison.OrdinalIgnoreCase))
            {
                await ViewModel.OpenFileAsync(item.Path);
            }
        }
    }
}
