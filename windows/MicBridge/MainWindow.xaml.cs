using System;
using System.ComponentModel;
using System.Windows;
using System.Windows.Controls;
using MicBridge.Services;
using MicBridge.ViewModels;

namespace MicBridge;

public partial class MainWindow : Window
{
    /// <summary>From this width the settings move into a second column.</summary>
    private const double TwoColumnWidth = 980;

    private readonly MainViewModel _vm;
    private readonly TrayIcon _tray = new();
    private readonly HotkeyManager _hotkey = new();
    private bool _exiting;
    private bool _restartAfterExit;
    private bool _cleaned;
    private bool? _twoColumns;

    public MainWindow(MainViewModel vm)
    {
        InitializeComponent();
        _vm = vm;
        DataContext = vm;

        _tray.ShowRequested += ShowFromTray;
        _tray.ToggleMuteRequested += () => _vm.IsMuted = !_vm.IsMuted;
        _tray.ExitRequested += ExitApp;
        _vm.TrayStateChanged += () => _tray.Update(_vm.TrayText, _vm.IsMuted);

        _vm.Notify += text => _tray.ShowHint("MicBridge", text);
        _vm.Attention += ShowFromTray; // a phone asks to pair: show the QR code
        _vm.RestartRequested += () =>
        {
            _restartAfterExit = true;
            ExitApp();
        };

        _hotkey.Pressed += () => _vm.IsMuted = !_vm.IsMuted;
        if (!_hotkey.Register(this)) _vm.HotkeyHint = "Ctrl+Alt+M зайнята";

        ApplySavedBounds();
        UpdateLayoutMode();
        SizeChanged += (_, _) => UpdateLayoutMode();

        // A maximized WindowChrome window hangs slightly off-screen; pad it back in.
        StateChanged += (_, _) =>
        {
            Thickness b = SystemParameters.WindowResizeBorderThickness;
            RootGrid.Margin = WindowState == WindowState.Maximized
                ? new Thickness(b.Left + 4, b.Top + 4, b.Right + 4, b.Bottom + 4)
                : new Thickness(0);
        };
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

    // ------------------------------------------------------------------ screen size

    /// <summary>
    /// Puts the window back where it was if that spot is still on a screen, and never lets it
    /// be taller or wider than the screen (small laptops, 150–200 % scaling).
    /// </summary>
    private void ApplySavedBounds()
    {
        AppSettings s = _vm.Settings;
        Rect work = SystemParameters.WorkArea;
        double vLeft = SystemParameters.VirtualScreenLeft;
        double vTop = SystemParameters.VirtualScreenTop;
        double vRight = vLeft + SystemParameters.VirtualScreenWidth;
        double vBottom = vTop + SystemParameters.VirtualScreenHeight;

        bool restored = false;
        if (s.WindowLeft is double left && s.WindowTop is double top &&
            s.WindowWidth is double width && s.WindowHeight is double height &&
            width >= 300 && height >= 300 &&
            left + 120 <= vRight && left + width - 120 >= vLeft &&
            top >= vTop - 8 && top + 40 <= vBottom)
        {
            WindowStartupLocation = WindowStartupLocation.Manual;
            Left = left;
            Top = top;
            Width = width;
            Height = Math.Min(height, vBottom - top - 8);
            if (s.WindowMaximized) WindowState = WindowState.Maximized;
            restored = true;
        }

        if (!restored)
        {
            Width = Math.Min(Width, work.Width - 24);
            Height = Math.Min(Height, work.Height - 24);
        }
        MinWidth = Math.Min(MinWidth, Math.Max(360, work.Width - 24));
        MinHeight = Math.Min(MinHeight, Math.Max(300, work.Height - 24));
    }

    private void SaveBounds()
    {
        Rect r = WindowState == WindowState.Normal ? new Rect(Left, Top, ActualWidth, ActualHeight) : RestoreBounds;
        if (r.IsEmpty || double.IsNaN(r.Left) || r.Width < 100 || r.Height < 100) return;
        AppSettings s = _vm.Settings;
        s.WindowLeft = r.Left;
        s.WindowTop = r.Top;
        s.WindowWidth = r.Width;
        s.WindowHeight = r.Height;
        s.WindowMaximized = WindowState == WindowState.Maximized;
    }

    /// <summary>One column in a normal window; two side by side when it is wide or maximized.</summary>
    private void UpdateLayoutMode()
    {
        bool two = ActualWidth >= TwoColumnWidth;
        if (_twoColumns == two) return;
        _twoColumns = two;

        ContentGrid.ColumnDefinitions[1].Width = two ? new GridLength(1, GridUnitType.Star) : new GridLength(0);
        Grid.SetColumn(RightPanel, two ? 1 : 0);
        Grid.SetRow(RightPanel, two ? 0 : 1);
        RightPanel.Margin = two ? new Thickness(24, 0, 0, 0) : new Thickness(0);
        ProcessingTitle.Margin = two ? new Thickness(4, 0, 0, 8) : new Thickness(4, 22, 0, 8);
        ContentGrid.MaxWidth = two ? 1180 : 620;
    }

    // ------------------------------------------------------------------ closing

    private void OnClosing(object? sender, CancelEventArgs e)
    {
        SaveBounds();
        if (_exiting || !_vm.CloseToTray) return;
        e.Cancel = true;
        Hide();
        _vm.Settings.Save();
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
            SaveBounds();
            _hotkey.Dispose();
            _tray.Dispose();
            string? update = _vm.PendingUpdateFile;
            _vm.Dispose(); // saves the settings, window position included (and frees the port)
            // A downloaded update the user postponed goes in quietly when they quit.
            if (update != null && !_restartAfterExit) Updater.InstallQuietly(update);
            if (_restartAfterExit)
            {
                try { Updater.Restart(); }
                catch (Exception) { }
            }
            Application.Current.Shutdown();
        }
    }

    private void Minimize_Click(object sender, RoutedEventArgs e) => WindowState = WindowState.Minimized;

    private void Close_Click(object sender, RoutedEventArgs e) => Close();
}
