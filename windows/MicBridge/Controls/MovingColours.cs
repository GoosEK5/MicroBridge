using System;
using System.Windows;
using System.Windows.Media;

namespace MicBridge;

/// <summary>
/// Backdrop of the "glass" theme: four soft colour blobs drifting slowly behind translucent cards.
/// 15 frames a second is plenty for a 32-second drift; the brushes are made once.
/// </summary>
public sealed class MovingColours : AmbientElement
{
    private static readonly (double X, double Y, double R, Brush Brush)[] Blobs =
    {
        (0.15, 0.20, 0.55, Blob(0xC2, 0x18, 0x5B)),
        (0.85, 0.12, 0.60, Blob(0x39, 0x49, 0xAB)),
        (0.72, 0.86, 0.58, Blob(0x00, 0x89, 0x7B)),
        (0.18, 0.92, 0.62, Blob(0x6A, 0x1B, 0x9A)),
    };

    private static readonly Brush Base = Frozen(new SolidColorBrush(Color.FromRgb(0x12, 0x0B, 0x26)));

    public MovingColours() : base(15)
    {
    }

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth, h = ActualHeight;
        if (w <= 0 || h <= 0) return;
        dc.DrawRectangle(Base, null, new Rect(0, 0, w, h));
        // one slow back-and-forth every 32 s
        double t = 0.5 - 0.5 * Math.Cos(Seconds / 16.0 * Math.PI);
        double min = Math.Min(w, h);
        for (int i = 0; i < Blobs.Length; i++)
        {
            var (x, y, r, brush) = Blobs[i];
            double a = t * 2 * Math.PI + i * 1.7;
            var center = new Point((x + 0.08 * Math.Cos(a)) * w, (y + 0.06 * Math.Sin(a)) * h);
            double radius = r * min * 1.1;
            dc.DrawEllipse(brush, null, center, radius, radius); // the gradient follows the ellipse
        }
    }

    private static Brush Blob(byte r, byte g, byte b)
    {
        var colour = Color.FromRgb(r, g, b);
        return Frozen(new RadialGradientBrush(colour, Color.FromArgb(0, r, g, b)));
    }

    private static Brush Frozen(Brush brush)
    {
        brush.Freeze();
        return brush;
    }
}
