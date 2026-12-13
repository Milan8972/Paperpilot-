using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using Microsoft.UI;
using Microsoft.UI.Input;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Imaging;
using Microsoft.UI.Xaml.Shapes;
using PaperPilot.Windows.Models;
using Windows.Storage.Pickers;
using Windows.System;
using Windows.UI.Core;
using WinRT.Interop;
using Color = Windows.UI.Color;
using Path = System.IO.Path;

namespace PaperPilot.Windows.Views;

/// <summary>
/// Interactive PDF Editor, Text-Block Overlay + Dark Formatting Toolbar, Page Thumbnails,
/// Image Insertion, Rich Annotations, Full Page Management, Bidirectional Conversions,
/// Searchable OCR PDF, Real Interactive AcroForms, Metadata, Unlock, Bookmarks, Hyperlinks,
/// Attachments, and Read Aloud.
/// </summary>
public sealed partial class MainWindow
{
    private bool _isTextEditMode;
    private bool _showRulerGrid;
    private bool _isFullscreen;
    private bool _isReadingAloud;
    private double _lastRenderedPageW = 595;
    private double _lastRenderedPageH = 842;
    private double _lastDisplayW = 595;
    private double _lastDisplayH = 842;
    private PdfPageTextLayout? _currentPageLayout;
    private PdfTextBlock? _selectedTextBlock;

    // Text formatting toolbar state
    private string _fmtFontFamily = "Segoe UI";
    private double _fmtFontSize = 13.0;
    private bool _fmtBold;
    private bool _fmtItalic;
    private bool _fmtUnderline;
    private bool _fmtStrikethrough;
    private string _fmtTextColorHex = "#111827";
    private string? _fmtHighlightHex;
    private PdfTextAlignment _fmtAlignment = PdfTextAlignment.Left;
    private double _fmtRotation;
    private double _fmtCharSpacing = 0.0;
    private double _fmtLineSpacing = 1.25;

    // Find Next / Prev state
    private List<int> _findMatchPages = new();
    private int _findMatchIndex = -1;

    // ==================== VIEWER ENHANCEMENTS (FIT, WHEEL ZOOM, FULLSCREEN, GRID, THUMBNAILS, READ ALOUD) ====================

