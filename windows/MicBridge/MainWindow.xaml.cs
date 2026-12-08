using System;
using System.ComponentModel;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using MicBridge.Services;
using MicBridge.ViewModels;

namespace MicBridge;

public partial class MainWindow : Window
{
    /// <summary>Below this window width the side menu shows only icons.</summary>
    private const double CompactNavWidth = 860;

    private readonly MainViewModel _vm;
    private readonly TrayIcon _tray = new();
    private readonly HotkeyManager _hotkey = new();
    private bool _exiting;
    private bool _restartAfterExit;
    private bool _cleaned;
    private string? _layoutKey;
    private bool _wasConnected;
    private string _lastStatus;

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
        _vm.UninstallFinished += CloseAfterUninstall;
        _vm.Attention += ShowFromTray; // a phone asks to pair: show the QR code
        _vm.RestartRequested += () =>
        {
            _restartAfterExit = true;
            ExitApp();
        };

        _hotkey.Pressed += () => _vm.IsMuted = !_vm.IsMuted;
        if (!_hotkey.Register(this)) _vm.HotkeyHintText = Tr.L("Ctrl+Alt+M зайнята");

        ApplySavedBounds();
        SizeChanged += (_, _) => UpdateLayoutMode();
        Loaded += (_, _) => UpdateLayoutMode();
        _vm.PropertyChanged += (_, e) =>
        {
            if (e.PropertyName == nameof(MainViewModel.Page)) PageScroll.ScrollToTop();
            if (e.PropertyName == nameof(MainViewModel.ThemeName))
            {
                _layoutKey = null; // the retro theme has a wider menu
                UpdateLayoutMode();
            }
        };

        // A maximized WindowChrome window hangs slightly off-screen; pad it back in.
        StateChanged += (_, _) =>
        {
            Thickness b = SystemParameters.WindowResizeBorderThickness;
            RootGrid.Margin = WindowState == WindowState.Maximized
                ? new Thickness(b.Left + 4, b.Top + 4, b.Right + 4, b.Bottom + 4)
                : new Thickness(0);
        };
        Closing += OnClosing;

        // Hidden in the tray or minimized: nothing to draw, so the meter slows down.
        IsVisibleChanged += (_, _) => _vm.SetUiActive(IsVisible && WindowState != WindowState.Minimized);
        StateChanged += (_, _) => _vm.SetUiActive(IsVisible && WindowState != WindowState.Minimized);

        // the window's language picks the right font: Chinese in a Chinese font, not a Japanese one
        ApplyTextLanguage();
        Translator.Instance.Changed += ApplyTextLanguage;
        Translator.Instance.Changed += () => NoticeText.Text = ""; // the navy notice is written anew when it shows

