using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices.WindowsRuntime;
using System.Threading.Tasks;
using Microsoft.UI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Imaging;
using Microsoft.UI.Xaml.Shapes;
using PaperPilot.Windows.Models;
using PaperPilot.Windows.Services;
using Windows.Graphics.Imaging;
using Windows.Storage.Pickers;
using Windows.Storage.Streams;
using WinRT.Interop;
using Color = Windows.UI.Color;
using Path = System.IO.Path;

namespace PaperPilot.Windows.Views;

/// <summary>
/// Complete Signature Studio (Draw Signature Ink Canvas -> Transparent PNG, Type Signature,
/// Upload Signature PNG/JPG/JPEG with Preview/Crop/Resize/Rotate, Saved Signatures SQLite Library,
/// AND X.509 Certificate Digital Signing + Verification), Dedicated Batch Processing Workspace,
/// and Help & Support Diagnostics View.
/// </summary>
public sealed partial class MainWindow
{
    private readonly BatchProcessingCoordinator _batchCoordinator;
    private readonly ObservableCollection<BatchJobItem> _batchQueue = new();
    private string _batchOutputDirectory = string.Empty;

    private void InitializeUltimateModules()
    {
        _batchOutputDirectory = Path.Combine(ViewModel.Settings.DefaultSaveDirectory, "BatchOutput");
        if (BatchOutputDirBox is not null) BatchOutputDirBox.Text = _batchOutputDirectory;
        if (BatchQueueListView is not null) BatchQueueListView.ItemsSource = _batchQueue;
        RefreshHelpDiagnostics();
    }

    // ==================== COMPLETE SIGNATURE STUDIO (DRAW + TYPE + UPLOAD + SAVED + X.509 CERT) ====================