    private async void FitWidth_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel.ActiveTab is null || _lastRenderedPageW <= 1) return;
        double avail = Math.Max(360, WorkspaceImageScroll.ActualWidth - 52);
        _zoomFactor = Math.Clamp(Math.Round(avail / _lastRenderedPageW, 2), 0.35, 3.0);
        await RenderActivePageAsync();
    }

    private async void FitPage_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel.ActiveTab is null || _lastRenderedPageW <= 1 || _lastRenderedPageH <= 1) return;
        double availW = Math.Max(320, WorkspaceImageScroll.ActualWidth - 52);
        double availH = Math.Max(320, WorkspaceImageScroll.ActualHeight - 52);
        double scale = Math.Min(availW / _lastRenderedPageW, availH / _lastRenderedPageH);
        _zoomFactor = Math.Clamp(Math.Round(scale, 2), 0.35, 3.0);
        await RenderActivePageAsync();
    }

    private async void WorkspaceImageScroll_PointerWheelChanged(object sender, PointerRoutedEventArgs e)
    {
        if (ViewModel.ActiveTab is null) return;
        var ctrlState = InputKeyboardSource.GetKeyStateForCurrentThread(VirtualKey.Control);
        if (!ctrlState.HasFlag(CoreVirtualKeyStates.Down)) return;

        int delta = e.GetCurrentPoint(WorkspaceImageScroll).Properties.MouseWheelDelta;
        _zoomFactor = Math.Clamp(Math.Round(_zoomFactor + (delta > 0 ? 0.15 : -0.15), 2), 0.35, 3.0);
        e.Handled = true;
        await RenderActivePageAsync();
    }

    private void ToggleFullscreen_Click(object sender, RoutedEventArgs e)
    {
        if (_appWindow is null) return;
        _isFullscreen = !_isFullscreen;
        _appWindow.SetPresenter(_isFullscreen ? AppWindowPresenterKind.FullScreen : AppWindowPresenterKind.Overlapped);
        FullscreenBtn.Content = _isFullscreen ? "Exit Full" : "Full Screen";
    }

    private void ToggleRulerGrid_Click(object sender, RoutedEventArgs e)
    {
        _showRulerGrid = !_showRulerGrid;
        DrawEditorCanvasOverlay();
    }

    private void ToggleThumbnails_Click(object sender, RoutedEventArgs e)
    {
        bool show = WorkspaceThumbnailsPane.Visibility == Visibility.Collapsed;
        WorkspaceThumbnailsPane.Visibility = show ? Visibility.Visible : Visibility.Collapsed;
        if (show) _ = RefreshPageThumbnailsAndBookmarksAsync();
    }

    private async Task RefreshPageThumbnailsAndBookmarksAsync()
    {
        var tab = ViewModel.ActiveTab;
        if (tab is null) return;

        ThumbnailsStack.Children.Clear();
        int maxThumbs = Math.Min(tab.PageCount, 30);
        for (int p = 1; p <= maxThumbs; p++)
        {
            int pageNum = p;
            var btn = new Button
            {
                HorizontalAlignment = HorizontalAlignment.Stretch,
                Padding = new Thickness(6),
                Margin = new Thickness(0, 0, 0, 6),
                BorderBrush = new SolidColorBrush(pageNum == _currentPage ? Color.FromArgb(255, 22, 119, 242) : Color.FromArgb(80, 148, 163, 184)),
                BorderThickness = new Thickness(pageNum == _currentPage ? 2 : 1),
                CornerRadius = new CornerRadius(6)
            };

            var stack = new StackPanel { Spacing = 4, HorizontalAlignment = HorizontalAlignment.Center };
            var img = new Image { Width = 86, Height = 112, Stretch = Stretch.Uniform };
            stack.Children.Add(img);
            stack.Children.Add(new TextBlock { Text = $"Page {pageNum}", FontSize = 11, HorizontalAlignment = HorizontalAlignment.Center });
            btn.Content = stack;
            btn.Click += async (_, _) =>
            {
                _currentPage = pageNum;
                await RenderActivePageAsync();
            };
            ThumbnailsStack.Children.Add(btn);

            try
            {
                img.Source = await _renderer.RenderThumbnailAsync(tab.FilePath, pageNum, 120);
            }
            catch { }
        }

        try
        {
            var bookmarks = await ViewModel.PdfEngine.ReadBookmarksAsync(tab.FilePath);
            BookmarksStack.Children.Clear();
            if (bookmarks.Count == 0)
            {
                BookmarksStack.Children.Add(new TextBlock { Text = "No bookmarks yet.", FontSize = 11, Opacity = 0.7 });
            }
            else
            {
                foreach (var bm in bookmarks)
                {
                    var bmBtn = new Button
                    {
                        Content = $"• {bm.Title} (p.{bm.PageNumber})",
                        HorizontalAlignment = HorizontalAlignment.Stretch,
                        HorizontalContentAlignment = HorizontalAlignment.Left,
                        Padding = new Thickness(6, 4, 6, 4),
                        FontSize = 11.5
                    };
                    bmBtn.Click += async (_, _) =>
                    {
                        _currentPage = Math.Clamp(bm.PageNumber, 1, tab.PageCount);
                        await RenderActivePageAsync();
                    };
                    BookmarksStack.Children.Add(bmBtn);
                }
            }
        }
        catch { }
    }

    private async void FindNextInPdf_Click(object sender, RoutedEventArgs e)
    {
        if (_findMatchPages.Count == 0) { FindInPdf_Click(sender, e); return; }
        _findMatchIndex = (_findMatchIndex + 1) % _findMatchPages.Count;
        _currentPage = _findMatchPages[_findMatchIndex];
        FindInPdfResultText.Text = $"Match {_findMatchIndex + 1}/{_findMatchPages.Count} (Page {_currentPage})";
        await RenderActivePageAsync();
    }

    private async void FindPrevInPdf_Click(object sender, RoutedEventArgs e)
    {
        if (_findMatchPages.Count == 0) { FindInPdf_Click(sender, e); return; }
        _findMatchIndex = (_findMatchIndex - 1 + _findMatchPages.Count) % _findMatchPages.Count;
        _currentPage = _findMatchPages[_findMatchIndex];
        FindInPdfResultText.Text = $"Match {_findMatchIndex + 1}/{_findMatchPages.Count} (Page {_currentPage})";
        await RenderActivePageAsync();
    }

    private async void ReadAloud_Click(object sender, RoutedEventArgs e)
    {
        if (_isReadingAloud)
        {
            _renderer.StopReadAloud();
            _isReadingAloud = false;
            ReadAloudBtn.Content = "Read Aloud";
            return;
        }
        if (!TryGetActiveTab("read aloud", out var tab)) return;
        string text = await ViewModel.PdfEngine.ExtractPageTextAsync(tab.FilePath, _currentPage);
        if (string.IsNullOrWhiteSpace(text))
        {
            ToolResultOutputText.Text = "No selectable text on this page for Read Aloud. Run Offline OCR first.";
            return;
        }
        try
        {
            _isReadingAloud = true;
            ReadAloudBtn.Content = "Stop Audio";
            await _renderer.ReadAloudAsync(text);
        }
        catch (Exception ex)
        {
            _isReadingAloud = false;
            ReadAloudBtn.Content = "Read Aloud";
            ToolResultOutputText.Text = $"Read Aloud error: {ex.Message}";
        }
    }

    // ==================== INTERACTIVE CLICK-TO-EDIT TEXT OVERLAY + DARK CONTEXTUAL TOOLBAR ====================

    private async void ToggleTextEditMode_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("edit PDF text", out _)) return;
        _isTextEditMode = !_isTextEditMode;
        DarkFormattingToolbar.Visibility = _isTextEditMode ? Visibility.Visible : Visibility.Collapsed;
        ToggleTextEditBtn.Content = _isTextEditMode ? "Exit Text Edit" : "Edit Text Mode";
        _selectedTextBlock = null;
        if (_isTextEditMode)
        {
            await RefreshCurrentPageTextBlocksAsync();
        }
        else
        {
            ScannedPageBanner.Visibility = Visibility.Collapsed;
            DrawEditorCanvasOverlay();
        }
    }

    private async Task RefreshCurrentPageTextBlocksAsync()
    {
        var tab = ViewModel.ActiveTab;
        if (tab is null || !_isTextEditMode) return;
        try
        {
            _currentPageLayout = await ViewModel.PdfEngine.ExtractPageTextBlocksAsync(tab.FilePath, _currentPage);
            ScannedPageBanner.Visibility = _currentPageLayout.IsLikelyScanned ? Visibility.Visible : Visibility.Collapsed;
            DrawEditorCanvasOverlay();
        }
        catch (Exception ex)
        {
            ToolResultOutputText.Text = $"Text layout scan note: {ex.Message}";
        }
    }

    private void DrawEditorCanvasOverlay()
    {
        if (WorkspacePageOverlayCanvas is null) return;
        WorkspacePageOverlayCanvas.Children.Clear();
        WorkspacePageOverlayCanvas.Width = _lastDisplayW;
        WorkspacePageOverlayCanvas.Height = _lastDisplayH;

        if (_showRulerGrid && _lastDisplayW > 0 && _lastDisplayH > 0)
        {
            var gridBrush = new SolidColorBrush(Color.FromArgb(45, 22, 119, 242));
            for (double gx = 36; gx < _lastDisplayW; gx += 36)
                WorkspacePageOverlayCanvas.Children.Add(new Line { X1 = gx, Y1 = 0, X2 = gx, Y2 = _lastDisplayH, Stroke = gridBrush, StrokeThickness = 0.7 });
            for (double gy = 36; gy < _lastDisplayH; gy += 36)
                WorkspacePageOverlayCanvas.Children.Add(new Line { X1 = 0, Y1 = gy, X2 = _lastDisplayW, Y2 = gy, Stroke = gridBrush, StrokeThickness = 0.7 });
        }

        if (!_isTextEditMode || _currentPageLayout is null || _lastRenderedPageW <= 0 || _lastRenderedPageH <= 0)
            return;

        double scaleX = _lastDisplayW / _lastRenderedPageW;
        double scaleY = _lastDisplayH / _lastRenderedPageH;

        foreach (var blk in _currentPageLayout.Blocks)
        {
            bool isSelected = _selectedTextBlock?.Id == blk.Id;
            double left = blk.LeftPt * scaleX;
            double top = blk.TopPt * scaleY;
            double width = Math.Max(22, blk.WidthPt * scaleX);
            double height = Math.Max(14, blk.HeightPt * scaleY);

            var border = new Border
            {
                Width = width + 6,
                Height = height + 4,
                BorderBrush = new SolidColorBrush(isSelected ? Color.FromArgb(255, 22, 119, 242) : Color.FromArgb(140, 56, 189, 248)),
                BorderThickness = new Thickness(isSelected ? 2.0 : 1.0),
                Background = new SolidColorBrush(isSelected ? Color.FromArgb(40, 22, 119, 242) : Color.FromArgb(14, 56, 189, 248)),
                CornerRadius = new CornerRadius(3),
                Tag = blk
            };
            ToolTipService.SetToolTip(border, $"Click to edit: {blk.Text}");
            border.Tapped += (_, _) => SelectTextBlockForEditing(blk);

            Canvas.SetLeft(border, Math.Max(0, left - 3));
            Canvas.SetTop(border, Math.Max(0, top - 2));
            WorkspacePageOverlayCanvas.Children.Add(border);

            if (isSelected)
            {
                // Left & right circular blue selection handles inspired by reference editor screenshot
                AddSelectionHandle(Math.Max(0, left - 8), top + height / 2.0 - 6);
                AddSelectionHandle(left + width + 2, top + height / 2.0 - 6);
            }
        }
    }

    private void AddSelectionHandle(double x, double y)
    {
        var handle = new Ellipse
        {
            Width = 12,
            Height = 12,
            Fill = new SolidColorBrush(Color.FromArgb(255, 22, 119, 242)),
            Stroke = new SolidColorBrush(Colors.White),
            StrokeThickness = 1.5
        };
        Canvas.SetLeft(handle, x);
        Canvas.SetTop(handle, y);
        WorkspacePageOverlayCanvas.Children.Add(handle);
    }

    private void SelectTextBlockForEditing(PdfTextBlock block)
    {
        _selectedTextBlock = block;
        _fmtFontSize = Math.Clamp(block.FontSizePt, 8.0, 72.0);
        EditOverlayTextBox.Text = block.Text;
        FmtFontSizeText.Text = $"{_fmtFontSize:0}pt";
        ToolResultOutputText.Text = $"Selected block on page {block.PageNumber} ({block.FontName}, {block.FontSizePt:0.#}pt). Modify text or formatting above and click Apply.";
        DrawEditorCanvasOverlay();
    }

    private void FmtFontFamily_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (FmtFontFamilyCombo?.SelectedItem is ComboBoxItem item && item.Content is string fam)
            _fmtFontFamily = fam;
    }

    private void FmtDecreaseFont_Click(object sender, RoutedEventArgs e)
    {
        _fmtFontSize = Math.Max(6.0, _fmtFontSize - 1.0);
        FmtFontSizeText.Text = $"{_fmtFontSize:0}pt";
    }

    private void FmtIncreaseFont_Click(object sender, RoutedEventArgs e)
    {
        _fmtFontSize = Math.Min(72.0, _fmtFontSize + 1.0);
        FmtFontSizeText.Text = $"{_fmtFontSize:0}pt";
    }

    private void FmtToggleBold_Click(object sender, RoutedEventArgs e) { _fmtBold = !_fmtBold; UpdateFmtButtons(); }
    private void FmtToggleItalic_Click(object sender, RoutedEventArgs e) { _fmtItalic = !_fmtItalic; UpdateFmtButtons(); }
    private void FmtToggleUnderline_Click(object sender, RoutedEventArgs e) { _fmtUnderline = !_fmtUnderline; UpdateFmtButtons(); }
    private void FmtToggleStrike_Click(object sender, RoutedEventArgs e) { _fmtStrikethrough = !_fmtStrikethrough; UpdateFmtButtons(); }

    private void FmtToggleHighlight_Click(object sender, RoutedEventArgs e)
    {
        _fmtHighlightHex = _fmtHighlightHex is null ? "#FEF08A" : null;
        UpdateFmtButtons();
    }

    private void FmtColor_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (FmtColorCombo?.SelectedItem is ComboBoxItem item && item.Tag is string hex)
            _fmtTextColorHex = hex;
    }

    private void FmtAlign_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string tag && Enum.TryParse<PdfTextAlignment>(tag, out var align))
        {
            _fmtAlignment = align;
            UpdateFmtButtons();
        }
    }

    private void FmtRotateText_Click(object sender, RoutedEventArgs e)
    {
        _fmtRotation = (_fmtRotation + 15) % 360;
        ToolResultOutputText.Text = $"Text rotation angle set to {_fmtRotation:0}°.";
    }

    private void FmtCharSpacing_Click(object sender, RoutedEventArgs e)
    {
        double[] presets = { 0.0, 0.5, 1.0, 2.0, -0.5 };
        int idx = Array.FindIndex(presets, p => Math.Abs(p - _fmtCharSpacing) < 0.01);
        _fmtCharSpacing = presets[(idx + 1) % presets.Length];
        UpdateFmtButtons();
        string sign = _fmtCharSpacing > 0 ? "+" : string.Empty;
        ToolResultOutputText.Text = $"Character spacing set to {sign}{_fmtCharSpacing:0.#}pt.";
    }

    private void UpdateFmtButtons()
    {
        SetPillActiveState(FmtBoldBtn, _fmtBold);
        SetPillActiveState(FmtItalicBtn, _fmtItalic);
        SetPillActiveState(FmtUnderlineBtn, _fmtUnderline);
        SetPillActiveState(FmtStrikeBtn, _fmtStrikethrough);
        SetPillActiveState(FmtHighlightBtn, _fmtHighlightHex is not null);
        SetPillActiveState(FmtAlignLeftBtn, _fmtAlignment == PdfTextAlignment.Left);
        SetPillActiveState(FmtAlignCenterBtn, _fmtAlignment == PdfTextAlignment.Center);
        SetPillActiveState(FmtAlignRightBtn, _fmtAlignment == PdfTextAlignment.Right);
        SetPillActiveState(FmtAlignJustifyBtn, _fmtAlignment == PdfTextAlignment.Justify);
        string sign = _fmtCharSpacing > 0 ? "+" : string.Empty;
        FmtCharSpacingBtn.Content = $"Sp {sign}{_fmtCharSpacing:0.#}pt";
        SetPillActiveState(FmtCharSpacingBtn, Math.Abs(_fmtCharSpacing) > 0.01);
    }

    private async void ApplyTextBlockEdit_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("apply text edit", out var tab)) return;
        string newText = EditOverlayTextBox.Text ?? string.Empty;
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "text_edited");

        await RunWithBusyAsync("Updating PDF text...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Edit PDF text");
            PdfOperationResult res;
            if (_selectedTextBlock is not null)
            {
                var req = new TextReplaceRequest(
                    PageNumber: _currentPage,
                    OriginalText: _selectedTextBlock.Text,
                    ReplacementText: newText,
                    TargetBlock: _selectedTextBlock,
                    FontFamily: _fmtFontFamily,
                    FontSizePt: _fmtFontSize,
                    IsBold: _fmtBold,
                    IsItalic: _fmtItalic,
                    IsUnderline: _fmtUnderline,
                    IsStrikethrough: _fmtStrikethrough,
                    TextColorHex: _fmtTextColorHex,
                    HighlightColorHex: _fmtHighlightHex,
                    Alignment: _fmtAlignment,
                    CharacterSpacingPt: _fmtCharSpacing,
                    LineSpacingMultiplier: _fmtLineSpacing,
                    RotationDegrees: _fmtRotation);
                res = await ViewModel.PdfEngine.ReplaceExistingTextAsync(tab.FilePath, req, outPath);
            }
            else
            {
                var addReq = new TextEditRequest(
                    PageNumber: _currentPage,
                    Text: newText,
                    XPt: 54,
                    YPt: 88,
                    BoxWidthPt: 460,
                    FontFamily: _fmtFontFamily,
                    FontSizePt: _fmtFontSize,
                    IsBold: _fmtBold,
                    IsItalic: _fmtItalic,
                    IsUnderline: _fmtUnderline,
                    IsStrikethrough: _fmtStrikethrough,
                    TextColorHex: _fmtTextColorHex,
                    HighlightColorHex: _fmtHighlightHex,
                    Alignment: _fmtAlignment,
                    CharacterSpacingPt: _fmtCharSpacing,
                    LineSpacingMultiplier: _fmtLineSpacing,
                    RotationDegrees: _fmtRotation);
                res = await ViewModel.PdfEngine.AddStyledTextAsync(tab.FilePath, addReq, outPath);
            }

            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                _selectedTextBlock = null;
                ViewModel.RecordOperationActivity("Edited", "Edited PDF Text", Path.GetFileName(res.OutputPath), res.Message, "\uE70F", "Amber");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
                await RefreshCurrentPageTextBlocksAsync();
            }
        });
    }

    private async void DeleteSelectedTextBlock_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("delete text", out var tab)) return;
        if (_selectedTextBlock is null)
        {
            ToolResultOutputText.Text = "Click a detected text block on the page first to delete it.";
            return;
        }
        if (!await ConfirmActionAsync("Delete Selected Text?", $"Remove \"{_selectedTextBlock.Text}\" from page {_currentPage}?", "Delete Text"))
            return;

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "text_deleted");
        await RunWithBusyAsync("Deleting text block...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Delete text");
            var req = new TextReplaceRequest(_currentPage, _selectedTextBlock.Text, string.Empty, _selectedTextBlock, DeleteOnly: true);
            var res = await ViewModel.PdfEngine.ReplaceExistingTextAsync(tab.FilePath, req, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                _selectedTextBlock = null;
                ViewModel.RecordOperationActivity("Edited", "Deleted PDF Text", Path.GetFileName(res.OutputPath), res.Message, "\uE74D", "Red");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
                await RefreshCurrentPageTextBlocksAsync();
            }
        });
    }

    // ==================== IMAGE INSERTION & ALL RICH ANNOTATIONS ====================

    private async void ToolInsertImage_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("insert an image", out var tab)) return;
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".png");
        picker.FileTypeFilter.Add(".jpg");
        picker.FileTypeFilter.Add(".jpeg");
        picker.FileTypeFilter.Add(".bmp");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var file = await picker.PickSingleFileAsync();
        if (file is null) return;

        var xBox = new TextBox { Header = "X Position (pt)", Text = "60" };
        var yBox = new TextBox { Header = "Y Position (pt)", Text = "120" };
        var wBox = new TextBox { Header = "Width (pt)", Text = "220" };
        var hBox = new TextBox { Header = "Height (pt)", Text = "150" };
        var rotBox = new TextBox { Header = "Rotation (°)", Text = "0" };
        var opSlider = new Slider { Header = "Opacity (%)", Minimum = 10, Maximum = 100, Value = 100 };

        var panel = new StackPanel { Spacing = 8, Width = 340 };
        panel.Children.Add(new TextBlock { Text = $"Image: {file.Name}", FontWeight = Microsoft.UI.Text.FontWeights.SemiBold });
        panel.Children.Add(xBox);
        panel.Children.Add(yBox);
        panel.Children.Add(wBox);
        panel.Children.Add(hBox);
        panel.Children.Add(rotBox);
        panel.Children.Add(opSlider);

        var dialog = new ContentDialog
        {
            Title = "Insert Image on PDF Page",
            Content = new ScrollViewer { Content = panel, MaxHeight = 420 },
            PrimaryButtonText = "Insert Image",
            CloseButtonText = "Cancel",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        if (await dialog.ShowAsync() != ContentDialogResult.Primary) return;

        var req = new ImageInsertRequest(
            PageNumber: _currentPage,
            ImagePath: file.Path,
            XPt: double.TryParse(xBox.Text, out var x) ? x : 60,
            YPt: double.TryParse(yBox.Text, out var y) ? y : 120,
            WidthPt: double.TryParse(wBox.Text, out var w) ? w : 220,
            HeightPt: double.TryParse(hBox.Text, out var h) ? h : 150,
            RotationDegrees: double.TryParse(rotBox.Text, out var rot) ? rot : 0,
            Opacity: opSlider.Value / 100.0);

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "image_added");
        await RunWithBusyAsync("Embedding image into PDF...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Insert image");
            var res = await ViewModel.PdfEngine.InsertImageAsync(tab.FilePath, req, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Edited", "Inserted Image", Path.GetFileName(res.OutputPath), res.Message, "\uEB9F", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolApplyRichAnnotation_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("add an annotation", out var tab)) return;
        string kindTag = (AnnotationKindCombo?.SelectedItem as ComboBoxItem)?.Tag?.ToString() ?? "Highlight";
        if (!Enum.TryParse<PdfAnnotationKind>(kindTag, out var kind)) kind = PdfAnnotationKind.Highlight;

        string note = string.IsNullOrWhiteSpace(EditOverlayTextBox.Text) ? $"{kind} annotation" : EditOverlayTextBox.Text.Trim();
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, kind.ToString().ToLowerInvariant());

        var req = new PdfAnnotationRequest(
            PageNumber: _currentPage,
            Kind: kind,
            Text: note,
            XPt: _selectedTextBlock?.LeftPt ?? 64,
            YPt: _selectedTextBlock?.TopPt ?? 140,
            WidthPt: _selectedTextBlock?.WidthPt ?? 220,
            HeightPt: _selectedTextBlock?.HeightPt ?? 42,
            ColorHex: _fmtHighlightHex ?? "#F59E0B",
            BorderColorHex: _fmtTextColorHex,
            Opacity: kind == PdfAnnotationKind.Highlight ? 0.42 : 0.9,
            StrokeThicknessPt: 2.2);

        await RunWithBusyAsync($"Applying {kind} annotation...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, $"Add {kind}");
            var res = await ViewModel.PdfEngine.AddRichAnnotationAsync(tab.FilePath, req, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Annotated", $"Added {kind}", Path.GetFileName(res.OutputPath), res.Message, "\uE7E6", "Amber");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    // ==================== FULL PAGE MANAGEMENT ====================

    private async void ToolDeleteCurrentPage_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("delete a page", out var tab)) return;
        if (!await ConfirmActionAsync("Delete Current Page?", $"Delete page {_currentPage} of {tab.PageCount} from '{tab.FileName}'? (Saved to a new file so your original stays safe.)", "Delete Page"))
            return;

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, $"del_p{_currentPage}");
        await RunWithBusyAsync("Deleting page...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Delete page");
            var res = await ViewModel.PdfEngine.DeletePagesAsync(tab.FilePath, new[] { _currentPage }, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Organized", "Deleted Page", Path.GetFileName(res.OutputPath), res.Message, "\uE74D", "Red");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolInsertBlankPage_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("insert a blank page", out var tab)) return;
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "blank_inserted");
        await RunWithBusyAsync("Inserting blank page...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Insert blank page");
            var res = await ViewModel.PdfEngine.InsertBlankPageAsync(tab.FilePath, _currentPage + 1, null, null, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Organized", "Inserted Blank Page", Path.GetFileName(res.OutputPath), res.Message, "\uE710", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolInsertFromPdf_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("insert pages from another PDF", out var tab)) return;
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".pdf");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var extra = await picker.PickSingleFileAsync();
        if (extra is null) return;

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "pages_inserted");
        await RunWithBusyAsync("Inserting PDF pages...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Insert PDF pages");
            var res = await ViewModel.PdfEngine.InsertPagesFromPdfAsync(tab.FilePath, extra.Path, _currentPage + 1, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Organized", "Inserted PDF Pages", Path.GetFileName(res.OutputPath), res.Message, "\uE8FD", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolDuplicatePage_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("duplicate current page", out var tab)) return;
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "duplicated");
        await RunWithBusyAsync("Duplicating page...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Duplicate page");
            var res = await ViewModel.PdfEngine.DuplicatePageAsync(tab.FilePath, _currentPage, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Organized", "Duplicated Page", Path.GetFileName(res.OutputPath), res.Message, "\uE8C8", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolReversePages_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("reverse page order", out var tab)) return;
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "reversed");
        await RunWithBusyAsync("Reversing page order...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Reverse pages");
            var res = await ViewModel.PdfEngine.ReversePagesAsync(tab.FilePath, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Organized", "Reversed Pages", Path.GetFileName(res.OutputPath), res.Message, "\uE8CB", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolHeaderFooterBates_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("add headers, footers, or Bates numbering", out var tab)) return;
        var headerBox = new TextBox { Header = "Header Text (supports {page} / {total})", Text = Path.GetFileNameWithoutExtension(tab.FileName) };
        var footerBox = new TextBox { Header = "Footer Text", Text = "Page {page} of {total}" };
        var batesCheck = new CheckBox { Content = "Add Bates Numbering", IsChecked = true };
        var batesPrefix = new TextBox { Header = "Bates Prefix", Text = "PP-" };
        var bgCheck = new CheckBox { Content = "Subtle Cream Page Tint Background", IsChecked = false };

        var stack = new StackPanel { Spacing = 8, Width = 340 };
        stack.Children.Add(headerBox);
        stack.Children.Add(footerBox);
        stack.Children.Add(batesCheck);
        stack.Children.Add(batesPrefix);
        stack.Children.Add(bgCheck);

        var dialog = new ContentDialog
        {
            Title = "Headers, Footers, Bates & Background",
            Content = stack,
            PrimaryButtonText = "Apply to All Pages",
            CloseButtonText = "Cancel",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        if (await dialog.ShowAsync() != ContentDialogResult.Primary) return;

        var req = new HeaderFooterBatesRequest(
            HeaderText: headerBox.Text,
            FooterText: footerBox.Text,
            AddBatesNumbering: batesCheck.IsChecked == true,
            BatesPrefix: string.IsNullOrWhiteSpace(batesPrefix.Text) ? "DOC-" : batesPrefix.Text.Trim(),
            BackgroundColorHex: bgCheck.IsChecked == true ? "#FEF9C3" : null);

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "styled_pages");
        await RunWithBusyAsync("Applying headers, footers & Bates...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Headers/Footers/Bates");
            var res = await ViewModel.PdfEngine.AddHeaderFooterBatesBackgroundAsync(tab.FilePath, req, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Organized", "Applied Bates / Headers", Path.GetFileName(res.OutputPath), res.Message, "\uE8EC", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolCropResizePages_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("crop or resize pages", out var tab)) return;
        var marginBox = new TextBox { Header = "Uniform Crop Margin (pt, 0 = none)", Text = "24" };
        var presetCombo = new ComboBox { Header = "Resize Page Standard (optional)", SelectedIndex = 0, HorizontalAlignment = HorizontalAlignment.Stretch };
        presetCombo.Items.Add(new ComboBoxItem { Content = "Keep current page size", Tag = "keep" });
        presetCombo.Items.Add(new ComboBoxItem { Content = "A4 (595 × 842 pt)", Tag = "a4" });
        presetCombo.Items.Add(new ComboBoxItem { Content = "US Letter (612 × 792 pt)", Tag = "letter" });

        var stack = new StackPanel { Spacing = 8, Width = 320 };
        stack.Children.Add(marginBox);
        stack.Children.Add(presetCombo);

        var dialog = new ContentDialog
        {
            Title = "Crop & Resize Pages",
            Content = stack,
            PrimaryButtonText = "Apply",
            CloseButtonText = "Cancel",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        if (await dialog.ShowAsync() != ContentDialogResult.Primary) return;

        double m = double.TryParse(marginBox.Text, out var parsedM) ? Math.Max(0, parsedM) : 0;
        string sizeTag = (presetCombo.SelectedItem as ComboBoxItem)?.Tag?.ToString() ?? "keep";
        double? tw = sizeTag == "a4" ? 595 : (sizeTag == "letter" ? 612 : null);
        double? th = sizeTag == "a4" ? 842 : (sizeTag == "letter" ? 792 : null);

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "cropped");
        await RunWithBusyAsync("Cropping / resizing pages...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Crop/Resize");
            var res = await ViewModel.PdfEngine.CropOrResizePagesAsync(tab.FilePath, new PageCropResizeRequest(null, m, m, m, m, tw, th), outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Organized", "Cropped / Resized", Path.GetFileName(res.OutputPath), res.Message, "\uE7A8", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    // ==================== EXPANDED CONVERSIONS & SEARCHABLE OCR PDF ====================

    private async void ToolToPptx_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("convert to PPTX", out var tab)) return;
        string? dest = await PickSaveFileAsync(Path.GetFileNameWithoutExtension(tab.FileName), ".pptx", "PowerPoint Presentation");
        if (dest is null) return;
        await RunWithBusyAsync("Converting PDF to PPTX...", async () =>
        {
            var res = await ViewModel.PdfEngine.ConvertPdfToPptxAsync(tab.FilePath, dest);
            ToolResultOutputText.Text = res.Message;
            if (res.Success) ViewModel.RecordOperationActivity("Converted", "Converted to PPTX", Path.GetFileName(dest), res.Message, "\uE8AB", "Cyan");
        });
    }

    private async void ToolToRtf_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("convert to RTF", out var tab)) return;
        string? dest = await PickSaveFileAsync(Path.GetFileNameWithoutExtension(tab.FileName), ".rtf", "Rich Text Document");
        if (dest is null) return;
        await RunWithBusyAsync("Converting PDF to RTF...", async () =>
        {
            var res = await ViewModel.PdfEngine.ConvertPdfToRtfAsync(tab.FilePath, dest);
            ToolResultOutputText.Text = res.Message;
            if (res.Success) ViewModel.RecordOperationActivity("Converted", "Converted to RTF", Path.GetFileName(dest), res.Message, "\uE8AB", "Cyan");
        });
    }

    private async void ToolToJpg_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("export JPGs", out var tab)) return;
        var folderPicker = new FolderPicker();
        folderPicker.FileTypeFilter.Add("*");
        InitializeWithWindow.Initialize(folderPicker, WindowNative.GetWindowHandle(this));
        var folder = await folderPicker.PickSingleFolderAsync();
        if (folder is null) return;
        await RunWithBusyAsync("Exporting PDF pages to JPG...", async () =>
        {
            int count = await _renderer.ExportAllPagesToImageAsync(tab.FilePath, folder.Path, "jpg");
            ToolResultOutputText.Text = $"Exported {count} page JPG(s) to {folder.Path}.";
            ViewModel.RecordOperationActivity("Converted", "Exported JPGs", tab.FileName, $"{count} page image(s)", "\uE8AB", "Cyan");
        });
    }

    private async void ToolOfficeOrTextToPdf_Click(object sender, RoutedEventArgs e)
    {
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".docx");
        picker.FileTypeFilter.Add(".xlsx");
        picker.FileTypeFilter.Add(".pptx");
        picker.FileTypeFilter.Add(".txt");
        picker.FileTypeFilter.Add(".rtf");
        picker.FileTypeFilter.Add(".html");
        picker.FileTypeFilter.Add(".htm");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var file = await picker.PickSingleFileAsync();
        if (file is null) return;

        string ext = Path.GetExtension(file.Path).ToLowerInvariant();
        string outPdf = ViewModel.BuildDefaultOutputPath(file.Path, "converted");
        await RunWithBusyAsync($"Converting {ext.TrimStart('.').ToUpperInvariant()} to PDF...", async () =>
        {
            PdfOperationResult res = ext switch
            {
                ".docx" => await ViewModel.PdfEngine.ConvertDocxToPdfAsync(file.Path, outPdf),
                ".xlsx" => await ViewModel.PdfEngine.ConvertXlsxToPdfAsync(file.Path, outPdf),
                ".pptx" => await ViewModel.PdfEngine.ConvertPptxToPdfAsync(file.Path, outPdf),
                _ => await ViewModel.PdfEngine.ConvertTextOrRtfOrHtmlToPdfAsync(file.Path, outPdf)
            };
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Converted", $"{ext.TrimStart('.').ToUpperInvariant()} to PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE8AB", "Cyan");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolCreateSearchableOcrPdf_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("build a Searchable OCR PDF", out var tab)) return;
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "searchable_ocr");
        await RunWithBusyAsync("Running offline OCR across all pages...", async () =>
        {
            var layers = await _renderer.RunOcrAllPagesStructuredAsync(
                tab.FilePath,
                ViewModel.Settings.OcrLanguageTag,
                (p, total) => DispatcherQueue.TryEnqueue(() => WorkspaceBusyLabel.Text = $"OCR scanning page {p} of {total}..."));

            var res = await ViewModel.PdfEngine.CreateSearchablePdfAsync(tab.FilePath, layers, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("OCR", "Created Searchable PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE8C1", "Green");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    // ==================== INTERACTIVE ACROFORMS, UNLOCK, METADATA, BOOKMARKS, HYPERLINKS, ATTACHMENTS ====================

    private async void ToolAcroFormStudio_Click(object sender, RoutedEventArgs e)
    {
        var tab = ViewModel.ActiveTab;
        var panel = new StackPanel { Spacing = 10, Width = 440 };

        if (tab is not null)
        {
            var inspected = await ViewModel.PdfEngine.InspectAcroFormAsync(tab.FilePath);
            panel.Children.Add(new TextBlock { Text = inspected.StatusMessage, TextWrapping = TextWrapping.Wrap, FontWeight = Microsoft.UI.Text.FontWeights.SemiBold });

            if (inspected.HasAcroForm && !inspected.HasXfaForm && inspected.Fields.Count > 0)
            {
                var editors = new Dictionary<string, TextBox>();
                foreach (var f in inspected.Fields.Take(12))
                {
                    var tb = new TextBox { Header = $"{f.Name} ({f.FieldType})", Text = f.CurrentValue };
                    editors[f.Name] = tb;
                    panel.Children.Add(tb);
                }

                var flattenCheck = new CheckBox { Content = "Flatten form fields into permanent static text on save", IsChecked = false };
                panel.Children.Add(flattenCheck);

                var dlg = new ContentDialog
                {
                    Title = "Interactive AcroForm Studio",
                    Content = new ScrollViewer { Content = panel, MaxHeight = 420 },
                    PrimaryButtonText = "Save Form Values",
                    SecondaryButtonText = "Export JSON",
                    CloseButtonText = "Cancel",
                    RequestedTheme = RootGrid.ActualTheme,
                    XamlRoot = RootGrid.XamlRoot
                };
                var choice = await dlg.ShowAsync();
                if (choice == ContentDialogResult.Primary)
                {
                    bool flatten = flattenCheck.IsChecked == true;
                    if (flatten && !await ConfirmActionAsync("Flatten AcroForm?", "Flattening permanently removes interactive fields in the output copy. Continue?", "Flatten Form"))
                        return;

                    var map = editors.ToDictionary(kv => kv.Key, kv => kv.Value.Text ?? string.Empty);
                    string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, flatten ? "form_flattened" : "form_filled");
                    await RunWithBusyAsync("Saving AcroForm values...", async () =>
                    {
                        var res = await ViewModel.PdfEngine.FillAcroFormAsync(tab.FilePath, map, flatten, outPath);
                        ToolResultOutputText.Text = res.Message;
                        if (res.Success && res.OutputPath is not null)
                            await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
                    });
                    return;
                }
                if (choice == ContentDialogResult.Secondary)
                {
                    string? jsonPath = await PickSaveFileAsync($"{Path.GetFileNameWithoutExtension(tab.FileName)}_formdata", ".json", "JSON Form Data");
                    if (jsonPath is not null)
                    {
                        var res = await ViewModel.PdfEngine.ExportFormDataJsonAsync(tab.FilePath, jsonPath);
                        ToolResultOutputText.Text = res.Message;
                    }
                    return;
                }
                return;
            }
        }

        // Create a genuine new interactive ISO 32000 AcroForm PDF
        string? newFormPath = await PickSaveFileAsync("PaperPilot_Interactive_AcroForm", ".pdf", "PDF Document");
        if (newFormPath is null) return;
        var defs = new List<AcroFormFieldDefinition>
        {
            new("FullName", "Full Name", AcroFormFieldType.Text, ""),
            new("Email", "Email Address", AcroFormFieldType.Text, ""),
            new("Department", "Department", AcroFormFieldType.Dropdown, "Engineering", new[] { "Engineering", "Finance", "Legal", "Operations" }),
            new("Confirmed", "I confirm this information is accurate", AcroFormFieldType.Checkbox, "false"),
            new("Remarks", "Additional Notes", AcroFormFieldType.MultilineText, "")
        };
        await RunWithBusyAsync("Creating interactive AcroForm PDF...", async () =>
        {
            var res = await ViewModel.PdfEngine.CreateInteractiveAcroFormPdfAsync("PaperPilot Interactive AcroForm", defs, newFormPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Form", "Created Interactive AcroForm", Path.GetFileName(res.OutputPath), res.Message, "\uE9D5", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolUnlockPdf_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("unlock this PDF", out var tab)) return;
        string pwd = ProtectPasswordBox.Password;
        if (string.IsNullOrWhiteSpace(pwd)) { ToolResultOutputText.Text = "Enter the authorized password in the password box first."; return; }

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "unlocked");
        await RunWithBusyAsync("Unlocking PDF...", async () =>
        {
            var res = await ViewModel.PdfEngine.UnlockPdfAsync(tab.FilePath, pwd, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Unlocked", "Unlocked PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE785", "Green");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolEditMetadata_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("edit metadata", out var tab)) return;
        var current = await ViewModel.PdfEngine.ReadMetadataAsync(tab.FilePath);
        var titleBox = new TextBox { Header = "Title", Text = current.Title };
        var authorBox = new TextBox { Header = "Author", Text = current.Author };
        var subjectBox = new TextBox { Header = "Subject", Text = current.Subject };
        var keywordsBox = new TextBox { Header = "Keywords", Text = current.Keywords };

        var stack = new StackPanel { Spacing = 8, Width = 360 };
        stack.Children.Add(titleBox);
        stack.Children.Add(authorBox);
        stack.Children.Add(subjectBox);
        stack.Children.Add(keywordsBox);

        var dialog = new ContentDialog
        {
            Title = "Edit PDF Metadata",
            Content = stack,
            PrimaryButtonText = "Save Metadata",
            CloseButtonText = "Cancel",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        if (await dialog.ShowAsync() != ContentDialogResult.Primary) return;

        var updated = new DocumentMetadataModel(titleBox.Text, authorBox.Text, subjectBox.Text, keywordsBox.Text, "PaperPilot", current.Producer);
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "metadata");
        await RunWithBusyAsync("Updating metadata...", async () =>
        {
            var res = await ViewModel.PdfEngine.UpdateMetadataAsync(tab.FilePath, updated, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Metadata", "Updated Metadata", Path.GetFileName(res.OutputPath), res.Message, "\uE946", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolCreateBlankPdf_Click(object sender, RoutedEventArgs e)
    {
        string? outPath = await PickSaveFileAsync("PaperPilot_Blank", ".pdf", "PDF Document");
        if (outPath is null) return;
        SwitchSection("Workspace");
        await RunWithBusyAsync("Creating blank A4 PDF...", async () =>
        {
            var res = await ViewModel.PdfEngine.CreateBlankPdfAsync(1, 595, 842, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Created", "Created Blank PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE8A5", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolAddBookmark_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("add a bookmark", out var tab)) return;
        var titleBox = new TextBox { Header = $"Bookmark Title (for Page {_currentPage})", Text = $"Section — Page {_currentPage}" };
        var dlg = new ContentDialog
        {
            Title = "Add PDF Bookmark / Outline",
            Content = titleBox,
            PrimaryButtonText = "Add Bookmark",
            CloseButtonText = "Cancel",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        if (await dlg.ShowAsync() != ContentDialogResult.Primary) return;

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "bookmarked");
        await RunWithBusyAsync("Adding bookmark...", async () =>
        {
            var res = await ViewModel.PdfEngine.AddBookmarkAsync(tab.FilePath, titleBox.Text, _currentPage, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
                _ = RefreshPageThumbnailsAndBookmarksAsync();
            }
        });
    }

    private async void ToolAddHyperlink_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("add a hyperlink", out var tab)) return;
        var labelBox = new TextBox { Header = "Link Text", Text = "Visit Reference Link" };
        var urlBox = new TextBox { Header = "URL (https://...)", Text = "https://example.com" };
        var stack = new StackPanel { Spacing = 8, Width = 340 };
        stack.Children.Add(labelBox);
        stack.Children.Add(urlBox);

        var dlg = new ContentDialog
        {
            Title = "Add Clickable Hyperlink",
            Content = stack,
            PrimaryButtonText = "Add Link",
            CloseButtonText = "Cancel",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        if (await dlg.ShowAsync() != ContentDialogResult.Primary) return;

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "linked");
        await RunWithBusyAsync("Adding hyperlink...", async () =>
        {
            var res = await ViewModel.PdfEngine.AddHyperlinkAsync(tab.FilePath, new PdfHyperlinkRequest(_currentPage, urlBox.Text, labelBox.Text, 54, 120), outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
        });
    }

    private async void ToolManageAttachments_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("manage PDF attachments", out var tab)) return;
        var existing = await ViewModel.PdfEngine.ListAttachmentsAsync(tab.FilePath);
        string summary = existing.Count == 0
            ? "No files currently embedded in this PDF."
            : string.Join("\n", existing.Select(a => $"• {a.FileName} ({a.SizeDisplay})"));

        var dlg = new ContentDialog
        {
            Title = "PDF File Attachments",
            Content = new TextBlock { Text = summary, TextWrapping = TextWrapping.Wrap },
            PrimaryButtonText = "Embed File...",
            SecondaryButtonText = existing.Count > 0 ? "Extract First..." : "",
            CloseButtonText = "Close",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        var resChoice = await dlg.ShowAsync();
        if (resChoice == ContentDialogResult.Primary)
        {
            var picker = new FileOpenPicker();
            picker.FileTypeFilter.Add("*");
            InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
            var attachFile = await picker.PickSingleFileAsync();
            if (attachFile is null) return;

            string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "attached");
            await RunWithBusyAsync("Embedding attachment...", async () =>
            {
                var res = await ViewModel.PdfEngine.EmbedAttachmentAsync(tab.FilePath, attachFile.Path, outPath);
                ToolResultOutputText.Text = res.Message;
                if (res.Success && res.OutputPath is not null)
                    await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            });
        }
        else if (resChoice == ContentDialogResult.Secondary && existing.Count > 0)
        {
            var first = existing[0];
            string ext = Path.GetExtension(first.FileName);
            if (string.IsNullOrWhiteSpace(ext)) ext = ".bin";
            string? saveDest = await PickSaveFileAsync(Path.GetFileNameWithoutExtension(first.FileName), ext, "Attached File");
            if (saveDest is null) return;
            var res = await ViewModel.PdfEngine.ExtractAttachmentAsync(tab.FilePath, first.FileName, saveDest);
            ToolResultOutputText.Text = res.Message;
        }
    }

    private async Task<bool> ConfirmActionAsync(string title, string message, string primaryButtonText)
    {
        var dialog = new ContentDialog
        {
            Title = title,
            Content = new TextBlock { Text = message, TextWrapping = TextWrapping.Wrap },
            PrimaryButtonText = primaryButtonText,
            CloseButtonText = "Cancel",
            DefaultButton = ContentDialogButton.Close,
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        return await dialog.ShowAsync() == ContentDialogResult.Primary;
    }
}
