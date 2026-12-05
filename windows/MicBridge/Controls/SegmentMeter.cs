using System;
using System.Windows;
using System.Windows.Media;

namespace MicBridge;

/// <summary>
/// The voice level in segments, like old equipment (amber, olive, blocky themes), or as a garland whose
/// lights come on with the voice (Christmas). Redrawn only when the level changes.
/// </summary>
public sealed class SegmentMeter : FrameworkElement
{
    public static readonly DependencyProperty LevelProperty = DependencyProperty.Register(
        nameof(Level), typeof(double), typeof(SegmentMeter), new FrameworkPropertyMetadata(0.0, FrameworkPropertyMetadataOptions.AffectsRender));

    public static readonly DependencyProperty CountProperty = DependencyProperty.Register(
        nameof(Count), typeof(int), typeof(SegmentMeter), new FrameworkPropertyMetadata(10, FrameworkPropertyMetadataOptions.AffectsRender));

    public static readonly DependencyProperty BulbsProperty = DependencyProperty.Register(
        nameof(Bulbs), typeof(bool), typeof(SegmentMeter), new FrameworkPropertyMetadata(false, FrameworkPropertyMetadataOptions.AffectsRender));

    public static readonly DependencyProperty OnBrushProperty = DependencyProperty.Register(
        nameof(OnBrush), typeof(Brush), typeof(SegmentMeter), new FrameworkPropertyMetadata(Brushes.LimeGreen, FrameworkPropertyMetadataOptions.AffectsRender));

    public static readonly DependencyProperty OffBrushProperty = DependencyProperty.Register(
        nameof(OffBrush), typeof(Brush), typeof(SegmentMeter), new FrameworkPropertyMetadata(Brushes.DimGray, FrameworkPropertyMetadataOptions.AffectsRender));

    private static readonly Brush[] Lights = { Frozen(0xF2, 0xC1, 0x4E), Frozen(0xFF, 0x6B, 0x6B), Frozen(0x5E, 0xE6, 0xA0) };
    private static readonly Pen Wire = FrozenPen();

    public double Level { get => (double)GetValue(LevelProperty); set => SetValue(LevelProperty, value); }
    public int Count { get => (int)GetValue(CountProperty); set => SetValue(CountProperty, value); }
    public bool Bulbs { get => (bool)GetValue(BulbsProperty); set => SetValue(BulbsProperty, value); }
    public Brush OnBrush { get => (Brush)GetValue(OnBrushProperty); set => SetValue(OnBrushProperty, value); }
    public Brush OffBrush { get => (Brush)GetValue(OffBrushProperty); set => SetValue(OffBrushProperty, value); }

    public SegmentMeter() => IsHitTestVisible = false;

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth, h = ActualHeight;
        int n = Count;
        if (w <= 0 || h <= 0 || n <= 0) return;
        int lit = (int)Math.Round(Math.Clamp(Level, 0, 1) * n);
        if (Bulbs)
        {
            double step = w / n;
            double r = Math.Min(h / 2, step / 2.6);
            dc.DrawLine(Wire, new Point(0, h / 2), new Point(w, h / 2));
            for (int i = 0; i < n; i++)
            {
                var c = new Point(step * (i + 0.5), h / 2);
                dc.DrawEllipse(i < lit ? Lights[i % 3] : OffBrush, null, c, r, r);
            }
            return;
        }
        const double gap = 2;
        double seg = (w - gap * (n - 1)) / n;
        for (int i = 0; i < n; i++)
        {
            dc.DrawRectangle(i < lit ? OnBrush : OffBrush, null, new Rect(i * (seg + gap), 0, seg, h));
        }
    }

    private static Brush Frozen(byte r, byte g, byte b)
    {
        var brush = new SolidColorBrush(Color.FromRgb(r, g, b));
        brush.Freeze();
        return brush;
    }

    private static Pen FrozenPen()
    {
        var pen = new Pen(new SolidColorBrush(Color.FromArgb(0x66, 0x8B, 0xA3, 0x96)), 1.5);
        pen.Freeze();
        return pen;
    }
}
