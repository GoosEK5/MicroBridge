using System;
using System.Windows;
using System.Windows.Media;

namespace MicBridge;

/// <summary>
/// Gentle snowfall for the Christmas theme, in three depths: far flakes are small, dim and slow,
/// near ones bigger and a little faster. Positions come from the time alone; drawn in one pass, in
/// step with the screen (a 30 fps timer out of step with the display made it judder), and every
/// flake melts away over the lowest fifth of the window.
/// </summary>
public sealed class SnowCanvas : AmbientElement
{
    private sealed record Flake(double X, double Y, double Speed, double Phase, double Size, double Sway, Brush Brush);

    private readonly Flake[] _flakes;

    public SnowCanvas() : base(0)
    {
        var random = new Random(7);
        double[] speed = { 12, 20, 30 }, size = { 1.8, 2.8, 4.2 }, alpha = { 0.28, 0.45, 0.62 }, sway = { 3, 5, 8 };
        _flakes = new Flake[42];
        for (int i = 0; i < _flakes.Length; i++)
        {
            int depth = i % 3; // 0 far, 1 middle, 2 near
            byte a = (byte)(255 * (alpha[depth] + random.NextDouble() * 0.12));
            var brush = new SolidColorBrush(Color.FromArgb(a, 255, 255, 255));
            brush.Freeze();
            _flakes[i] = new Flake(random.NextDouble(), random.NextDouble(), speed[depth] * (0.85 + random.NextDouble() * 0.3),
                random.NextDouble() * Math.PI * 2, size[depth] + random.NextDouble(), sway[depth], brush);
        }
    }

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth, h = ActualHeight;
        if (w <= 0 || h <= 0) return;
        double t = Seconds;
        foreach (Flake f in _flakes)
        {
            double travel = h + f.Size * 2;
            double dist = f.Y * travel + f.Speed * t;
            double y = dist % travel - f.Size;
            double lap = Math.Floor(dist / travel);
            double x = ((f.X + lap * 0.618) % 1.0) * w + Math.Sin(t * 0.7 + f.Phase) * f.Sway;
            double melt = Math.Clamp((h - y) / (h * 0.2), 0, 1);
            double r = f.Size / 2 * (0.6 + 0.4 * melt);
            if (melt < 1) dc.PushOpacity(melt);
            dc.DrawEllipse(f.Brush, null, new Point(x, y), r, r);
            if (melt < 1) dc.Pop();
        }
    }
}