    private async void OpenSignatureStudio_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("open the Signature Studio", out var tab)) return;

        // Shared placement controls
        var xBox = new TextBox { Header = "X (pt)", Text = "360", Width = 84 };
        var yBox = new TextBox { Header = "Y (pt)", Text = "690", Width = 84 };
        var wBox = new TextBox { Header = "Width (pt)", Text = "185", Width = 84 };
        var hBox = new TextBox { Header = "Height (pt)", Text = "66", Width = 84 };
        var rotBox = new TextBox { Header = "Rotate (°)", Text = "0", Width = 84 };
        var dateStampCheck = new CheckBox { Content = "Include signer & date caption", IsChecked = true };
        var saveReuseCheck = new CheckBox { Content = "Save this signature for reuse", IsChecked = true };

        // ---- Tab 1: DRAW SIGNATURE (real pointer/mouse/stylus canvas exported to transparent PNG) ----
        var drawCanvas = new Canvas
        {
            Width = 420,
            Height = 150,
            Background = new SolidColorBrush(Colors.Transparent)
        };
        var drawFrame = new Border
        {
            Width = 424,
            Height = 154,
            Background = new SolidColorBrush(Color.FromArgb(255, 248, 250, 252)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(255, 148, 163, 184)),
            BorderThickness = new Thickness(1.2),
            CornerRadius = new CornerRadius(8),
            Child = drawCanvas
        };
        Polyline? activeStroke = null;
        bool isDrawing = false;
        var drawColor = Color.FromArgb(255, 15, 23, 42);

        drawCanvas.PointerPressed += (s, args) =>
        {
            isDrawing = true;
            var pt = args.GetCurrentPoint(drawCanvas).Position;
            activeStroke = new Polyline
            {
                Stroke = new SolidColorBrush(drawColor),
                StrokeThickness = 2.6,
                StrokeLineJoin = PenLineJoin.Round,
                StrokeStartLineCap = PenLineCap.Round,
                StrokeEndLineCap = PenLineCap.Round
            };
            activeStroke.Points.Add(pt);
            drawCanvas.Children.Add(activeStroke);
            drawCanvas.CapturePointer(args.Pointer);
        };
        drawCanvas.PointerMoved += (s, args) =>
        {
            if (!isDrawing || activeStroke is null) return;
            var pt = args.GetCurrentPoint(drawCanvas).Position;
            if (pt.X >= 0 && pt.Y >= 0 && pt.X <= drawCanvas.Width && pt.Y <= drawCanvas.Height)
                activeStroke.Points.Add(pt);
        };
        drawCanvas.PointerReleased += (s, args) =>
        {
            isDrawing = false;
            activeStroke = null;
            drawCanvas.ReleasePointerCapture(args.Pointer);
        };

        var clearDrawBtn = new Button { Content = "Clear Canvas" };
        clearDrawBtn.Click += (_, _) => drawCanvas.Children.Clear();
        var drawSignerBox = new TextBox { Header = "Signature Name", Text = string.IsNullOrWhiteSpace(SignerNameBox.Text) ? "My Drawn Signature" : SignerNameBox.Text.Trim() };
        var drawPanel = new StackPanel { Spacing = 8 };
        drawPanel.Children.Add(new TextBlock { Text = "Draw with mouse, touch, or stylus below (saved as transparent PNG):", FontSize = 12 });
        drawPanel.Children.Add(drawFrame);
        drawPanel.Children.Add(clearDrawBtn);
        drawPanel.Children.Add(drawSignerBox);

        // ---- Tab 2: TYPE SIGNATURE ----
        var typeNameBox = new TextBox { Header = "Full Name / Initials", Text = string.IsNullOrWhiteSpace(SignerNameBox.Text) ? "PaperPilot User" : SignerNameBox.Text.Trim() };
        var typeFontCombo = new ComboBox { Header = "Signature Style", SelectedIndex = 0, HorizontalAlignment = HorizontalAlignment.Stretch };
        typeFontCombo.Items.Add(new ComboBoxItem { Content = "Segoe Script" });
        typeFontCombo.Items.Add(new ComboBoxItem { Content = "Gabriola" });
        typeFontCombo.Items.Add(new ComboBoxItem { Content = "Georgia" });
        typeFontCombo.Items.Add(new ComboBoxItem { Content = "Times New Roman" });
        var typePreview = new TextBlock { Text = typeNameBox.Text, FontFamily = new FontFamily("Segoe Script"), FontSize = 26, Margin = new Thickness(6, 10, 6, 10) };
        typeNameBox.TextChanged += (_, _) => typePreview.Text = typeNameBox.Text;
        typeFontCombo.SelectionChanged += (_, _) =>
        {
            if (typeFontCombo.SelectedItem is ComboBoxItem ci && ci.Content is string f)
                typePreview.FontFamily = new FontFamily(f);
        };
        var typePanel = new StackPanel { Spacing = 8 };
        typePanel.Children.Add(typeNameBox);
        typePanel.Children.Add(typeFontCombo);
        typePanel.Children.Add(new Border
        {
            BorderBrush = new SolidColorBrush(Color.FromArgb(120, 148, 163, 184)),
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(8),
            Padding = new Thickness(10),
            Child = typePreview
        });

        // ---- Tab 3: UPLOAD SIGNATURE IMAGE (PNG/JPG/JPEG with live preview + crop) ----
        string? uploadedImagePath = null;
        var uploadPreview = new Image { Height = 110, Stretch = Stretch.Uniform };
        var uploadInfoText = new TextBlock { Text = "No signature image chosen yet (PNG with transparency, JPG, JPEG, BMP).", FontSize = 12, TextWrapping = TextWrapping.Wrap };
        var uploadCropL = new Slider { Header = "Crop Left (%)", Minimum = 0, Maximum = 40, Value = 0 };
        var uploadCropR = new Slider { Header = "Crop Right (%)", Minimum = 0, Maximum = 40, Value = 0 };
        var uploadCropT = new Slider { Header = "Crop Top (%)", Minimum = 0, Maximum = 40, Value = 0 };
        var uploadCropB = new Slider { Header = "Crop Bottom (%)", Minimum = 0, Maximum = 40, Value = 0 };
        var uploadPickBtn = new Button { Content = "Upload Signature Image (PNG / JPG)..." };
        var uploadClearBtn = new Button { Content = "Clear Upload" };
        uploadPickBtn.Click += async (_, _) =>
        {
            var picker = new FileOpenPicker();
            picker.FileTypeFilter.Add(".png");
            picker.FileTypeFilter.Add(".jpg");
            picker.FileTypeFilter.Add(".jpeg");
            picker.FileTypeFilter.Add(".bmp");
            InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
            var picked = await picker.PickSingleFileAsync();
            if (picked is null) return;
            uploadedImagePath = picked.Path;
            uploadInfoText.Text = $"Selected: {picked.Name} ({OpenDocumentTab.FormatBytes(new FileInfo(picked.Path).Length)})";
            try { uploadPreview.Source = new BitmapImage(new Uri(picked.Path)); } catch { }
        };
        uploadClearBtn.Click += (_, _) =>
        {
            uploadedImagePath = null;
            uploadPreview.Source = null;
            uploadInfoText.Text = "Signature image cleared.";
        };
        var uploadBtnRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        uploadBtnRow.Children.Add(uploadPickBtn);
        uploadBtnRow.Children.Add(uploadClearBtn);
        var uploadPanel = new StackPanel { Spacing = 6 };
        uploadPanel.Children.Add(uploadBtnRow);
        uploadPanel.Children.Add(uploadInfoText);
        uploadPanel.Children.Add(new Border
        {
            BorderBrush = new SolidColorBrush(Color.FromArgb(120, 148, 163, 184)),
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(8),
            Padding = new Thickness(6),
            MinHeight = 118,
            Child = uploadPreview
        });
        uploadPanel.Children.Add(uploadCropL);
        uploadPanel.Children.Add(uploadCropR);
        uploadPanel.Children.Add(uploadCropT);
        uploadPanel.Children.Add(uploadCropB);

        // ---- Tab 4: SAVED SIGNATURES LIBRARY ----
        var savedList = new ListView { SelectionMode = ListViewSelectionMode.Single, MaxHeight = 200 };
        var savedRecords = new ObservableCollection<SavedSignatureRecord>(ViewModel.Persistence.GetSavedSignatures());
        savedList.ItemsSource = savedRecords;
        savedList.DisplayMemberPath = "Name";
        var deleteSavedBtn = new Button { Content = "Delete Selected Saved Signature" };
        deleteSavedBtn.Click += (_, _) =>
        {
            if (savedList.SelectedItem is SavedSignatureRecord rec)
            {
                ViewModel.Persistence.DeleteSavedSignature(rec.Id);
                savedRecords.Remove(rec);
            }
        };
        var savedPanel = new StackPanel { Spacing = 8 };
        savedPanel.Children.Add(new TextBlock { Text = savedRecords.Count == 0 ? "No saved signatures yet. Save one from Draw, Type, or Upload." : "Select a saved signature to reuse on this PDF:", FontSize = 12 });
        savedPanel.Children.Add(savedList);
        savedPanel.Children.Add(deleteSavedBtn);

        // ---- Tab 5: DIGITAL CERTIFICATE (X.509 .PFX / Windows Store) ----
        string? pickedPfxPath = null;
        var pfxInfoText = new TextBlock { Text = "Option A: Pick a .pfx/.p12 certificate file, OR Option B: select an installed Windows certificate below.", FontSize = 11.5, TextWrapping = TextWrapping.Wrap };
        var pfxPickBtn = new Button { Content = "Browse .PFX / .P12 Certificate..." };
        pfxPickBtn.Click += async (_, _) =>
        {
            var picker = new FileOpenPicker();
            picker.FileTypeFilter.Add(".pfx");
            picker.FileTypeFilter.Add(".p12");
            InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
            var f = await picker.PickSingleFileAsync();
            if (f is null) return;
            pickedPfxPath = f.Path;
            pfxInfoText.Text = $"Certificate File: {f.Name}";
        };
        var pfxPwdBox = new PasswordBox { Header = "Certificate Password (.pfx/.p12)" };
        var installedCerts = ViewModel.PdfEngine.ListInstalledUserCertificates();
        var winCertCombo = new ComboBox { Header = $"Windows Certificate Store ({installedCerts.Count} found)", HorizontalAlignment = HorizontalAlignment.Stretch };
        foreach (var c in installedCerts)
            winCertCombo.Items.Add(new ComboBoxItem { Content = c.DisplayLabel, Tag = c.Thumbprint });
        if (winCertCombo.Items.Count > 0) winCertCombo.SelectedIndex = 0;

        var certReasonBox = new TextBox { Header = "Signing Reason", Text = "I approve this document" };
        var certLocBox = new TextBox { Header = "Location", Text = Environment.MachineName };
        var certPanel = new StackPanel { Spacing = 8 };
        certPanel.Children.Add(new TextBlock
        {
            Text = "Cryptographic X.509 Digital Signature (RFC 5652 CMS/PKCS#7 SHA-256) — separately verifiable for document tamper detection.",
            FontSize = 11.5,
            TextWrapping = TextWrapping.Wrap
        });
        certPanel.Children.Add(pfxPickBtn);
        certPanel.Children.Add(pfxInfoText);
        certPanel.Children.Add(pfxPwdBox);
        certPanel.Children.Add(winCertCombo);
        certPanel.Children.Add(certReasonBox);
        certPanel.Children.Add(certLocBox);

        var pivot = new Pivot();
        pivot.Items.Add(new PivotItem { Header = "Draw", Content = drawPanel });
        pivot.Items.Add(new PivotItem { Header = "Type", Content = typePanel });
        pivot.Items.Add(new PivotItem { Header = "Upload", Content = uploadPanel });
        pivot.Items.Add(new PivotItem { Header = "Saved", Content = savedPanel });
        pivot.Items.Add(new PivotItem { Header = "Digital Cert", Content = certPanel });

        var posRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6 };
        posRow.Children.Add(xBox);
        posRow.Children.Add(yBox);
        posRow.Children.Add(wBox);
        posRow.Children.Add(hBox);
        posRow.Children.Add(rotBox);

        var rootPanel = new StackPanel { Spacing = 10, Width = 470 };
        rootPanel.Children.Add(pivot);
        rootPanel.Children.Add(posRow);
        rootPanel.Children.Add(dateStampCheck);
        rootPanel.Children.Add(saveReuseCheck);

        var dialog = new ContentDialog
        {
            Title = "PaperPilot Signature Studio",
            Content = new ScrollViewer { Content = rootPanel, MaxHeight = 520 },
            PrimaryButtonText = "Apply Signature to PDF",
            CloseButtonText = "Cancel",
            RequestedTheme = RootGrid.ActualTheme,
            XamlRoot = RootGrid.XamlRoot
        };

        if (await dialog.ShowAsync() != ContentDialogResult.Primary) return;

        double px = double.TryParse(xBox.Text, out var vx) ? vx : 360;
        double py = double.TryParse(yBox.Text, out var vy) ? vy : 690;
        double pw = double.TryParse(wBox.Text, out var vw) ? vw : 185;
        double ph = double.TryParse(hBox.Text, out var vh) ? vh : 66;
        double rot = double.TryParse(rotBox.Text, out var vr) ? vr : 0;

        int tabIndex = pivot.SelectedIndex;
        if (tabIndex == 4)
        {
            // Cryptographic Certificate Signing
            string? storeThumb = (winCertCombo.SelectedItem as ComboBoxItem)?.Tag?.ToString();
            var certReq = new DigitalSignatureRequest(
                PageNumber: _currentPage,
                PfxPath: pickedPfxPath,
                PfxPassword: pfxPwdBox.Password,
                WindowsStoreThumbprint: string.IsNullOrWhiteSpace(pickedPfxPath) ? storeThumb : null,
                Reason: certReasonBox.Text,
                Location: certLocBox.Text,
                IncludeVisibleAppearance: true,
                XPt: px,
                YPt: py,
                WidthPt: Math.Max(220, pw),
                HeightPt: Math.Max(72, ph));

            string outPath = ViewModel.BuildDefaultOutputPath(tab.FilePath, "cert_signed");
            await RunWithBusyAsync("Signing with X.509 digital certificate...", async () =>
            {
                ViewModel.PushUndoSnapshot(tab.FilePath, "Digital certificate sign");
                var res = await ViewModel.PdfEngine.SignWithCertificateAsync(tab.FilePath, certReq, outPath);
                ToolResultOutputText.Text = res.Message;
                if (res.Success && res.OutputPath is not null)
                {
                    ViewModel.RecordOperationActivity("Signed", "Digitally Signed (X.509)", Path.GetFileName(res.OutputPath), res.Message, "\uE72E", "Green");
                    await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
                }
            });
            return;
        }

        // Visual Signature Placement (Draw / Type / Upload / Saved)
        string? sigImgPath = null;
        string signerName = string.IsNullOrWhiteSpace(SignerNameBox.Text) ? "PaperPilot User" : SignerNameBox.Text.Trim();
        string fontFamily = "Segoe Script";
        double cropL = 0, cropT = 0, cropR = 0, cropB = 0;

        if (tabIndex == 0)
        {
            if (drawCanvas.Children.Count == 0)
            {
                ToolResultOutputText.Text = "Draw your signature on the canvas before applying.";
                return;
            }
            sigImgPath = await ExportCanvasToTransparentPngAsync(drawCanvas);
            signerName = string.IsNullOrWhiteSpace(drawSignerBox.Text) ? signerName : drawSignerBox.Text.Trim();
            if (saveReuseCheck.IsChecked == true && sigImgPath is not null)
                ViewModel.Persistence.SaveSignature(signerName, "Drawn", sigImgPath, null);
        }
        else if (tabIndex == 1)
        {
            signerName = string.IsNullOrWhiteSpace(typeNameBox.Text) ? signerName : typeNameBox.Text.Trim();
            fontFamily = (typeFontCombo.SelectedItem as ComboBoxItem)?.Content?.ToString() ?? "Segoe Script";
            if (saveReuseCheck.IsChecked == true)
                ViewModel.Persistence.SaveSignature(signerName, "Typed", null, signerName, fontFamily);
        }
        else if (tabIndex == 2)
        {
            if (string.IsNullOrWhiteSpace(uploadedImagePath))
            {
                ToolResultOutputText.Text = "Upload a PNG/JPG signature image first.";
                return;
            }
            sigImgPath = uploadedImagePath;
            cropL = uploadCropL.Value / 100.0;
            cropR = uploadCropR.Value / 100.0;
            cropT = uploadCropT.Value / 100.0;
            cropB = uploadCropB.Value / 100.0;
            if (saveReuseCheck.IsChecked == true)
                ViewModel.Persistence.SaveSignature(Path.GetFileNameWithoutExtension(uploadedImagePath), "Uploaded", uploadedImagePath, null);
        }
        else if (tabIndex == 3)
        {
            if (savedList.SelectedItem is not SavedSignatureRecord rec)
            {
                ToolResultOutputText.Text = "Select a saved signature from the library first.";
                return;
            }
            sigImgPath = rec.ImagePath;
            signerName = rec.TypedText ?? rec.Name;
            fontFamily = rec.FontFamily;
        }

        var visReq = new SignaturePlacementRequest(
            PageNumber: _currentPage,
            SignerName: signerName,
            ImagePath: sigImgPath,
            XPt: px,
            YPt: py,
            WidthPt: pw,
            HeightPt: ph,
            RotationDegrees: rot,
            FontFamily: fontFamily,
            IncludeDateStamp: dateStampCheck.IsChecked == true,
            CropLeftFraction: cropL,
            CropTopFraction: cropT,
            CropRightFraction: cropR,
            CropBottomFraction: cropB);

        string visualOut = ViewModel.BuildDefaultOutputPath(tab.FilePath, "signed");
        await RunWithBusyAsync("Placing visual signature...", async () =>
        {
            ViewModel.PushUndoSnapshot(tab.FilePath, "Place visual signature");
            var res = await ViewModel.PdfEngine.PlaceVisualSignatureAsync(tab.FilePath, visReq, visualOut);
            ToolResultOutputText.Text = res.Message;
            if (res.Success && res.OutputPath is not null)
            {
                ViewModel.RecordOperationActivity("Signed", "Placed Visual Signature", Path.GetFileName(res.OutputPath), res.Message, "\uEE56", "Green");
                await ViewModel.OpenFileAsync(res.OutputPath, recordActivity: false);
            }
        });
    }

    private async Task<string?> ExportCanvasToTransparentPngAsync(Canvas canvas)
    {
        var rtb = new RenderTargetBitmap();
        await rtb.RenderAsync(canvas);
        IBuffer pixelBuffer = await rtb.GetPixelsAsync();
        byte[] pixels = pixelBuffer.ToArray();

        string outPng = Path.Combine(ViewModel.Persistence.CacheDirectory, $"drawn_sig_{Guid.NewGuid():N}.png");
        Directory.CreateDirectory(Path.GetDirectoryName(outPng)!);
        using var memStream = new InMemoryRandomAccessStream();
        var encoder = await BitmapEncoder.CreateAsync(BitmapEncoder.PngEncoderId, memStream);
        encoder.SetPixelData(BitmapPixelFormat.Bgra8, BitmapAlphaMode.Premultiplied, (uint)rtb.PixelWidth, (uint)rtb.PixelHeight, 96, 96, pixels);
        await encoder.FlushAsync();
        memStream.Seek(0);
        using var fs = File.Create(outPng);
        using var netStream = memStream.AsStreamForRead();
        await netStream.CopyToAsync(fs);
        return outPng;
    }

    private async void ToolVerifyDigitalSignature_Click(object sender, RoutedEventArgs e)
    {
        if (!TryGetActiveTab("verify digital signatures", out var tab)) return;
        await RunWithBusyAsync("Verifying cryptographic signature...", async () =>
        {
            var verify = await ViewModel.PdfEngine.VerifyDigitalSignaturesAsync(tab.FilePath);
            ToolResultOutputText.Text = verify.StatusSummary;

            string body = verify.HasCryptographicSignature
                ? $"Status: {verify.StatusSummary}\n\nSigner: {verify.SignerSubject}\nIssuer: {verify.Issuer}\nThumbprint: {verify.CertificateThumbprint}\nSigned UTC: {verify.SignedAtUtc:yyyy-MM-dd HH:mm:ss}\nReason: {verify.Reason}\nLocation: {verify.Location}\nDocument Unmodified: {(verify.IsDocumentUnmodified ? "Yes" : "No (Tampered)")}"
                : verify.StatusSummary;

            var dlg = new ContentDialog
            {
                Title = verify.IsSignatureValid ? "Valid Digital Certificate Signature" : "Digital Signature Verification",
                Content = new TextBlock { Text = body, TextWrapping = TextWrapping.Wrap, IsTextSelectionEnabled = true },
                CloseButtonText = "Close",
                RequestedTheme = RootGrid.ActualTheme,
                XamlRoot = RootGrid.XamlRoot
            };
            await dlg.ShowAsync();
        });
    }

    // ==================== DEDICATED BATCH PROCESSING WORKSPACE ====================

    private void NavBatch_Click(object sender, RoutedEventArgs e) => SwitchSection("Batch");
    private void NavHelp_Click(object sender, RoutedEventArgs e)
    {
        RefreshHelpDiagnostics();
        SwitchSection("Help");
    }

    private async void BatchAddFiles_Click(object sender, RoutedEventArgs e)
    {
        var picker = new FileOpenPicker();
        picker.FileTypeFilter.Add(".pdf");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var files = await picker.PickMultipleFilesAsync();
        if (files is null) return;

        foreach (var f in files)
        {
            if (_batchQueue.Any(q => string.Equals(q.SourcePath, f.Path, StringComparison.OrdinalIgnoreCase)))
                continue;
            _batchQueue.Add(new BatchJobItem(Guid.NewGuid().ToString("N"), f.Path, f.Name, BatchJobStatus.Pending, "Queued", null));
        }
        UpdateBatchSummaryLabel();
    }

    private void BatchClearQueue_Click(object sender, RoutedEventArgs e)
    {
        if (_batchCoordinator.IsRunning) return;
        _batchQueue.Clear();
        BatchProgressBar.Value = 0;
        UpdateBatchSummaryLabel();
    }

    private async void BatchPickOutputDir_Click(object sender, RoutedEventArgs e)
    {
        var picker = new FolderPicker();
        picker.FileTypeFilter.Add("*");
        InitializeWithWindow.Initialize(picker, WindowNative.GetWindowHandle(this));
        var folder = await picker.PickSingleFolderAsync();
        if (folder is null) return;
        _batchOutputDirectory = folder.Path;
        BatchOutputDirBox.Text = _batchOutputDirectory;
    }

    private void BatchOpenOutputFolder_Click(object sender, RoutedEventArgs e)
    {
        try
        {
            Directory.CreateDirectory(_batchOutputDirectory);
            Process.Start(new ProcessStartInfo("explorer.exe", $"\"{_batchOutputDirectory}\"") { UseShellExecute = true });
        }
        catch (Exception ex)
        {
            BatchStatusSummaryText.Text = $"Could not open folder: {ex.Message}";
        }
    }

    private async void BatchStart_Click(object sender, RoutedEventArgs e) => await ExecuteBatchQueueAsync(onlyRetryFailed: false);
    private async void BatchRetryFailed_Click(object sender, RoutedEventArgs e) => await ExecuteBatchQueueAsync(onlyRetryFailed: true);

    private void BatchPauseResume_Click(object sender, RoutedEventArgs e)
    {
        if (!_batchCoordinator.IsRunning) return;
        if (_batchCoordinator.IsPaused)
        {
            _batchCoordinator.Resume();
            BatchPauseBtn.Content = "Pause";
            BatchStatusSummaryText.Text = "Batch resumed...";
        }
        else
        {
            _batchCoordinator.Pause();
            BatchPauseBtn.Content = "Resume";
            BatchStatusSummaryText.Text = "Batch paused. Click Resume or Cancel.";
        }
    }

    private void BatchCancel_Click(object sender, RoutedEventArgs e)
    {
        _batchCoordinator.Cancel();
        BatchStatusSummaryText.Text = "Canceling batch job...";
    }

    private async Task ExecuteBatchQueueAsync(bool onlyRetryFailed)
    {
        if (_batchQueue.Count == 0)
        {
            BatchStatusSummaryText.Text = "Add at least one PDF file to the queue first.";
            return;
        }
        if (_batchCoordinator.IsRunning) return;

        string opTag = (BatchOperationCombo?.SelectedItem as ComboBoxItem)?.Tag?.ToString() ?? "CompressMedium";
        if (!Enum.TryParse<BatchOperationKind>(opTag, out var op)) op = BatchOperationKind.CompressMedium;

        string param = BatchParameterBox?.Text ?? string.Empty;
        BatchProgressBar.Value = 0;
        BatchStartBtn.IsEnabled = false;
        BatchPauseBtn.Content = "Pause";

        try
        {
            var updated = await _batchCoordinator.ExecuteAsync(
                _batchQueue.ToList(),
                op,
                _batchOutputDirectory,
                param,
                onlyRetryFailed,
                (updatedItem, done, total) =>
                {
                    DispatcherQueue.TryEnqueue(() =>
                    {
                        var idx = -1;
                        for (int i = 0; i < _batchQueue.Count; i++)
                        {
                            if (_batchQueue[i].Id == updatedItem.Id) { idx = i; break; }
                        }
                        if (idx >= 0) _batchQueue[idx] = updatedItem;
                        BatchProgressBar.Value = total > 0 ? (done * 100.0 / total) : 0;
                        BatchStatusSummaryText.Text = $"Processed {done}/{total} • {updatedItem.FileName}: {updatedItem.Status}";
                    });
                });

            _batchQueue.Clear();
            foreach (var item in updated) _batchQueue.Add(item);

            int ok = _batchQueue.Count(x => x.Status == BatchJobStatus.Succeeded);
            int fail = _batchQueue.Count(x => x.Status == BatchJobStatus.Failed);
            int cancel = _batchQueue.Count(x => x.Status == BatchJobStatus.Canceled);
            BatchStatusSummaryText.Text = $"Batch finished — Succeeded: {ok}, Failed: {fail}, Canceled: {cancel}. Originals were never overwritten.";
            ViewModel.RecordOperationActivity("Batch", $"Batch {op}", $"{ok}/{_batchQueue.Count} files", BatchStatusSummaryText.Text, "\uE8F9", fail == 0 ? "Green" : "Amber");
        }
        finally
        {
            BatchStartBtn.IsEnabled = true;
            BatchPauseBtn.Content = "Pause";
        }
    }

    private void UpdateBatchSummaryLabel()
    {
        if (BatchStatusSummaryText is not null)
            BatchStatusSummaryText.Text = $"{_batchQueue.Count} PDF file(s) queued. Output folder: {_batchOutputDirectory}";
    }

    // ==================== HELP & SUPPORT DIAGNOSTICS ====================

    private void RefreshHelpDiagnostics()
    {
        if (HelpDiagnosticsText is null) return;
        var ocrLangs = _renderer.GetInstalledOcrLanguages();
        var (navOk, navIssues) = NavigationRegistry.ValidateIntegrity();
        var certs = ViewModel.PdfEngine.ListInstalledUserCertificates();

        HelpDiagnosticsText.Text =
            $"Engine Status: 100% Local Offline (.NET 8 + WinUI 3 + PdfSharpCore + PdfPig + OpenXML + SQLite)\n" +
            $"Navigation Registry: {NavigationRegistry.AllEntries.Count} verified controls ({(navOk ? "All valid" : $"{navIssues.Count} issue(s)")})\n" +
            $"Installed Windows OCR Languages ({ocrLangs.Count}): {(ocrLangs.Count == 0 ? "None detected — install in Windows Settings > Time & Language" : string.Join(", ", ocrLangs.Take(6)))}\n" +
            $"Windows User Signing Certificates (CurrentUser\\My): {certs.Count} certificate(s) with private key\n" +
            $"Saved Signatures Library: {ViewModel.Persistence.GetSavedSignatures().Count} saved signature(s)\n" +
            $"Local Database: {ViewModel.Persistence.DatabasePath}\n" +
            $"Crash / Diagnostic Logs: {AppLogger.LogDirectory}";
    }

    private void HelpOpenLogs_Click(object sender, RoutedEventArgs e)
    {
        try
        {
            Directory.CreateDirectory(AppLogger.LogDirectory);
            Process.Start(new ProcessStartInfo("explorer.exe", $"\"{AppLogger.LogDirectory}\"") { UseShellExecute = true });
        }
        catch { }
    }
}
