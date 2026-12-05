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
        // deep blue, violet, a warm sunset glow and a little sky blue: soft, like a modern phone wallpaper
        (0.20, 0.12, 0.60, Blob(0xE6, 0x2B, 0x5C, 0xFF)),
        (0.85, 0.30, 0.50, Blob(0xCC, 0x8E, 0x44, 0xEC)),
        (0.50, 0.95, 0.65, Blob(0xBF, 0xFF, 0x6A, 0x3D)),
        (0.05, 0.65, 0.45, Blob(0x99, 0x00, 0xA3, 0xFF)),
    };

    private static readonly Brush Base = Frozen(new SolidColorBrush(Color.FromRgb(0x05, 0x07, 0x0D)));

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

    private static Brush Blob(byte a, byte r, byte g, byte b)
    {
        var colour = Color.FromArgb(a, r, g, b);
        return Frozen(new RadialGradientBrush(colour, Color.FromArgb(0, r, g, b)));
    }

    private static Brush Frozen(Brush brush)
    {
        brush.Freeze();
        return brush;
    }
}
