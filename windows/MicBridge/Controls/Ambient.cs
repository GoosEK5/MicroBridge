using System;
using System.Diagnostics;
using System.Windows;
using System.Windows.Media;
using System.Windows.Threading;

namespace MicBridge;

/// <summary>
/// Base for the slow decorative backdrops (glass colours, snow): redraws at a modest fixed rate and
/// only while it can be seen — not when hidden, collapsed, or the window is minimized.
/// framesPerSecond 0 means "in step with the screen, at most ~60 times a second": for things that
/// visibly travel (snow), where a timer out of step with the display makes them judder.
/// </summary>
public abstract class AmbientElement : FrameworkElement
{
    private readonly DispatcherTimer _timer;
    private readonly bool _withScreen;
    private bool _hooked;
    private TimeSpan _lastFrame;
    private readonly Stopwatch _clock = Stopwatch.StartNew();
    private Window? _window;

    protected AmbientElement(int framesPerSecond)
    {
        IsHitTestVisible = false;
        ClipToBounds = true;
        _withScreen = framesPerSecond <= 0;
        _timer = new DispatcherTimer(DispatcherPriority.Render) { Interval = TimeSpan.FromMilliseconds(_withScreen ? 1000 : 1000.0 / framesPerSecond) };
        _timer.Tick += (_, _) => InvalidateVisual();
        IsVisibleChanged += (_, _) => UpdateRunning();
        Loaded += (_, _) =>
        {
            _window = Window.GetWindow(this);
            if (_window != null) _window.StateChanged += OnWindowStateChanged;
            Motion.UserOffChanged += OnUserOffChanged;
            UpdateRunning();
        };
        Unloaded += (_, _) =>
        {
            if (_window != null) _window.StateChanged -= OnWindowStateChanged;
            Motion.UserOffChanged -= OnUserOffChanged;
            Run(false);
        };
    }

    private void Run(bool on)
    {
        if (!_withScreen)
        {
            if (on) _timer.Start();
            else _timer.Stop();
            return;
        }
        if (on == _hooked) return;
        _hooked = on;
        if (on) CompositionTarget.Rendering += OnScreenFrame;
        else CompositionTarget.Rendering -= OnScreenFrame;
    }

    private void OnScreenFrame(object? sender, EventArgs e)
    {
        // every frame on a 60 Hz screen, every other one on 120–144 Hz
        TimeSpan now = e is RenderingEventArgs r ? r.RenderingTime : _clock.Elapsed;
        if (now - _lastFrame < TimeSpan.FromMilliseconds(15)) return;
        _lastFrame = now;
        InvalidateVisual();
    }

    /// <summary>Seconds since the element was created.</summary>
    protected double Seconds => _clock.Elapsed.TotalSeconds;

    private void OnWindowStateChanged(object? sender, EventArgs e) => UpdateRunning();

    private void OnUserOffChanged(object? sender, EventArgs e) => UpdateRunning();

    private void UpdateRunning()
    {
        // Windows' "Show animations" off, or "Вимкнути анімації" here: drawn once and standing still
        bool run = SystemParameters.ClientAreaAnimation && !Motion.UserOff && IsVisible && IsLoaded && _window?.WindowState != WindowState.Minimized;
        if (!run && IsVisible) InvalidateVisual();
        if (run)
        {
            Run(true);
            InvalidateVisual();
        }
        else
        {
            Run(false);
        }
    }
}
