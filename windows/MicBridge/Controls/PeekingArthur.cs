using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;
using MicBridge.Services;

namespace MicBridge;

/// <summary>
/// Arthur keeps one hiding place in a few themes (in the Christmas one he lives in the room and never leaves).
/// A click sends him away until MicBridge starts again from scratch: this list lives as long as the process.
/// On purpose, the changelog says nothing about it. The drawing is GoosEK5's, only turned and scaled (docs/mascot).
/// </summary>
public static class Hideouts
{
    private static readonly HashSet<string> Gone = new();

    public static event Action? Changed;

    public static bool Here(string id) => !Gone.Contains(id);

    public static void Leave(string id)
    {
        if (Gone.Add(id)) Changed?.Invoke();
    }
}

/// <summary>
/// Arthur, <see cref="ArthurWidth"/> wide as drawn, turned by <see cref="Angle"/> degrees around (CenterX, CenterY)
/// in a box of BoxWidth × BoxHeight. With <see cref="CutAtBox"/> only what lies inside the box shows. Takes no room at all
/// when it is not his theme or he has left.
/// </summary>
public sealed class PeekingArthur : FrameworkElement
{
    public static readonly DependencyProperty IdProperty = Reg(nameof(Id), "");
    public static readonly DependencyProperty ThemeProperty = Reg(nameof(Theme), "");
    public static readonly DependencyProperty AngleProperty = Reg(nameof(Angle), 0.0);
    public static readonly DependencyProperty ArthurWidthProperty = Reg(nameof(ArthurWidth), 60.0);
    public static readonly DependencyProperty BoxWidthProperty = Reg(nameof(BoxWidth), 60.0);
    public static readonly DependencyProperty BoxHeightProperty = Reg(nameof(BoxHeight), 60.0);
    public static readonly DependencyProperty CenterXProperty = Reg(nameof(CenterX), double.NaN);
    public static readonly DependencyProperty CenterYProperty = Reg(nameof(CenterY), double.NaN);
    public static readonly DependencyProperty CutAtBoxProperty = Reg(nameof(CutAtBox), true);

    private static readonly DependencyProperty LeavingProperty = Reg("Leaving", 1.0);

    private static DependencyProperty Reg(string name, object value) => DependencyProperty.Register(name, value.GetType(), typeof(PeekingArthur),
        new FrameworkPropertyMetadata(value, FrameworkPropertyMetadataOptions.AffectsMeasure | FrameworkPropertyMetadataOptions.AffectsRender));

    public string Id { get => (string)GetValue(IdProperty); set => SetValue(IdProperty, value); }
    /// <summary>The theme he hides in (its id).</summary>
    public string Theme { get => (string)GetValue(ThemeProperty); set => SetValue(ThemeProperty, value); }
    public double Angle { get => (double)GetValue(AngleProperty); set => SetValue(AngleProperty, value); }
    public double ArthurWidth { get => (double)GetValue(ArthurWidthProperty); set => SetValue(ArthurWidthProperty, value); }
    public double BoxWidth { get => (double)GetValue(BoxWidthProperty); set => SetValue(BoxWidthProperty, value); }
    public double BoxHeight { get => (double)GetValue(BoxHeightProperty); set => SetValue(BoxHeightProperty, value); }
    public double CenterX { get => (double)GetValue(CenterXProperty); set => SetValue(CenterXProperty, value); }
    public double CenterY { get => (double)GetValue(CenterYProperty); set => SetValue(CenterYProperty, value); }
    public bool CutAtBox { get => (bool)GetValue(CutAtBoxProperty); set => SetValue(CutAtBoxProperty, value); }

    private static BitmapImage? _image;

    private static BitmapImage Image()
    {
        if (_image != null) return _image;
        var image = new BitmapImage();
        image.BeginInit();
        image.UriSource = new Uri("pack://application:,,,/Assets/arthur_peek.png");
        image.CacheOption = BitmapCacheOption.OnLoad;
        image.EndInit();
        image.Freeze();
        return _image = image;
    }

    public PeekingArthur()
    {
        Loaded += (_, _) =>
        {
            ThemeManager.Changed += Refresh;
            Hideouts.Changed += Refresh;
            Refresh();
        };
        Unloaded += (_, _) =>
        {
            ThemeManager.Changed -= Refresh;
            Hideouts.Changed -= Refresh;
        };
    }

    private void Refresh()
    {
        InvalidateMeasure();
        InvalidateVisual();
    }

    private bool Shown => ThemeManager.CurrentId == Theme && Hideouts.Here(Id);

    private Size Box => Shown ? new Size(BoxWidth, BoxHeight) : new Size(0, 0);

    protected override Size MeasureOverride(Size availableSize) => Box;

    protected override Size ArrangeOverride(Size finalSize) => Box;

    private (double W, double H, Point C) Geometry()
    {
        BitmapImage image = Image();
        double w = ArthurWidth, h = w * image.PixelHeight / image.PixelWidth;
        var c = new Point(double.IsNaN(CenterX) ? BoxWidth / 2 : CenterX, double.IsNaN(CenterY) ? BoxHeight / 2 : CenterY);
        return (w, h, c);
    }

    protected override void OnRender(DrawingContext dc)
    {
        if (!Shown) return;
        var (w, h, c) = Geometry();
        double k = (double)GetValue(LeavingProperty);
        if (CutAtBox) dc.PushClip(new RectangleGeometry(new Rect(0, 0, BoxWidth, BoxHeight)));
        dc.PushTransform(new RotateTransform(Angle, c.X, c.Y));
        dc.PushTransform(new ScaleTransform(k, k, c.X, c.Y));
        dc.PushOpacity(k);
        dc.DrawImage(Image(), new Rect(c.X - w / 2, c.Y - h / 2, w, h));
        dc.Pop();
        dc.Pop();
        dc.Pop();
        if (CutAtBox) dc.Pop();
    }

    // only a click on Arthur himself counts, not on the empty part of the box
    protected override HitTestResult? HitTestCore(PointHitTestParameters hitTestParameters)
    {
        if (!Shown) return null;
        Point p = hitTestParameters.HitPoint;
        if (CutAtBox && (p.X < 0 || p.Y < 0 || p.X > BoxWidth || p.Y > BoxHeight)) return null;
        var (w, h, c) = Geometry();
        double a = -Angle * Math.PI / 180, dx = p.X - c.X, dy = p.Y - c.Y;
        double rx = dx * Math.Cos(a) - dy * Math.Sin(a), ry = dx * Math.Sin(a) + dy * Math.Cos(a);
        return Math.Abs(rx) <= w / 2 && Math.Abs(ry) <= h / 2 ? new PointHitTestResult(this, p) : null;
    }

    protected override void OnMouseLeftButtonUp(MouseButtonEventArgs e)
    {
        base.OnMouseLeftButtonUp(e);
        e.Handled = true;
        string id = Id;
        if (!Motion.Enabled)
        {
            Hideouts.Leave(id);
            return;
        }
        var away = new DoubleAnimation(1, 0, TimeSpan.FromMilliseconds(220)) { EasingFunction = new QuadraticEase { EasingMode = EasingMode.EaseIn } };
        away.Completed += (_, _) => Hideouts.Leave(id);
        BeginAnimation(LeavingProperty, away);
    }
}
