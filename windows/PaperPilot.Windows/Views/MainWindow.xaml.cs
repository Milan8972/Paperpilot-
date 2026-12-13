using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Diagnostics.CodeAnalysis;
using System.IO;
using System.Linq;
using System.Net.NetworkInformation;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.UI;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using PaperPilot.Windows.Engines;
using PaperPilot.Windows.Models;
using PaperPilot.Windows.Services;
using PaperPilot.Windows.ViewModels;
using Windows.ApplicationModel.DataTransfer;
using Windows.Foundation;
using Windows.Graphics;
using Windows.Storage;
using Windows.Storage.Pickers;
using Windows.System;
using WinRT.Interop;
using Color = Windows.UI.Color;

namespace PaperPilot.Windows.Views;

public sealed partial class MainWindow : Window
{
    public MainWorkspaceViewModel ViewModel { get; }
    private readonly WindowsPdfRendererService _renderer = new();
    private AppWindow? _appWindow;

    private string _activeSection = "Home";
    private int _currentPage = 1;
    private double _zoomFactor = 1.0;
    private bool _showTextMode;
    private bool _isDocsGridMode;
    private int _renderSeq;
    private bool _suppressOcrComboEvent;

    public MainWindow()
    {
        var persistence = new WorkspacePersistenceService();
        var pdfEngine = new LocalWindowsPdfEngineService();
        _batchCoordinator = new BatchProcessingCoordinator(pdfEngine);
        ViewModel = new MainWorkspaceViewModel(pdfEngine, persistence);

        InitializeComponent();
        ConfigureNativeWindow();
        ApplySavedSettingsToUi();
        InitializeUltimateModules();

        ViewModel.PropertyChanged += (_, e) =>
        {
            NotificationStatusText.Text = ViewModel.StatusMessage;
            if (e.PropertyName == nameof(MainWorkspaceViewModel.ActiveTab))
            {
                _ = HandleActiveTabChangedAsync();
            }
            else if (e.PropertyName == nameof(MainWorkspaceViewModel.StorageSummary))
            {
                UpdateStorageUi();
            }
            else if (e.PropertyName == nameof(MainWorkspaceViewModel.IsBusy))
            {
                HomeUploadProgressBar.Visibility = ViewModel.IsBusy ? Visibility.Visible : Visibility.Collapsed;
            }
            else if (e.PropertyName == nameof(MainWorkspaceViewModel.LastErrorMessage))
            {
                if (!string.IsNullOrWhiteSpace(ViewModel.LastErrorMessage))
                    ShowUploadBanner(ViewModel.LastErrorMessage);
            }
        };

        ViewModel.OpenTabs.CollectionChanged += (_, _) => UpdateOpenTabsHeader();
        ViewModel.HomeRecentDocuments.CollectionChanged += (_, _) => UpdateEmptyStates();
        ViewModel.AllDocuments.CollectionChanged += (_, _) => UpdateEmptyStates();
        ViewModel.RecentDocuments.CollectionChanged += (_, _) => UpdateEmptyStates();
        ViewModel.FavoriteDocuments.CollectionChanged += (_, _) => UpdateEmptyStates();
        ViewModel.HomeActivities.CollectionChanged += (_, _) => UpdateEmptyStates();

        RootGrid.ActualThemeChanged += (_, _) => UpdateThemeVisuals();

        UpdateStorageUi();
        UpdateOpenTabsHeader();
        UpdateEmptyStates();
        RefreshConnectivityStatus();
        UpdateSortPillVisuals();
        UpdateCategoryPillVisuals();
        SwitchSection("Home", recordHistory: false);
    }

    private void ConfigureNativeWindow()
    {
        try
        {
            IntPtr hwnd = WindowNative.GetWindowHandle(this);
            WindowId windowId = Win32Interop.GetWindowIdFromWindow(hwnd);
            _appWindow = AppWindow.GetFromWindowId(windowId);
            if (_appWindow is null) return;

            var s = ViewModel.Settings;
            if (s.RememberWindowSize)
            {
                _appWindow.Resize(new SizeInt32(Math.Clamp(s.WindowWidth, 1020, 3840), Math.Clamp(s.WindowHeight, 680, 2160)));
            }

            string icoPath = Path.Combine(AppContext.BaseDirectory, "PaperPilot.ico");
            if (File.Exists(icoPath))
            {
                _appWindow.SetIcon(icoPath);
            }

            Closed += (_, _) =>
            {
                if (_appWindow is not null && ViewModel.Settings.RememberWindowSize)
                {
                    var sz = _appWindow.Size;
                    if (sz.Width >= 900 && sz.Height >= 600)
                    {
                        ViewModel.UpdateSettings(ViewModel.Settings with { WindowWidth = sz.Width, WindowHeight = sz.Height });
                    }
                }
            };
        }
        catch (Exception ex)
        {
            AppLogger.Error("ConfigureNativeWindow error", ex);
        }
    }

    private void ApplySavedSettingsToUi()
    {
        var s = ViewModel.Settings;
        RootGrid.RequestedTheme = s.Theme switch
        {
            AppThemePreference.Light => ElementTheme.Light,
            AppThemePreference.Dark => ElementTheme.Dark,
            _ => ElementTheme.Default
        };

        DefaultSaveDirBox.Text = s.DefaultSaveDirectory;

        _suppressOcrComboEvent = true;
        foreach (var item in OcrLanguageCombo.Items.OfType<ComboBoxItem>())
        {
            if (string.Equals(item.Tag?.ToString(), s.OcrLanguageTag, StringComparison.OrdinalIgnoreCase))
            {
                OcrLanguageCombo.SelectedItem = item;
                break;
            }
        }
        if (OcrLanguageCombo.SelectedIndex < 0 && OcrLanguageCombo.Items.Count > 0)
            OcrLanguageCombo.SelectedIndex = 0;
        _suppressOcrComboEvent = false;

        UpdateThemeVisuals();
    }

    // ==================== NAVIGATION & THEME ====================

    private void SwitchSection(string section, bool recordHistory = true)
    {
        if (recordHistory)
        {
            _activeSection = ViewModel.Navigation.NavigateTo(section);
        }
        else
        {
            if (section == "Home") ViewModel.Navigation.ResetToHome();
            _activeSection = section;
        }

        // Dismiss open overlays/flyouts cleanly during navigation
        GlobalSearchOverlay.Visibility = Visibility.Collapsed;
        try { NotificationsFlyout?.Hide(); } catch { }
        try { ProfileFlyout?.Hide(); } catch { }

        HomeView.Visibility = _activeSection == "Home" ? Visibility.Visible : Visibility.Collapsed;
        AllDocumentsView.Visibility = _activeSection == "AllDocuments" ? Visibility.Visible : Visibility.Collapsed;
        RecentView.Visibility = _activeSection == "Recent" ? Visibility.Visible : Visibility.Collapsed;
        FavoritesView.Visibility = _activeSection == "Favorites" ? Visibility.Visible : Visibility.Collapsed;
        PdfToolsView.Visibility = _activeSection == "PdfTools" ? Visibility.Visible : Visibility.Collapsed;
        BatchView.Visibility = _activeSection == "Batch" ? Visibility.Visible : Visibility.Collapsed;
        SettingsView.Visibility = _activeSection == "Settings" ? Visibility.Visible : Visibility.Collapsed;
        HelpView.Visibility = _activeSection == "Help" ? Visibility.Visible : Visibility.Collapsed;
        WorkspaceView.Visibility = _activeSection == "Workspace" ? Visibility.Visible : Visibility.Collapsed;

        TopBackBtn.Visibility = ViewModel.Navigation.CanGoBack && _activeSection != "Home"
            ? Visibility.Visible
            : Visibility.Collapsed;

        UpdateNavVisuals();
        if (_activeSection == "Home" || _activeSection == "Settings")
        {
            UpdateStorageUi();
            RefreshConnectivityStatus();
        }
    }

    private void NavigateBack_Click(object sender, RoutedEventArgs e)
    {
        if (!ViewModel.Navigation.CanGoBack)
        {
            SwitchSection("Home", recordHistory: false);
            return;
        }

        string prev = ViewModel.Navigation.GoBack();
        SwitchSection(prev, recordHistory: false);
    }

    private void UpdateThemeVisuals()
    {
        UpdateNavVisuals();
        UpdateTitleBarColors();
        UpdateThemeSelectorVisuals();
        UpdateSortPillVisuals();
        UpdateCategoryPillVisuals();
        SetDropZoneHighlight(false);
    }

