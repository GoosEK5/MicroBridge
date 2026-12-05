using System;
using System.Windows;
using System.Windows.Media;
using System.Windows.Threading;

namespace MicBridge;

/// <summary>
/// Backdrop of the "glass" theme: four soft colour blobs drifting slowly behind translucent cards.
/// Redraws about 20 times a second and only while it is visible.
/// </summary>
public sealed class MovingColours : FrameworkElement
{
    private static readonly (double X, double Y, Color Color, double R)[] Blobs =
    {
        (0.15, 0.20, Color.FromRgb(0xC2, 0x18, 0x5B), 0.55),
        (0.85, 0.12, Color.FromRgb(0x39, 0x49, 0xAB), 0.60),
        (0.72, 0.86, Color.FromRgb(0x00, 0x89, 0x7B), 0.58),
        (0.18, 0.92, Color.FromRgb(0x6A, 0x1B, 0x9A), 0.62),
    };

    private static readonly Brush Base = Freeze(new SolidColorBrush(Color.FromRgb(0x12, 0x0B, 0x26)));

    private readonly DispatcherTimer _timer;
    private readonly DateTime _start = DateTime.UtcNow;

    public MovingColours()
    {
        IsHitTestVisible = false;
        ClipToBounds = true; // the blobs are bigger than the area
        _timer = new DispatcherTimer(DispatcherPriority.Render) { Interval = TimeSpan.FromMilliseconds(50) };
        _timer.Tick += (_, _) => InvalidateVisual();
        IsVisibleChanged += (_, _) =>
        {
            if (IsVisible) _timer.Start();
            else _timer.Stop();
        };
        Unloaded += (_, _) => _timer.Stop();
    }

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth, h = ActualHeight;
        if (w <= 0 || h <= 0) return;
        dc.DrawRectangle(Base, null, new Rect(0, 0, w, h));
        // one slow back-and-forth every 32 s
        double seconds = (DateTime.UtcNow - _start).TotalSeconds;
        double t = 0.5 - 0.5 * Math.Cos(seconds / 16.0 * Math.PI);
        double min = Math.Min(w, h);
        for (int i = 0; i < Blobs.Length; i++)
        {
            var (x, y, color, r) = Blobs[i];
            double a = t * 2 * Math.PI + i * 1.7;
            var center = new Point((x + 0.08 * Math.Cos(a)) * w, (y + 0.06 * Math.Sin(a)) * h);
            double radius = r * min * 1.1;
            var brush = new RadialGradientBrush(color, Color.FromArgb(0, color.R, color.G, color.B))
            {
                MappingMode = BrushMappingMode.Absolute,
                Center = center,
                GradientOrigin = center,
                RadiusX = radius,
                RadiusY = radius,
            };
            brush.Freeze();
            dc.DrawEllipse(brush, null, center, radius, radius);
        }
    }

    private static Brush Freeze(Brush b)
    {
        b.Freeze();
        return b;
    }
}
