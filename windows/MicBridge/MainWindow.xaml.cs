using System;
using System.ComponentModel;
using System.Windows;
using MicBridge.Services;
using MicBridge.ViewModels;

namespace MicBridge;

public partial class MainWindow : Window
{
    private readonly MainViewModel _vm;
    private readonly TrayIcon _tray = new();
    private readonly HotkeyManager _hotkey = new();
    private bool _exiting;
    private bool _cleaned;

    public MainWindow(MainViewModel vm)
    {
        InitializeComponent();
        _vm = vm;
        DataContext = vm;

        _tray.ShowRequested += ShowFromTray;
        _tray.ToggleMuteRequested += () => _vm.IsMuted = !_vm.IsMuted;
        _tray.ExitRequested += ExitApp;
        _vm.TrayStateChanged += () => _tray.Update(_vm.TrayText, _vm.IsMuted);

        _hotkey.Pressed += () => _vm.IsMuted = !_vm.IsMuted;
        _hotkey.Register(this);

        // A maximized WindowChrome window hangs slightly off-screen; pad it back in.
        StateChanged += (_, _) =>
            RootGrid.Margin = WindowState == WindowState.Maximized ? new Thickness(7) : new Thickness(0);
        Closing += OnClosing;
    }

    public void ShowFromTray()
    {
        Show();
        if (WindowState == WindowState.Minimized) WindowState = WindowState.Normal;
        Activate();
        Topmost = true;
        Topmost = false;
    }

    private void OnClosing(object? sender, CancelEventArgs e)
    {
        if (_exiting || !_vm.CloseToTray) return;
        e.Cancel = true;
        Hide();
        if (!_vm.Settings.TrayHintShown)
        {
            _tray.ShowHint("MicBridge працює далі",
                "Програма згорнулась у трей біля годинника. Ctrl+Alt+M вмикає й вимикає мікрофон.");
            _vm.Settings.TrayHintShown = true;
            _vm.Settings.Save();
        }
    }

    protected override void OnClosed(EventArgs e)
    {
        base.OnClosed(e);
        ExitApp();
    }

    private void ExitApp()
    {
        _exiting = true;
        if (!_cleaned)
        {
            _cleaned = true;
            _hotkey.Dispose();
            _tray.Dispose();
            _vm.Dispose();
            Application.Current.Shutdown();
        }
    }

    private void Minimize_Click(object sender, RoutedEventArgs e) => WindowState = WindowState.Minimized;

    private void Close_Click(object sender, RoutedEventArgs e) => Close();
}