    private void UpdateTitleBarColors()
    {
        try
        {
            if (_appWindow is null || !AppWindowTitleBar.IsCustomizationSupported()) return;
            bool isDark = RootGrid.ActualTheme == ElementTheme.Dark;
            var tb = _appWindow.TitleBar;
            tb.BackgroundColor = isDark ? Color.FromArgb(255, 11, 21, 40) : Color.FromArgb(255, 240, 245, 252);
            tb.ForegroundColor = isDark ? Color.FromArgb(255, 255, 255, 255) : Color.FromArgb(255, 15, 31, 61);
            tb.InactiveBackgroundColor = tb.BackgroundColor;
            tb.InactiveForegroundColor = isDark ? Color.FromArgb(255, 159, 179, 208) : Color.FromArgb(255, 91, 109, 135);
            tb.ButtonBackgroundColor = tb.BackgroundColor;
            tb.ButtonForegroundColor = tb.ForegroundColor;
            tb.ButtonHoverBackgroundColor = isDark ? Color.FromArgb(255, 28, 49, 86) : Color.FromArgb(255, 224, 236, 251);
            tb.ButtonHoverForegroundColor = tb.ForegroundColor;
            tb.ButtonPressedBackgroundColor = isDark ? Color.FromArgb(255, 37, 60, 100) : Color.FromArgb(255, 208, 226, 248);
            tb.ButtonPressedForegroundColor = tb.ForegroundColor;
            tb.ButtonInactiveBackgroundColor = tb.BackgroundColor;
            tb.ButtonInactiveForegroundColor = tb.InactiveForegroundColor;
        }
        catch { }
    }

    private void UpdateThemeSelectorVisuals()
    {
        var pref = ViewModel.Settings.Theme;
        SetPillActiveState(ThemeLightBtn, pref == AppThemePreference.Light);
        SetPillActiveState(ThemeDarkBtn, pref == AppThemePreference.Dark);
        SetPillActiveState(ThemeSystemBtn, pref == AppThemePreference.System);

        SetPillActiveState(ProfileThemeLightBtn, pref == AppThemePreference.Light);
        SetPillActiveState(ProfileThemeDarkBtn, pref == AppThemePreference.Dark);
        SetPillActiveState(ProfileThemeSystemBtn, pref == AppThemePreference.System);
    }

    private void UpdateSortPillVisuals()
    {
        SetPillActiveState(SortRecentBtn, ViewModel.SortOrder == "DateDesc");
        SetPillActiveState(SortNameBtn, ViewModel.SortOrder == "NameAsc");
        SetPillActiveState(SortSizeBtn, ViewModel.SortOrder == "SizeDesc");
    }

    private void UpdateCategoryPillVisuals()
    {
        var cat = ViewModel.SelectedToolCategory;
        SetPillActiveState(CatAllBtn, cat is null);
        SetPillActiveState(CatReadEditBtn, cat == PdfToolCategory.ReadAndEdit);
        SetPillActiveState(CatOrganizeBtn, cat == PdfToolCategory.Organize);
        SetPillActiveState(CatConvertBtn, cat == PdfToolCategory.ConvertAndOcr);
        SetPillActiveState(CatSignBtn, cat == PdfToolCategory.SignAndForms);
        SetPillActiveState(CatSecurityBtn, cat == PdfToolCategory.ProtectAndCompare);
        SetPillActiveState(CatWorkflowsBtn, cat == PdfToolCategory.Workflows);
    }

    private void SetPillActiveState(Button btn, bool isActive)
    {
        if (isActive)
        {
            bool isDark = RootGrid.ActualTheme == ElementTheme.Dark;
            btn.Background = new SolidColorBrush(isDark ? Color.FromArgb(255, 29, 123, 245) : Color.FromArgb(255, 22, 119, 242));
            btn.Foreground = new SolidColorBrush(Colors.White);
            btn.BorderBrush = new SolidColorBrush(isDark ? Color.FromArgb(255, 59, 147, 255) : Color.FromArgb(255, 15, 101, 216));
        }
        else
        {
            btn.ClearValue(Button.BackgroundProperty);
            btn.ClearValue(Button.ForegroundProperty);
            btn.ClearValue(Button.BorderBrushProperty);
        }
    }

    private void RefreshConnectivityStatus()
    {
        try
        {
            bool hasNet = NetworkInterface.GetIsNetworkAvailable();
            string netNote = hasNet
                ? "Local PDF engine active — zero cloud uploads (network detected, stays 100% local)."
                : "Offline mode confirmed — all 20 local PDF tools work without internet.";
            ToolTipService.SetToolTip(OfflinePrivacyCard, netNote);
            ToolTipService.SetToolTip(LocalProcessingCard, netNote);
        }
        catch { }
    }

    private void UpdateNavVisuals()
    {
        bool isDark = RootGrid.ActualTheme == ElementTheme.Dark;
        var activeBg = new SolidColorBrush(isDark ? Color.FromArgb(255, 27, 117, 236) : Color.FromArgb(255, 216, 234, 255));
        var activeFg = new SolidColorBrush(isDark ? Color.FromArgb(255, 255, 255, 255) : Color.FromArgb(255, 15, 90, 214));

        SetNavState(NavHomeBtn, NavHomeIndicator, _activeSection == "Home", activeBg, activeFg);
        SetNavState(NavDocsBtn, NavDocsIndicator, _activeSection == "AllDocuments", activeBg, activeFg);
        SetNavState(NavRecentBtn, NavRecentIndicator, _activeSection == "Recent", activeBg, activeFg);
        SetNavState(NavFavBtn, NavFavIndicator, _activeSection == "Favorites", activeBg, activeFg);
        SetNavState(NavToolsBtn, NavToolsIndicator, _activeSection == "PdfTools", activeBg, activeFg);
        SetNavState(NavEditorBtn, NavEditorIndicator, _activeSection == "Workspace", activeBg, activeFg);
        SetNavState(NavBatchBtn, NavBatchIndicator, _activeSection == "Batch", activeBg, activeFg);
        SetNavState(NavSettingsBtn, NavSettingsIndicator, _activeSection == "Settings", activeBg, activeFg);
        SetNavState(NavHelpBtn, NavHelpIndicator, _activeSection == "Help", activeBg, activeFg);
    }

    private static void SetNavState(Button btn, Border indicator, bool isActive, Brush activeBg, Brush activeFg)
    {
        indicator.Visibility = isActive ? Visibility.Visible : Visibility.Collapsed;
        if (isActive)
        {
            btn.Background = activeBg;
            btn.Foreground = activeFg;
        }
        else
        {
            btn.ClearValue(Button.BackgroundProperty);
            btn.ClearValue(Button.ForegroundProperty);
        }
    }

    private void UpdateStorageUi()
    {
        var s = ViewModel.StorageSummary;
        StoragePercentText.Text = s.PercentageDisplay;
        StorageUsedTotalText.Text = s.UsedVsTotalDisplay;
        StorageAvailableText.Text = s.AvailableDisplay;
        string driveNote = string.IsNullOrEmpty(s.DriveFreeDisplay) ? string.Empty : $" • {s.DriveFreeDisplay}";
        SettingsStorageBreakdownText.Text =
            $"Used: {s.UsedVsTotalDisplay} ({s.PercentageDisplay}) • Available: {s.AvailableDisplay}{driveNote} • Tracked PDFs: {s.TrackedDocumentCount} • Managed Workspace: {OpenDocumentTab.FormatBytes(s.ManagedWorkspaceBytes)} • Cache: {OpenDocumentTab.FormatBytes(s.CacheBytes)}";

        DrawStorageArc(s.Ratio);
    }

    private void DrawStorageArc(double ratio)
    {
        double clamped = Math.Clamp(ratio, 0.0, 1.0);
        if (clamped <= 0.001)
        {
            StorageArcPath.Data = null;
            return;
        }

        double sweepDegrees = clamped >= 0.999 ? 359.5 : clamped * 360.0;
        double cx = 58.0;
        double cy = 58.0;
        double r = 50.0;

        double startRad = -Math.PI / 2.0;
        double endRad = startRad + (sweepDegrees * Math.PI / 180.0);

        var startPoint = new Point(cx + r * Math.Cos(startRad), cy + r * Math.Sin(startRad));
        var endPoint = new Point(cx + r * Math.Cos(endRad), cy + r * Math.Sin(endRad));

        var figure = new PathFigure { StartPoint = startPoint, IsClosed = false };
        figure.Segments.Add(new ArcSegment
        {
            Point = endPoint,
            Size = new Size(r, r),
            SweepDirection = SweepDirection.Clockwise,
            IsLargeArc = sweepDegrees > 180.0
        });

        var geo = new PathGeometry();
        geo.Figures.Add(figure);
        StorageArcPath.Data = geo;
    }

