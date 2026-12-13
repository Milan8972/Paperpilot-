using Microsoft.UI.Xaml;
using PaperPilot.Windows.Services;
using PaperPilot.Windows.Views;

namespace PaperPilot.Windows;

public partial class App : Application
{
    private Window? _mainWindow;

    public App()
    {
        InitializeComponent();
        UnhandledException += (_, args) =>
        {
            AppLogger.Error("Unhandled WinUI exception", args.Exception);
            args.Handled = true;
        };
    }

    protected override void OnLaunched(LaunchActivatedEventArgs args)
    {
        AppLogger.Info("PaperPilot Windows Desktop starting.");
        _mainWindow = new MainWindow();
        _mainWindow.Activate();
    }
}