        // small animations of the theme (Controls/Motion.cs)
        _wasConnected = vm.IsConnected;
        _lastStatus = vm.StatusTitle;
        _vm.PropertyChanged += (_, e) => OnMotion(e.PropertyName);
        IsVisibleChanged += (_, _) => UpdateShine();
        StateChanged += (_, _) => UpdateShine();
    }

    private bool OnScreen => IsVisible && WindowState != WindowState.Minimized;

    private void ApplyTextLanguage()
    {
        string lang = Translator.Instance.Current;
        Language = System.Windows.Markup.XmlLanguage.GetLanguage(lang switch { "zh" => "zh-CN", "uk" => "uk-UA", "es" => "es-419", _ => "en-US" });
    }

    private void OnMotion(string? property)
    {
        switch (property)
        {
            case nameof(MainViewModel.Page):
                if (OnScreen) Motion.PageIn(PageHost);
                break;
            case nameof(MainViewModel.IsConnected):
                bool now = _vm.IsConnected;
                if (now && !_wasConnected && OnScreen)
                {
                    NoticeText.Text = Tr.T("Телефон підключено");
                    Motion.Connected(TileFx, CardFx, ScreenFx, BannerFx, StatusTitleText, Notice, 48);
                }
                _wasConnected = now;
                UpdateShine();
                break;
            case nameof(MainViewModel.StatusTitle):
                string title = _vm.StatusTitle;
                if (title != _lastStatus && OnScreen)
                {
                    Motion.StatusChanged(StatusTitleText, StatusSubText, title, nameof(MainViewModel.StatusTitle));
                }
                _lastStatus = title;
                if (_vm.IsConnected) NoticeText.Text = Tr.T("«{0}» підключено", title);
                break;
            case nameof(MainViewModel.ThemeName):
                UpdateShine();
                break;
        }
    }

    /// <summary>Old blue glass: a light runs along the level bar while a phone is connected and the window is seen.</summary>
    private void UpdateShine()
    {
        bool on = Motion.Enabled && Motion.Style == MotionStyle.Aero && _vm.IsConnected && OnScreen;
        if (on == (MeterShine.Visibility == Visibility.Visible)) return;
        MeterShine.Visibility = on ? Visibility.Visible : Visibility.Collapsed;
        if (on)
        {
            var run = new DoubleAnimation(-0.7, 0.7, TimeSpan.FromMilliseconds(1100)) { RepeatBehavior = RepeatBehavior.Forever };
            Timeline.SetDesiredFrameRate(run, 30);
            MeterShineMove.BeginAnimation(TranslateTransform.XProperty, run);
        }
        else
        {
            MeterShineMove.BeginAnimation(TranslateTransform.XProperty, null);
        }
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

        // 2.0 has a side menu: a window kept from 1.x (480 px wide) gets wider once.
        if (s.LayoutVersion < 2)
        {
            if (s.WindowWidth is double oldWidth && oldWidth < 900)
            {
                s.WindowWidth = Math.Min(1100, work.Width - 24);
                if (s.WindowLeft is double oldLeft) s.WindowLeft = Math.Max(work.Left + 12, Math.Min(oldLeft, work.Right - s.WindowWidth.Value - 12));
            }
            if (s.WindowHeight is double oldHeight && oldHeight > 760) s.WindowHeight = 760;
            s.LayoutVersion = 2;
        }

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

    /// <summary>
    /// Fits the layout to the window: the side menu shrinks to icons on a narrow window, and cards
    /// stand side by side only when there is room. The values are window resources the XAML reads.
    /// </summary>
    private void UpdateLayoutMode()
    {
        double width = ActualWidth > 0 ? ActualWidth : Width;
        bool compact = width < CompactNavWidth;
        // read the theme's own values (the window may hold the compact ones right now)
        ResourceDictionary app = Application.Current.Resources;
        bool sideMenu = app["SideNavVisibility"] is not Visibility v || v == Visibility.Visible;
        double menuWidth = !sideMenu ? 0 : compact ? 68 : app["SideWidth"] is double w ? w : 232;
        double content = Math.Min(1120, width - menuWidth - 66);
        int cols2 = content >= 700 ? 2 : 1;
        int cols3 = content >= 640 ? 3 : 1;
        int themeCols = content >= 900 ? 6 : content >= 600 ? 4 : content >= 420 ? 3 : 2;

        string key = $"{compact}/{cols2}/{cols3}/{themeCols}";
        if (key == _layoutKey) return;
        _layoutKey = key;

        if (compact)
        {
            Resources["SideWidth"] = 68.0;
            Resources["NavLabelVisibility"] = Visibility.Collapsed;
            // 68 − 2×10 margin leaves 48: a 3 px padding fits the 42 px mic button exactly
            Resources["PhonePanelPadding"] = new Thickness(3);
            Resources["NavHintVisibility"] = Visibility.Collapsed;
        }
        else
        {
            // let the theme decide again
            Resources.Remove("SideWidth");
            Resources.Remove("NavHintVisibility");
            Resources["NavLabelVisibility"] = Visibility.Visible;
            Resources["PhonePanelPadding"] = new Thickness(10);
        }
        Resources["Cols2"] = cols2;
        Resources["Cols3"] = cols3;
        Resources["ThemeCols"] = themeCols;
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
            _tray.ShowHint(Tr.T("MicBridge працює далі"),
                Tr.T("Програма згорнулась у трей біля годинника. Ctrl+Alt+M вмикає й вимикає мікрофон."));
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

    /// <summary>MicBridge has been removed: close without saving anything or installing updates.</summary>
    private void CloseAfterUninstall()
    {
        _exiting = true;
        _cleaned = true;
        try { _hotkey.Dispose(); } catch (Exception) { }
        try { _tray.Dispose(); } catch (Exception) { }
        Application.Current.Shutdown();
    }

    // the blocky banner: he sits behind the grass ledge on the right (the picture's pixels 750, 320);
    // the picture fills the banner (UniformToFill), centred and resting on the bottom
    private void Banner_SizeChanged(object sender, SizeChangedEventArgs e)
    {
        double w = e.NewSize.Width, h = e.NewSize.Height;
        if (w <= 0 || h <= 0) return;
        double k = Math.Max(w / 960, h / 480);
        double x = (w - 960 * k) / 2 + 750 * k, y = h - 480 * k + 320 * k;
        double aw = 56 * k, tall = aw * 894 / 619, shown = tall * 0.55;
        BannerArthur.ArthurWidth = aw;
        BannerArthur.BoxWidth = aw;
        BannerArthur.BoxHeight = shown;
        BannerArthur.CenterY = tall / 2;
        BannerArthur.Margin = new Thickness(x - aw / 2, y - shown, 0, 0);
    }

    private void Minimize_Click(object sender, RoutedEventArgs e) => WindowState = WindowState.Minimized;

    private void Maximize_Click(object sender, RoutedEventArgs e) =>
        WindowState = WindowState == WindowState.Maximized ? WindowState.Normal : WindowState.Maximized;

    private void Close_Click(object sender, RoutedEventArgs e) => Close();
}