    private void UpdateOpenTabsHeader()
    {
        int count = ViewModel.OpenTabs.Count;
        ReturnToWorkspaceBtn.Visibility = count > 0 ? Visibility.Visible : Visibility.Collapsed;
        OpenTabsButtonLabel.Text = count == 1 ? "Open Editor (1)" : $"Open Editor ({count})";
    }

    private void UpdateEmptyStates()
    {
        HomeRecentEmptyText.Visibility = ViewModel.HomeRecentDocuments.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        HomeActivityEmptyText.Visibility = ViewModel.HomeActivities.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        NotifEmptyText.Visibility = ViewModel.HomeActivities.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        NotifBellDot.Visibility = ViewModel.HomeActivities.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
        AllDocsEmptyText.Visibility = ViewModel.AllDocuments.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        RecentEmptyText.Visibility = ViewModel.RecentDocuments.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        FavoritesEmptyText.Visibility = ViewModel.FavoriteDocuments.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
    }

    private void ShowUploadBanner(string message)
    {
        HomeUploadStatusText.Text = message;
        HomeUploadStatusBanner.Visibility = Visibility.Visible;
    }

    private void DismissUploadStatus_Click(object sender, RoutedEventArgs e)
    {
        HomeUploadStatusBanner.Visibility = Visibility.Collapsed;
        HomeUploadStatusText.Text = string.Empty;
    }

    // ==================== VISUAL PDF RENDERING ====================

    private async Task HandleActiveTabChangedAsync()
    {
        var tab = ViewModel.ActiveTab;
        if (tab is null)
        {
            WorkspaceEmptyPanel.Visibility = Visibility.Visible;
            WorkspaceImageScroll.Visibility = Visibility.Collapsed;
            WorkspaceTextScroll.Visibility = Visibility.Collapsed;
            WorkspacePageImage.Source = null;
            WorkspacePageText.Text = "No PDF";
            InspectorPropertiesText.Text = "No active document.";
            return;
        }

        _currentPage = Math.Clamp(tab.CurrentPage, 1, Math.Max(1, tab.PageCount));
        SplitFromBox.Text = "1";
        SplitToBox.Text = Math.Max(1, tab.PageCount).ToString();
        UpdateWorkspaceLabels(tab);
        await RenderActivePageAsync();
    }

    private void UpdateWorkspaceLabels(OpenDocumentTab tab)
    {
        WorkspacePageText.Text = $"Page {_currentPage} / {tab.PageCount}";
        WorkspaceZoomText.Text = $"{(int)Math.Round(_zoomFactor * 100)}%";
        InspectorPropertiesText.Text =
            $"File: {tab.FileName}\n" +
            $"Pages: {tab.PageCount} (active: {_currentPage})\n" +
            $"Size: {tab.SizeDisplay}\n" +
            $"Encrypted: {(tab.IsEncrypted ? "Yes" : "No")}\n" +
            $"Path: {tab.FilePath}";
    }

    private async Task RenderActivePageAsync()
    {
        var tab = ViewModel.ActiveTab;
        if (tab is null) return;

        int seq = ++_renderSeq;
        WorkspaceEmptyPanel.Visibility = Visibility.Collapsed;
        UpdateWorkspaceLabels(tab);

        if (_showTextMode)
        {
            WorkspaceImageScroll.Visibility = Visibility.Collapsed;
            WorkspaceTextScroll.Visibility = Visibility.Visible;
            WorkspaceTextHeader.Text = $"{tab.FileName} — Page {_currentPage} of {tab.PageCount}";
            var text = await ViewModel.PdfEngine.ExtractPageTextAsync(tab.FilePath, _currentPage);
            if (seq != _renderSeq) return;
            WorkspaceTextBody.Text = string.IsNullOrWhiteSpace(text)
                ? "(No selectable text on this page. Click 'Run Offline Windows OCR' in the right panel to extract text from scanned pages.)"
                : text;
            return;
        }

        WorkspaceTextScroll.Visibility = Visibility.Collapsed;
        WorkspaceBusyLabel.Text = "Rendering PDF page...";
        WorkspaceBusyOverlay.Visibility = Visibility.Visible;
        WorkspaceBusyRing.IsActive = true;

        try
        {
            var rendered = await _renderer.RenderPageAsync(tab.FilePath, _currentPage, _zoomFactor);
            if (seq != _renderSeq) return;
            _lastRenderedPageW = rendered.PageWidthPt;
            _lastRenderedPageH = rendered.PageHeightPt;
            _lastDisplayW = rendered.DisplayWidth;
            _lastDisplayH = rendered.DisplayHeight;
            WorkspacePageImage.Width = rendered.DisplayWidth;
            WorkspacePageImage.Height = rendered.DisplayHeight;
            WorkspacePageImage.Source = rendered.Image;
            WorkspaceImageScroll.Visibility = Visibility.Visible;
            if (_isTextEditMode)
                await RefreshCurrentPageTextBlocksAsync();
            else
                DrawEditorCanvasOverlay();
            if (WorkspaceThumbnailsPane.Visibility == Visibility.Visible)
                _ = RefreshPageThumbnailsAndBookmarksAsync();
        }
        catch (Exception ex)
        {
            if (seq != _renderSeq) return;
            WorkspaceImageScroll.Visibility = Visibility.Collapsed;
            WorkspaceTextScroll.Visibility = Visibility.Visible;
            WorkspaceTextHeader.Text = $"{tab.FileName} — Page {_currentPage}";
            WorkspaceTextBody.Text = $"Visual preview note: {ex.Message}\n\n{tab.ExtractedPreviewText}";
        }
        finally
        {
            if (seq == _renderSeq)
            {
                WorkspaceBusyRing.IsActive = false;
                WorkspaceBusyOverlay.Visibility = Visibility.Collapsed;
            }
        }
    }

    // ==================== SIDEBAR & TOP BAR HANDLERS ====================

    private void NavHome_Click(object sender, RoutedEventArgs e) => SwitchSection("Home");
    private void NavAllDocuments_Click(object sender, RoutedEventArgs e) => SwitchSection("AllDocuments");
    private void NavRecent_Click(object sender, RoutedEventArgs e) => SwitchSection("Recent");
    private void NavFavorites_Click(object sender, RoutedEventArgs e) => SwitchSection("Favorites");
    private void NavPdfTools_Click(object sender, RoutedEventArgs e) => SwitchSection("PdfTools");
    private void NavSettings_Click(object sender, RoutedEventArgs e) => SwitchSection("Settings");
    private void OpenWorkspaceView_Click(object sender, RoutedEventArgs e) => SwitchSection("Workspace");
    private void ManageStorage_Click(object sender, RoutedEventArgs e) => SwitchSection("Settings");
    private void OpenPrivacySettings_Tapped(object sender, TappedRoutedEventArgs e) => SwitchSection("Settings");

    private void TopSearchBox_TextChanged(object sender, TextChangedEventArgs e)
    {
        string q = TopSearchBox.Text ?? string.Empty;
        ViewModel.SearchQuery = q;
        ViewModel.ApplyDocumentFilters();
        ViewModel.ApplyToolFilter();
        ViewModel.UpdateGlobalSearchResults();
        UpdateEmptyStates();

        bool hasQuery = !string.IsNullOrWhiteSpace(q);
        ClearSearchBtn.Visibility = hasQuery ? Visibility.Visible : Visibility.Collapsed;
        GlobalSearchOverlay.Visibility = hasQuery ? Visibility.Visible : Visibility.Collapsed;
        if (hasQuery)
        {
            int count = ViewModel.GlobalSearchResults.Count;
            GlobalSearchCountText.Text = count == 1 ? "1 Search Result" : $"{count} Search Results";
            GlobalSearchEmptyText.Visibility = count == 0 ? Visibility.Visible : Visibility.Collapsed;
        }
    }

