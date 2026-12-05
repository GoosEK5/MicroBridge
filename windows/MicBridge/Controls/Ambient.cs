using System;
using System.Diagnostics;
using System.Windows;
using System.Windows.Threading;

namespace MicBridge;

/// <summary>
/// Base for the slow decorative backdrops (glass colours, snow): redraws at a modest fixed rate and
/// only while it can be seen — not when hidden, collapsed, or the window is minimized.
/// </summary>
public abstract class AmbientElement : FrameworkElement
{
    private readonly DispatcherTimer _timer;
    private readonly Stopwatch _clock = Stopwatch.StartNew();
    private Window? _window;

    protected AmbientElement(int framesPerSecond)
    {
        IsHitTestVisible = false;
        ClipToBounds = true;
        _timer = new DispatcherTimer(DispatcherPriority.Render) { Interval = TimeSpan.FromMilliseconds(1000.0 / framesPerSecond) };
        _timer.Tick += (_, _) => InvalidateVisual();
        IsVisibleChanged += (_, _) => UpdateRunning();
        Loaded += (_, _) =>
        {
            _window = Window.GetWindow(this);
            if (_window != null) _window.StateChanged += OnWindowStateChanged;
            UpdateRunning();
        };
        Unloaded += (_, _) =>
        {
            if (_window != null) _window.StateChanged -= OnWindowStateChanged;
            _timer.Stop();
        };
    }

    /// <summary>Seconds since the element was created.</summary>
    protected double Seconds => _clock.Elapsed.TotalSeconds;

    private void OnWindowStateChanged(object? sender, EventArgs e) => UpdateRunning();

    private void UpdateRunning()
    {
        // Windows' "Show animations" off: drawn once and standing still
        bool run = SystemParameters.ClientAreaAnimation && IsVisible && IsLoaded && _window?.WindowState != WindowState.Minimized;
        if (!run && IsVisible) InvalidateVisual();
        if (run)
        {
            _timer.Start();
            InvalidateVisual();
        }
        else
        {
            _timer.Stop();
        }
    }
}
