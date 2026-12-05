using System;
using System.Windows;
using System.Windows.Media;

namespace MicBridge;

/// <summary>
/// Gentle snowfall for the Christmas theme. Drawn in one pass, 30 times a second, and only while
/// it can be seen (it used to move 36 separate elements on every screen refresh).
/// </summary>
public sealed class SnowCanvas : AmbientElement
{
    private sealed record Flake(double X, double Y, double Speed, double Phase, double Size, Brush Brush);

    private readonly Flake[] _flakes;

    public SnowCanvas() : base(30)
    {
        var random = new Random(7);
        _flakes = new Flake[36];
        for (int i = 0; i < _flakes.Length; i++)
        {
            double size = 2 + random.NextDouble() * 3;
            byte alpha = (byte)(255 * (0.3 + random.NextDouble() * 0.6));
            var brush = new SolidColorBrush(Color.FromArgb(alpha, 255, 255, 255));
            brush.Freeze();
            _flakes[i] = new Flake(random.NextDouble(), random.NextDouble(), 10 + random.NextDouble() * 22,
                random.NextDouble() * Math.PI * 2, size, brush);
        }
    }

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth, h = ActualHeight;
        if (w <= 0 || h <= 0) return;
        double t = Seconds;
        foreach (Flake f in _flakes)
        {
            // position from the time alone: speed in pixels per second, wrapping at the bottom
            double travel = h + f.Size;
            double y = (f.Y * travel + f.Speed * t) % travel - f.Size;
            double lap = Math.Floor((f.Y * travel + f.Speed * t) / travel);
            double x = ((f.X + lap * 0.618) % 1.0) * w + Math.Sin(t * 0.8 + f.Phase) * 6;
            double r = f.Size / 2;
            dc.DrawEllipse(f.Brush, null, new Point(x + r, y + r), r, r);
        }
    }
}