    private void TopSearchBox_KeyDown(object sender, KeyRoutedEventArgs e)
    {
        if (e.Key == VirtualKey.Escape)
        {
            ClearSearch_Click(sender, new RoutedEventArgs());
            e.Handled = true;
        }
        else if (e.Key == VirtualKey.Enter && ViewModel.GlobalSearchResults.Count > 0)
        {
            var first = ViewModel.GlobalSearchResults[0];
            _ = HandleGlobalSearchResultAsync(first);
            e.Handled = true;
        }
    }

    private void ClearSearch_Click(object sender, RoutedEventArgs e)
    {
        TopSearchBox.Text = string.Empty;
        GlobalSearchOverlay.Visibility = Visibility.Collapsed;
        ClearSearchBtn.Visibility = Visibility.Collapsed;
    }

    private async void GlobalSearchResult_ItemClick(object sender, ItemClickEventArgs e)
    {
        if (e.ClickedItem is GlobalSearchResult result)
        {
            await HandleGlobalSearchResultAsync(result);
        }
    }

    private async Task HandleGlobalSearchResultAsync(GlobalSearchResult result)
    {
        GlobalSearchOverlay.Visibility = Visibility.Collapsed;
        if (result.IsTool)
        {
            await ExecuteToolEntryAsync(result.IdOrPath);
        }
        else
        {
            if (await ViewModel.OpenFileAsync(result.IdOrPath))
                SwitchSection("Workspace");
        }
    }

    private void SetLightTheme_Click(object sender, RoutedEventArgs e)
    {
        RootGrid.RequestedTheme = ElementTheme.Light;
        ViewModel.UpdateSettings(ViewModel.Settings with { Theme = AppThemePreference.Light });
        UpdateThemeVisuals();
    }

    private void SetDarkTheme_Click(object sender, RoutedEventArgs e)
    {
        RootGrid.RequestedTheme = ElementTheme.Dark;
        ViewModel.UpdateSettings(ViewModel.Settings with { Theme = AppThemePreference.Dark });
        UpdateThemeVisuals();
    }

    private void SetSystemTheme_Click(object sender, RoutedEventArgs e)
    {
        RootGrid.RequestedTheme = ElementTheme.Default;
        ViewModel.UpdateSettings(ViewModel.Settings with { Theme = AppThemePreference.System });
        UpdateThemeVisuals();
    }

    private void OcrLanguageCombo_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (_suppressOcrComboEvent) return;
        if (OcrLanguageCombo.SelectedItem is ComboBoxItem item && item.Tag is string langTag)
        {
            ViewModel.UpdateSettings(ViewModel.Settings with { OcrLanguageTag = langTag });
        }
    }

    private async void PickDefaultSaveDir_Click(object sender, RoutedEventArgs e)
    {
        var picker = new FolderPicker();
        picker.FileTypeFilter.Add("*");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var folder = await picker.PickSingleFolderAsync();
        if (folder is null) return;
        ViewModel.UpdateSettings(ViewModel.Settings with { DefaultSaveDirectory = folder.Path });
        DefaultSaveDirBox.Text = folder.Path;
        ViewModel.RefreshAllCollections();
        UpdateStorageUi();
    }

    private void ClearCache_Click(object sender, RoutedEventArgs e)
    {
        long freed = ViewModel.Persistence.ClearCache();
        ViewModel.RefreshAllCollections();
        UpdateStorageUi();
        ViewModel.StatusMessage = $"Cleared {OpenDocumentTab.FormatBytes(freed)} from local cache.";
    }

    private void ClearRecentHistory_Click(object sender, RoutedEventArgs e)
    {
        ViewModel.Persistence.ClearRecentHistory(keepFavorites: true);
        ViewModel.RefreshAllCollections();
        UpdateEmptyStates();
        UpdateStorageUi();
        ViewModel.StatusMessage = "Cleared non-favorite recent document history (original files preserved).";
    }

    private void ClearActivityLog_Click(object sender, RoutedEventArgs e)
    {
        ViewModel.Persistence.ClearActivityLog();
        ViewModel.RefreshActivities();
        UpdateEmptyStates();
    }

    private void RefreshLibrary_Click(object sender, RoutedEventArgs e)
    {
        ViewModel.RefreshAllCollections();
        UpdateEmptyStates();
        UpdateStorageUi();
    }

    private void ToggleDocsLayout_Click(object sender, RoutedEventArgs e)
    {
        _isDocsGridMode = !_isDocsGridMode;
        AllDocsListView.Visibility = _isDocsGridMode ? Visibility.Collapsed : Visibility.Visible;
        AllDocsGridView.Visibility = _isDocsGridMode ? Visibility.Visible : Visibility.Collapsed;
        DocsLayoutToggleBtn.Content = _isDocsGridMode ? "List View" : "Grid View";
    }

    private void SortDocuments_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string sort)
        {
            ViewModel.SortOrder = sort;
            ViewModel.ApplyDocumentFilters();
            UpdateSortPillVisuals();
        }
    }

    private void ToolCategoryFilter_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string tag)
        {
            ViewModel.SelectedToolCategory = tag == "All"
                ? null
                : Enum.TryParse<PdfToolCategory>(tag, out var parsed) ? parsed : null;
            ViewModel.ApplyToolFilter();
            UpdateCategoryPillVisuals();
        }
    }

    // ==================== QUICK ACTIONS & 20 TOOLS ROUTING ====================

    private async void QuickAction_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string toolId)
            await ExecuteToolEntryAsync(toolId);
    }

    private async void PdfToolCard_ItemClick(object sender, ItemClickEventArgs e)
    {
        if (e.ClickedItem is PdfToolDefinition tool)
            await ExecuteToolEntryAsync(tool.Id);
    }

    private async Task ExecuteToolEntryAsync(string toolId)
    {
        switch (toolId)
        {
            case "doc_manager":
                SwitchSection("AllDocuments");
                return;
            case "merge":
                await RunMergeDialogAsync();
                return;
            case "compare":
                await RunCompareDialogAsync();
                return;
            case "bulk_sign":
                await RunBulkSignDialogAsync();
                return;
            case "create_form":
                await RunCreateFormAsync();
                return;
            case "batch_templates":
                await RunCreateTemplateAsync();
                return;
            case "scan_ocr":
                if (ViewModel.ActiveTab is null)
                {
                    await RunImagesToPdfAsync();
                }
                else
                {
                    InspectorActiveToolTitle.Text = "Scan & OCR Tool";
                    SwitchSection("Workspace");
                }
                return;
        }

        if (ViewModel.ActiveTab is null)
        {
            bool opened = await PickAndOpenPdfsAsync();
            if (!opened) return;
        }

        var toolDef = ViewModel.AllTools.FirstOrDefault(t => t.Id == toolId);
        InspectorActiveToolTitle.Text = toolDef is not null ? toolDef.Title : "Document Inspector & Tools";
        SwitchSection("Workspace");
        FocusInspectorGroupForTool(toolId);

        if (toolId == "ocr")
        {
            await RunOcrOnActivePageAsync();
        }
        else if (toolId == "ai_assistant")
        {
            await RunLocalAiAnalysisAsync();
        }
    }

    private void FocusInspectorGroupForTool(string toolId)
    {
        var (_, group) = NavigationCoordinator.ResolveToolRoute(toolId);
        Border? target = group switch
        {
            "Edit" => InspectorCardEdit,
            "Organize" => InspectorCardOrganize,
            "Convert" => InspectorCardConvert,
            "Security" => InspectorCardSecurity,
            "Workflows" => InspectorCardWorkflows,
            _ => InspectorCardProperties
        };

        var allCards = new[]
        {
            InspectorCardProperties,
            InspectorCardEdit,
            InspectorCardOrganize,
            InspectorCardConvert,
            InspectorCardSecurity,
            InspectorCardWorkflows
        };

        var highlightBrush = new SolidColorBrush(Color.FromArgb(255, 22, 119, 242));
        foreach (var card in allCards)
        {
            if (card == target)
            {
                card.BorderBrush = highlightBrush;
                card.BorderThickness = new Thickness(1.8);
                card.StartBringIntoView();
            }
            else
            {
                card.ClearValue(Border.BorderBrushProperty);
                card.BorderThickness = new Thickness(1);
            }
        }
    }

    // ==================== FILE OPENING & DOCUMENT CONTEXT MENU ====================

    private async void OpenPdf_Click(object sender, RoutedEventArgs e) => await PickAndOpenPdfsAsync();

    private async Task<bool> PickAndOpenPdfsAsync()
    {
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".pdf");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var files = await picker.PickMultipleFilesAsync();
        if (files is null || files.Count == 0) return false;

        bool openedAny = false;
        foreach (var f in files)
        {
            if (await ViewModel.OpenFileAsync(f.Path))
                openedAny = true;
        }
        if (openedAny) SwitchSection("Workspace");
        return openedAny;
    }

    private async void DocumentItem_Click(object sender, ItemClickEventArgs e)
    {
        if (e.ClickedItem is LocalPdfFileItem item)
        {
            if (await ViewModel.OpenFileAsync(item.FilePath))
                SwitchSection("Workspace");
        }
    }

    private void ToggleFavorite_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string path)
        {
            ViewModel.ToggleFavorite(path);
            UpdateEmptyStates();
        }
    }

    private void DocumentMoreMenu_Click(object sender, RoutedEventArgs e)
    {
        if (sender is not FrameworkElement anchor || anchor.Tag is not string path) return;
        var flyout = new MenuFlyout();

        var openItem = new MenuFlyoutItem { Text = "Open in Workspace" };
        openItem.Click += async (_, _) => { if (await ViewModel.OpenFileAsync(path)) SwitchSection("Workspace"); };
        flyout.Items.Add(openItem);

        var renameItem = new MenuFlyoutItem { Text = "Rename" };
        renameItem.Click += async (_, _) => await ShowRenameDialogAsync(path);
        flyout.Items.Add(renameItem);

        var favItem = new MenuFlyoutItem { Text = "Toggle Favorite" };
        favItem.Click += (_, _) => { ViewModel.ToggleFavorite(path); UpdateEmptyStates(); };
        flyout.Items.Add(favItem);

        var explorerItem = new MenuFlyoutItem { Text = "Show in File Explorer" };
        explorerItem.Click += (_, _) => RevealInFileExplorer(path);
        flyout.Items.Add(explorerItem);

        var infoItem = new MenuFlyoutItem { Text = "File Information" };
        infoItem.Click += async (_, _) => await ShowFileInfoDialogAsync(path);
        flyout.Items.Add(infoItem);

        flyout.Items.Add(new MenuFlyoutSeparator());

        var removeItem = new MenuFlyoutItem { Text = "Remove from Recent History" };
        removeItem.Click += (_, _) => { ViewModel.RemoveFromRecent(path); UpdateEmptyStates(); };
        flyout.Items.Add(removeItem);

        var deleteItem = new MenuFlyoutItem
        {
            Text = "Delete File from Disk...",
            Foreground = new SolidColorBrush(Color.FromArgb(255, 229, 57, 53))
        };
        deleteItem.Click += async (_, _) => await ShowDeleteConfirmDialogAsync(path);
        flyout.Items.Add(deleteItem);

        flyout.ShowAt(anchor);
    }

    private async Task ShowDeleteConfirmDialogAsync(string path)
    {
        var dialog = new ContentDialog
        {
            Title = "Delete PDF File?",
            Content = new TextBlock
            {
                Text = $"Are you sure you want to permanently delete '{Path.GetFileName(path)}' from your device?\n\nLocation: {path}\n\nThis action cannot be undone.",
                TextWrapping = TextWrapping.Wrap
            },
            PrimaryButtonText = "Delete Permanently",
            CloseButtonText = "Cancel",
            DefaultButton = ContentDialogButton.Close,
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };

        if (await dialog.ShowAsync() == ContentDialogResult.Primary)
        {
            ViewModel.DeleteDocumentFromDisk(path);
            UpdateEmptyStates();
            UpdateStorageUi();
        }
    }

    private async Task ShowRenameDialogAsync(string path)
    {
        var input = new TextBox { Text = Path.GetFileName(path) };
        var dialog = new ContentDialog
        {
            Title = "Rename PDF",
            Content = input,
            PrimaryButtonText = "Rename",
            CloseButtonText = "Cancel",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        if (await dialog.ShowAsync() == ContentDialogResult.Primary)
        {
            ViewModel.RenameDocument(path, input.Text);
            UpdateEmptyStates();
        }
    }

    private async Task ShowFileInfoDialogAsync(string path)
    {
        string body;
        if (File.Exists(path))
        {
            var fi = new FileInfo(path);
            body = $"Name: {fi.Name}\nFolder: {fi.DirectoryName}\nSize: {OpenDocumentTab.FormatBytes(fi.Length)} ({fi.Length:N0} bytes)\nModified: {fi.LastWriteTime}";
        }
        else
        {
            body = $"File not found on disk:\n{path}";
        }

        var dialog = new ContentDialog
        {
            Title = "File Information",
            Content = new TextBlock { Text = body, TextWrapping = TextWrapping.Wrap, IsTextSelectionEnabled = true },
            CloseButtonText = "Close",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };
        await dialog.ShowAsync();
    }

    private void RevealInFileExplorer(string path)
    {
        try
        {
            if (File.Exists(path))
                Process.Start(new ProcessStartInfo("explorer.exe", $"/select,\"{path}\"") { UseShellExecute = true });
        }
        catch (Exception ex)
        {
            ViewModel.StatusMessage = $"Could not open File Explorer: {ex.Message}";
        }
    }

    // ==================== WORKSPACE TOOLBAR, TABS & SHORTCUTS ====================

    private void TabsList_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (sender is ListView lv && lv.SelectedItem is OpenDocumentTab tab)
            ViewModel.ActiveTab = tab;
    }

    private void CloseTab_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string path)
            ViewModel.CloseTabByPath(path);
    }

    private async void PrevPage_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel.ActiveTab is null || _currentPage <= 1) return;
        _currentPage--;
        await RenderActivePageAsync();
    }

    private async void NextPage_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel.ActiveTab is null || _currentPage >= ViewModel.ActiveTab.PageCount) return;
        _currentPage++;
        await RenderActivePageAsync();
    }

    private async void ZoomIn_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel.ActiveTab is null) return;
        _zoomFactor = Math.Min(3.0, Math.Round(_zoomFactor + 0.25, 2));
        await RenderActivePageAsync();
    }

    private async void ZoomOut_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel.ActiveTab is null) return;
        _zoomFactor = Math.Max(0.5, Math.Round(_zoomFactor - 0.25, 2));
        await RenderActivePageAsync();
    }

    private async void ToggleWorkspaceTextMode_Click(object sender, RoutedEventArgs e)
    {
        _showTextMode = !_showTextMode;
        WorkspaceViewModeBtn.Content = _showTextMode ? "Visual View" : "Text View";
        await RenderActivePageAsync();
    }

    private async void Undo_Click(object sender, RoutedEventArgs e) => await ViewModel.UndoAsync();
    private async void Redo_Click(object sender, RoutedEventArgs e) => await ViewModel.RedoAsync();

    private async void SaveAsCopy_Click(object sender, RoutedEventArgs e)
    {
        var tab = ViewModel.ActiveTab;
        if (tab is null) return;
        var dest = await PickSaveFileAsync($"{Path.GetFileNameWithoutExtension(tab.FileName)}_copy", ".pdf", "PDF Document");
        if (dest is null) return;
        File.Copy(tab.FilePath, dest, overwrite: true);
        ViewModel.RecordOperationActivity("Saved", "Saved PDF Copy", Path.GetFileName(dest), "Saved copy locally", "\uE74E", "Green");
        await ViewModel.OpenFileAsync(dest, recordActivity: false);
    }

    private void PrintActive_Click(object sender, RoutedEventArgs e)
    {
        var tab = ViewModel.ActiveTab;
        if (tab is null) return;
        try
        {
            Process.Start(new ProcessStartInfo(tab.FilePath) { Verb = "print", UseShellExecute = true });
            ViewModel.RecordOperationActivity("Printed", "Sent to Printer", tab.FileName, "Windows print dialog", "\uE749", "Blue");
        }
        catch (Exception ex)
        {
            ViewModel.StatusMessage = $"Windows print could not launch directly ({ex.Message}). Open in default viewer to print.";
        }
    }

    private async void FindInPdf_Click(object sender, RoutedEventArgs e)
    {
        var tab = ViewModel.ActiveTab;
        if (tab is null) return;
        var q = FindInPdfBox.Text?.Trim() ?? string.Empty;
        if (string.IsNullOrEmpty(q))
        {
            FindInPdfResultText.Text = "";
            return;
        }
        var pages = await ViewModel.PdfEngine.SearchTextPagesAsync(tab.FilePath, q);
        _findMatchPages = pages.ToList();
        if (_findMatchPages.Count == 0)
        {
            _findMatchIndex = -1;
            FindInPdfResultText.Text = $"No text matches found for '{q}'.";
        }
        else
        {
            _findMatchIndex = 0;
            FindInPdfResultText.Text = $"Match 1/{_findMatchPages.Count} — Pages: {string.Join(", ", _findMatchPages.Take(10))}";
            _currentPage = _findMatchPages[0];
            await RenderActivePageAsync();
        }
    }

    // Keyboard Accelerators
    private async void Shortcut_Open_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; await PickAndOpenPdfsAsync(); }
    private void Shortcut_Save_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; SaveAsCopy_Click(sender, new RoutedEventArgs()); }
    private void Shortcut_SaveAs_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; SaveAsCopy_Click(sender, new RoutedEventArgs()); }
    private void Shortcut_Close_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; if (ViewModel.ActiveTab is not null) ViewModel.CloseTabByPath(ViewModel.ActiveTab.FilePath); }
    private void Shortcut_Find_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; if (_activeSection == "Workspace") FindInPdfBox.Focus(FocusState.Programmatic); else TopSearchBox.Focus(FocusState.Programmatic); }
    private void Shortcut_Print_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; PrintActive_Click(sender, new RoutedEventArgs()); }
    private async void Shortcut_Undo_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; await ViewModel.UndoAsync(); }
    private async void Shortcut_Redo_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; await ViewModel.RedoAsync(); }
    private void Shortcut_Back_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; NavigateBack_Click(sender, new RoutedEventArgs()); }
    private void Shortcut_Escape_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args)
    {
        if (GlobalSearchOverlay.Visibility == Visibility.Visible)
        {
            args.Handled = true;
            ClearSearch_Click(sender, new RoutedEventArgs());
        }
    }
    private void Shortcut_NavHome_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; SwitchSection("Home"); }
    private void Shortcut_NavDocs_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; SwitchSection("AllDocuments"); }
    private void Shortcut_NavRecent_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; SwitchSection("Recent"); }
    private void Shortcut_NavFav_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; SwitchSection("Favorites"); }
    private void Shortcut_NavTools_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; SwitchSection("PdfTools"); }
    private void Shortcut_NavSettings_Invoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args) { args.Handled = true; SwitchSection("Settings"); }

    // ==================== ALL 20 TOOL IMPLEMENTATIONS ====================

    private async Task RunWithBusyAsync(string label, Func<Task> work)
    {
        WorkspaceBusyLabel.Text = label;
        WorkspaceBusyOverlay.Visibility = Visibility.Visible;
        WorkspaceBusyRing.IsActive = true;
        try
        {
            await work();
        }
        catch (Exception ex)
        {
            AppLogger.Error(label, ex);
            ToolResultOutputText.Text = $"Error: {ex.Message}";
            ViewModel.StatusMessage = $"Error: {ex.Message}";
        }
        finally
        {
            WorkspaceBusyRing.IsActive = false;
            WorkspaceBusyOverlay.Visibility = Visibility.Collapsed;
        }
    }

    private async Task<string?> PickSaveFileAsync(string suggestedName, string ext, string label)
    {
        var picker = new FileSavePicker { SuggestedFileName = suggestedName };
        picker.FileTypeChoices.Add(label, new List<string> { ext });
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var file = await picker.PickSaveFileAsync();
        return file?.Path;
    }

    private bool TryGetActiveTab(string action, [NotNullWhen(true)] out OpenDocumentTab? tab)
    {
        tab = ViewModel.ActiveTab;
        if (tab is not null) return true;
        string msg = $"Open a PDF document first to {action}.";
        ToolResultOutputText.Text = msg;
        ViewModel.StatusMessage = msg;
        return false;
    }

    private async void ToolAddText_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("add text", out var tab)) return;
        string text = EditOverlayTextBox.Text?.Trim() ?? string.Empty;
        if (string.IsNullOrEmpty(text)) { ToolResultOutputText.Text = "Enter text in the Edit box first."; return; }
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "edited");
        await RunWithBusyAsync("Applying text overlay...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Add text overlay");
            var res = await ViewModel.PdfEngine.AddTextOverlayAsync(tab.FilePath, _currentPage, text, 54, 72, 13, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Edited", "Edited", Path.GetFileName(res.OutputPath), res.Message, "\uE70F", "Amber");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolAddAnnotation_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("add annotations", out var tab) || sender is not Button btn || btn.Tag is not string kind) return;
        string note = string.IsNullOrWhiteSpace(EditOverlayTextBox.Text) ? $"{kind} note" : EditOverlayTextBox.Text.Trim();
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, kind.ToLowerInvariant());
        await RunWithBusyAsync($"Adding {kind}...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, $"Add {kind}");
            var res = await ViewModel.PdfEngine.AddAnnotationAsync(tab.FilePath, _currentPage, kind, note, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Annotated", $"Annotated ({kind})", Path.GetFileName(res.OutputPath), res.Message, "\uE7E6", "Amber");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolSplit_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("split pages", out var tab)) return;
        int from = int.TryParse(SplitFromBox.Text, out var s) ? s : 1;
        int to = int.TryParse(SplitToBox.Text, out var en) ? en : tab.PageCount;
        string? outPath = await PickSaveFileAsync($"{Path.GetFileNameWithoutExtension(tab.FileName)}_p{from}-{to}", ".pdf", "PDF Document");
        if (outPath is null) return;
        await RunWithBusyAsync("Splitting pages...", async () =>
        {
            var res = await ViewModel.PdfEngine.SplitRangeAsync(tab.FilePath, from, to, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Split", "Split PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE8C6", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolRotate_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("rotate pages", out var tab)) return;
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "rotated");
        await RunWithBusyAsync("Rotating page 90°...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Rotate page 90°");
            var res = await ViewModel.PdfEngine.RotatePageAsync(tab.FilePath, _currentPage - 1, 90, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Rotated", "Rotated Page", Path.GetFileName(res.OutputPath), res.Message, "\uE7AD", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolOrganize_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("reorganize pages", out var tab)) return;
        var tokens = (PageOrderBox.Text ?? string.Empty).Split(new[] { ',', ' ', ';' }, StringSplitOptions.RemoveEmptyEntries);
        var order = new List<int>();
        foreach (var tok in tokens)
        {
            if (int.TryParse(tok, out var num)) order.Add(num);
        }
        if (order.Count == 0) { ToolResultOutputText.Text = "Enter comma-separated page numbers (e.g. 2,1,3)."; return; }

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "organized");
        await RunWithBusyAsync("Reorganizing pages...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Organize pages");
            var res = await ViewModel.PdfEngine.OrganizePagesAsync(tab.FilePath, order, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Organized", "Organized Pages", Path.GetFileName(res.OutputPath), res.Message, "\uE8A9", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolMerge_Click(object sender, RoutedEventArgs e) => await RunMergeDialogAsync();

    private async Task RunMergeDialogAsync()
    {
        IReadOnlyList<string> paths;
        if (ViewModel.OpenTabs.Count >= 2)
        {
            paths = ViewModel.OpenTabs.Select(t => t.FilePath).ToList();
        }
        else
        {
            var picker = new FileOpenPicker();
            picker.FileTypeFilter.Add(".pdf");
            InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
            var picked = await picker.PickMultipleFilesAsync();
            if (picked is null || picked.Count < 2)
            {
                ViewModel.StatusMessage = "Select at least 2 PDF files to merge.";
                return;
            }
            paths = picked.Select(f => f.Path).ToList();
        }

        string? outPath = await PickSaveFileAsync("PaperPilot_Merged", ".pdf", "PDF Document");
        if (outPath is null) return;
        SwitchSection("Workspace");
        await RunWithBusyAsync($"Merging {paths.Count} files...", async () =>
        {
            var res = await ViewModel.PdfEngine.MergeAsync(paths, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Merged", $"Merged {paths.Count} files", Path.GetFileName(res.OutputPath), res.Message, "\uE8FD", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolCompress_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("compress this PDF", out var tab)) return;
        string presetTag = (CompressPresetCombo?.SelectedItem as ComboBoxItem)?.Tag?.ToString() ?? "Medium";
        if (!Enum.TryParse<PdfCompressionPreset>(presetTag, out var preset)) preset = PdfCompressionPreset.Medium;

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, $"compressed_{preset.ToString().ToLowerInvariant()}");
        await RunWithBusyAsync($"Compressing PDF ({preset})...", async () =>
        {
            var res = await ViewModel.PdfEngine.CompressWithPresetAsync(tab.FilePath, preset, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Compressed", $"Compressed ({preset})", Path.GetFileName(res.OutputPath), res.Message, "\uE73F", "Green");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolWatermark_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("apply a watermark", out var tab)) return;
        string wm = string.IsNullOrWhiteSpace(WatermarkTextBox.Text) ? "CONFIDENTIAL" : WatermarkTextBox.Text.Trim();
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "watermarked");
        await RunWithBusyAsync("Applying watermark & page numbers...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Watermark");
            var res = await ViewModel.PdfEngine.AddWatermarkAndPageNumbersAsync(tab.FilePath, wm, true, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Watermarked", "Watermarked PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE8EC", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolToDocx_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("convert to DOCX", out var tab)) return;
        string? dest = await PickSaveFileAsync(Path.GetFileNameWithoutExtension(tab.FileName), ".docx", "Word Document");
        if (dest is null) return;
        await RunWithBusyAsync("Converting PDF to DOCX...", async () =>
        {
            var res = await ViewModel.PdfEngine.ConvertPdfToDocxAsync(tab.FilePath, dest);
            ToolResultOutputText.Text = res.Message;
            if (res.Success) ViewModel.RecordOperationActivity("Converted", "Converted to DOCX", Path.GetFileName(dest), res.Message, "\uE8AB", "Cyan");
        });
    }

    private async void ToolToXlsx_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("convert to XLSX", out var tab)) return;
        string? dest = await PickSaveFileAsync(Path.GetFileNameWithoutExtension(tab.FileName), ".xlsx", "Excel Workbook");
        if (dest is null) return;
        await RunWithBusyAsync("Converting PDF to XLSX...", async () =>
        {
            var res = await ViewModel.PdfEngine.ConvertPdfToXlsxAsync(tab.FilePath, dest);
            ToolResultOutputText.Text = res.Message;
            if (res.Success) ViewModel.RecordOperationActivity("Converted", "Converted to XLSX", Path.GetFileName(dest), res.Message, "\uE8AB", "Cyan");
        });
    }

    private async void ToolToTxt_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("export text", out var tab)) return;
        string? dest = await PickSaveFileAsync(Path.GetFileNameWithoutExtension(tab.FileName), ".txt", "Text File");
        if (dest is null) return;
        await RunWithBusyAsync("Exporting PDF text...", async () =>
        {
            var res = await ViewModel.PdfEngine.ConvertPdfToTextAsync(tab.FilePath, dest);
            ToolResultOutputText.Text = res.Message;
            if (res.Success) ViewModel.RecordOperationActivity("Converted", "Exported Text", Path.GetFileName(dest), res.Message, "\uE8C1", "Cyan");
        });
    }

    private async void ToolToPng_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("export PNGs", out var tab)) return;
        var folderPicker = new FolderPicker();
        folderPicker.FileTypeFilter.Add("*");
        InitializeWithWindow.Initialize(folderPicker, WindowNative.GetWindowHandle(this));
        var folder = await folderPicker.PickSingleFolderAsync();
        if (folder is null) return;
        await RunWithBusyAsync("Exporting PDF pages to PNG...", async () =>
        {
            int count = await _renderer.ExportAllPagesToPngAsync(tab.FilePath, folder.Path);
            ToolResultOutputText.Text = $"Exported {count} page PNG(s) to {folder.Path}.";
            ViewModel.RecordOperationActivity("Converted", "Exported PNGs", tab.FileName, $"{count} page image(s)", "\uE8AB", "Cyan");
        });
    }

    private async void ToolDocxToPdf_Click(object sender, RoutedEventArgs e)
    {
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".docx");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var docx = await picker.PickSingleFileAsync();
        if (docx is null) return;
        string outPdf = ViewModel.BuildDefaultOutputPath(docx.Path, "converted");
        await RunWithBusyAsync("Converting DOCX to PDF...", async () =>
        {
            var res = await ViewModel.PdfEngine.ConvertDocxToPdfAsync(docx.Path, outPdf);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Converted", "DOCX to PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE8AB", "Cyan");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolScanImages_Click(object sender, RoutedEventArgs e) => await RunImagesToPdfAsync();

    private async Task RunImagesToPdfAsync()
    {
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".png");
        picker.FileTypeFilter.Add(".jpg");
        picker.FileTypeFilter.Add(".jpeg");
        picker.FileTypeFilter.Add(".bmp");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var images = await picker.PickMultipleFilesAsync();
        if (images is null || images.Count == 0) return;

        string? outPdf = await PickSaveFileAsync("PaperPilot_Scan", ".pdf", "PDF Document");
        if (outPdf is null) return;
        SwitchSection("Workspace");
        await RunWithBusyAsync($"Building PDF from {images.Count} image(s)...", async () =>
        {
            var res = await ViewModel.PdfEngine.ImagesToPdfAsync(images.Select(i => i.Path).ToList(), outPdf);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Scanned", "Scanned to PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE722", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolRunOcr_Click(object sender, RoutedEventArgs e) => await RunOcrOnActivePageAsync();

    private async Task RunOcrOnActivePageAsync()
    {
        if (!TryGetActiveTab("run offline OCR", out var tab)) return;
        await RunWithBusyAsync("Running 100% offline Windows OCR...", async () =>
        {
            string ocrText = await _renderer.RunOfflineWindowsOcrAsync(tab.FilePath, _currentPage, ViewModel.Settings.OcrLanguageTag);
            _showTextMode = true;
            WorkspaceViewModeBtn.Content = "Visual View";
            WorkspaceImageScroll.Visibility = Visibility.Collapsed;
            WorkspaceTextScroll.Visibility = Visibility.Visible;
            WorkspaceTextHeader.Text = $"Offline Windows OCR — {tab.FileName} (Page {_currentPage})";
            WorkspaceTextBody.Text = string.IsNullOrWhiteSpace(ocrText) ? "(No recognizable text detected on this page.)" : ocrText;
            ToolResultOutputText.Text = $"OCR completed locally ({ocrText.Length} characters recognized).";
            ViewModel.RecordOperationActivity("OCR", "Ran Offline OCR", tab.FileName, $"Page {_currentPage}", "\uE8C1", "Green");
        });
    }

    private async void ToolSign_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("sign this PDF", out var tab)) return;
        string signer = string.IsNullOrWhiteSpace(SignerNameBox.Text) ? "PaperPilot User" : SignerNameBox.Text.Trim();
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "signed");
        await RunWithBusyAsync("Signing PDF...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Sign PDF");
            var res = await ViewModel.PdfEngine.SignPdfAsync(tab.FilePath, _currentPage, signer, null, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Signed", "Signed PDF", Path.GetFileName(res.OutputPath), res.Message, "\uEE56", "Green");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolBulkSign_Click(object sender, RoutedEventArgs e) => await RunBulkSignDialogAsync();

    private async Task RunBulkSignDialogAsync()
    {
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".pdf");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var files = await picker.PickMultipleFilesAsync();
        if (files is null || files.Count == 0) return;

        string signer = string.IsNullOrWhiteSpace(SignerNameBox.Text) ? "PaperPilot User" : SignerNameBox.Text.Trim();
        string outDir = Path.Combine(ViewModel.Settings.DefaultSaveDirectory, "BulkSigned");
        SwitchSection("Workspace");
        await RunWithBusyAsync($"Bulk signing {files.Count} PDF(s)...", async () =>
        {
            var results = await ViewModel.PdfEngine.BulkSignPdfsAsync(files.Select(f => f.Path).ToList(), signer, null, outDir);
            int ok = results.Count(r => r.Success);
            ToolResultOutputText.Text = $"Bulk signed {ok}/{results.Count} PDF(s) into {outDir}.";
            ViewModel.RecordOperationActivity("BulkSigned", $"Bulk Signed {ok} PDFs", Path.GetFileName(outDir), ToolResultOutputText.Text, "\uE762", "Green");
            var first = results.FirstOrDefault(r => r.Success && r.OutputPath is not null);
            if (first?.OutputPath is not null) await ViewModel.OpenFileAsync(first.OutputPath, recordActivity: false);
        });
    }

    private async void ToolCreateForm_Click(object sender, RoutedEventArgs e) => await RunCreateFormAsync();

    private async Task RunCreateFormAsync()
    {
        string? outPath = await PickSaveFileAsync("PaperPilot_Form", ".pdf", "PDF Document");
        if (outPath is null) return;
        SwitchSection("Workspace");
        var fields = new List<(string, string, string)>
        {
            ("Full Name", "Text Field", ""),
            ("Email Address", "Text Field", ""),
            ("Department / Organization", "Dropdown", ""),
            ("Date", "Date Field", DateTime.Now.ToString("yyyy-MM-dd")),
            ("Confirmed & Approved", "Checkbox", "[ ] Yes   [ ] No"),
            ("Additional Remarks", "Multiline Text", "")
        };
        await RunWithBusyAsync("Creating structured form PDF...", async () =>
        {
            var res = await ViewModel.PdfEngine.CreateFillableFormPdfAsync("PaperPilot Document Form", fields, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Form", "Created Form PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE9D5", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolProtect_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("encrypt this PDF", out var tab)) return;
        string pwd = ProtectPasswordBox.Password;
        if (string.IsNullOrWhiteSpace(pwd)) { ToolResultOutputText.Text = "Enter a password in the Protect box first."; return; }
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "protected");
        await RunWithBusyAsync("Encrypting PDF...", async () =>
        {
            var res = await ViewModel.PdfEngine.ProtectPdfAsync(tab.FilePath, pwd, pwd, true, false, false, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success) ViewModel.RecordOperationActivity("Protected", "Protected PDF", Path.GetFileName(outPath), res.Message, "\uE72E", "Green");
        });
    }

    private async void ToolScrubMeta_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("scrub PDF metadata", out var tab)) return;
        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "clean");
        await RunWithBusyAsync("Scrubbing PDF metadata...", async () =>
        {
            var res = await ViewModel.PdfEngine.ScrubMetadataAsync(tab.FilePath, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Scrubbed", "Scrubbed Metadata", Path.GetFileName(res.OutputPath), res.Message, "\uE72E", "Green");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolRedact_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("redact terms", out var tab)) return;
        var terms = (RedactTermsBox.Text ?? string.Empty).Split(',', StringSplitOptions.RemoveEmptyEntries);
        if (terms.Length == 0) { ToolResultOutputText.Text = "Enter comma-separated terms to redact permanently."; return; }
        if (!await ConfirmActionAsync("Permanently Redact PDF?", $"Permanently strip {terms.Length} sensitive term(s) from the redacted output copy? Redacted content cannot be recovered from the output PDF.", "Redact Permanently"))
            return;

        string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "redacted");
        await RunWithBusyAsync("Permanently redacting & verifying...", async () =>
        {
            var res = await ViewModel.PdfEngine.RedactTermsPermanentlyAsync(tab.FilePath, terms, outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Redacted", "Redacted PDF", Path.GetFileName(res.OutputPath), res.Message, "\uE71A", "Red");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolCompare_Click(object sender, RoutedEventArgs e) => await RunCompareDialogAsync();

    private async Task RunCompareDialogAsync()
    {
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".pdf");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var picked = await picker.PickMultipleFilesAsync();
        if (picked is null || picked.Count < 2)
        {
            ViewModel.StatusMessage = "Select 2 PDF files to compare.";
            return;
        }
        string reportPath = ViewModel.BuildDefaultOutputPath(picked[0].Path, "compare_report");
        SwitchSection("Workspace");
        await RunWithBusyAsync("Comparing PDF documents line-by-line...", async () =>
        {
            var cmp = await ViewModel.PdfEngine.ComparePdfsDetailedAsync(picked[0].Path, picked[1].Path, reportPath);
            ToolResultOutputText.Text = cmp.Summary;
            ViewModel.RecordOperationActivity("Compared", "Compared 2 PDFs", Path.GetFileName(reportPath), cmp.Summary, "\uE9A1", "Blue");
            if (cmp.ReportOutputPath is not null) await ViewModel.OpenFileAsync(cmp.ReportOutputPath, recordActivity: false);
        });
    }

    private async void ToolLocalAi_Click(object sender, RoutedEventArgs e) => await RunLocalAiAnalysisAsync();

    private async Task RunLocalAiAnalysisAsync()
    {
        if (!TryGetActiveTab("analyze this PDF offline", out var tab)) return;
        await RunWithBusyAsync("Analyzing PDF offline...", async () =>
        {
            string summary = await ViewModel.PdfEngine.RunLocalDocumentAnalysisAsync(tab.FilePath, AiPromptBox.Text ?? string.Empty);
            ToolResultOutputText.Text = summary;
            ViewModel.RecordOperationActivity("Analyzed", "Local PDF Analysis", tab.FileName, "100% Offline analyzer", "\uE99A", "Blue");
        });
    }

    private async void ToolCreateTemplate_Click(object sender, RoutedEventArgs e) => await RunCreateTemplateAsync();

    private async Task RunCreateTemplateAsync()
    {
        var template = ViewModel.Templates[0];
        string? outPath = await PickSaveFileAsync($"PaperPilot_{template.Id}", ".pdf", "PDF Document");
        if (outPath is null) return;
        SwitchSection("Workspace");
        await RunWithBusyAsync($"Creating {template.Name}...", async () =>
        {
            var res = await ViewModel.PdfEngine.CreateFromTemplateAsync(template, template.DefaultHeading, "Created locally with PaperPilot.", outPath);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Template", "Created from Template", Path.GetFileName(res.OutputPath), res.Message, "\uE8F9", "Blue");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async void ToolBatchCompress_Click(object sender, RoutedEventArgs e)
    {
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".pdf");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var files = await picker.PickMultipleFilesAsync();
        if (files is null || files.Count == 0) return;

        string outDir = Path.Combine(ViewModel.Settings.DefaultSaveDirectory, "BatchOutput");
        await RunWithBusyAsync($"Batch compressing {files.Count} PDF(s)...", async () =>
        {
            var results = await ViewModel.PdfEngine.RunBatchOperationAsync(files.Select(f => f.Path).ToList(), "Compress", outDir);
            int ok = results.Count(r => r.Success);
            ToolResultOutputText.Text = $"Batch compressed {ok}/{results.Count} PDF(s) into {outDir}.";
            ViewModel.RecordOperationActivity("Batch", $"Batch Compressed {ok} PDFs", Path.GetFileName(outDir), ToolResultOutputText.Text, "\uE8F9", "Green");
        });
    }

    // ==================== DRAG & DROP ====================

    private void RootGrid_DragOver(object sender, DragEventArgs e)
    {
        e.AcceptedOperation = DataPackageOperation.Copy;
        if (e.DragUIOverride is not null)
        {
            e.DragUIOverride.Caption = "Open PDF in PaperPilot";
            e.DragUIOverride.IsCaptionVisible = true;
        }
        SetDropZoneHighlight(true);
    }

    private void RootGrid_DragLeave(object sender, DragEventArgs e)
    {
        SetDropZoneHighlight(false);
    }

    private void SetDropZoneHighlight(bool active)
    {
        if (HomeDropZoneRect is null) return;
        if (active)
        {
            bool isDark = RootGrid.ActualTheme == ElementTheme.Dark;
            HomeDropZoneRect.Fill = new SolidColorBrush(isDark ? Color.FromArgb(255, 24, 52, 94) : Color.FromArgb(255, 230, 242, 255));
        }
        else
        {
            HomeDropZoneRect.ClearValue(Microsoft.UI.Xaml.Shapes.Shape.FillProperty);
        }
    }

    private async void RootGrid_Drop(object sender, DragEventArgs e)
    {
        SetDropZoneHighlight(false);
        if (!e.DataView.Contains(StandardDataFormats.StorageItems)) return;
        var items = await e.DataView.GetStorageItemsAsync();
        bool openedAny = false;
        var rejected = new List<string>();

        HomeUploadStatusBanner.Visibility = Visibility.Collapsed;
        HomeUploadProgressBar.Visibility = Visibility.Visible;
        try
        {
            foreach (var item in items.OfType<StorageFile>())
            {
                var (isValid, _) = NavigationCoordinator.ValidatePdfExtension(item.Path);
                if (!isValid)
                {
                    rejected.Add(item.Name);
                    continue;
                }

                if (await ViewModel.OpenFileAsync(item.Path))
                    openedAny = true;
            }
        }
        finally
        {
            HomeUploadProgressBar.Visibility = Visibility.Collapsed;
        }

        if (rejected.Count > 0)
        {
            string msg = $"Unsupported file type skipped: {string.Join(", ", rejected.Take(3))}. Only PDF (.pdf) files are supported.";
            ShowUploadBanner(msg);
            ViewModel.StatusMessage = msg;
        }

        if (openedAny) SwitchSection("Workspace");
    }
}
