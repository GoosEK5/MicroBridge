using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace MicBridge;

/// <summary>
/// The Christmas theme's backdrop: a winter night with a little house on the hill on the main page,
/// and inside that house — a fireplace, a tree, a window onto the same night and Arthur, the MicBridge
/// elephant (drawn by GoosEK5) — on every other page. Changing between them "walks into" the house:
/// the night zooms into its lit window and the room fades in.
///
/// The same scene as the phone's ChristmasScene.kt: a 1044×720 (or, in a narrow window, 393×852)
/// design canvas anchored to the bottom. Redrawn in step with the screen; the fire flickers, the
/// tree lights come and go, it snows outside and Arthur blinks now and then.
/// </summary>
public sealed class ChristmasScene : AmbientElement
{
    public static readonly DependencyProperty InsideProperty = DependencyProperty.Register(
        nameof(Inside), typeof(bool), typeof(ChristmasScene), new PropertyMetadata(false, (d, _) => ((ChristmasScene)d).OnInsideChanged()));

    /// <summary>False: the winter night (main page). True: inside the house (any other page).</summary>
    public bool Inside { get => (bool)GetValue(InsideProperty); set => SetValue(InsideProperty, value); }

    private double _from, _to, _startedAt = -10;
    private static BitmapImage? _arthur, _shadow;

    public ChristmasScene() : base(0)
    {
        // nothing to keep while the theme is not Christmas
        IsVisibleChanged += (_, _) =>
        {
            if (!IsVisible) _nightStill = _roomStill = null;
        };
    }

    // The still parts of the night and of the room, drawn once per size into bitmaps; every frame then only
    // paints the bitmap and the few things that move. During the walk into the house everything is drawn
    // as shapes, so the zoom stays sharp.
    private RenderTargetBitmap? _nightStill, _roomStill;
    private Size _stillSize;

    protected override void OnDpiChanged(DpiScale oldDpi, DpiScale newDpi)
    {
        base.OnDpiChanged(oldDpi, newDpi);
        _nightStill = _roomStill = null;
    }

    private RenderTargetBitmap Still(bool room, SceneFrame f)
    {
        var size = new Size(f.W, f.H);
        if (_stillSize != size)
        {
            _nightStill = _roomStill = null;
            _stillSize = size;
        }
        RenderTargetBitmap? cached = room ? _roomStill : _nightStill;
        if (cached != null) return cached;
        var visual = new DrawingVisual();
        using (DrawingContext c = visual.RenderOpen())
        {
            if (room) DrawRoom(c, f, 0, moving: false);
            else DrawNight(c, f);
        }
        DpiScale dpi = VisualTreeHelper.GetDpi(this);
        var bitmap = new RenderTargetBitmap(
            Math.Max(1, (int)Math.Ceiling(f.W * dpi.DpiScaleX)), Math.Max(1, (int)Math.Ceiling(f.H * dpi.DpiScaleY)),
            dpi.PixelsPerInchX, dpi.PixelsPerInchY, PixelFormats.Pbgra32);
        bitmap.Render(visual);
        bitmap.Freeze();
        if (room) _roomStill = bitmap;
        else _nightStill = bitmap;
        return bitmap;
    }

    private void OnInsideChanged()
    {
        double now = Seconds;
        _from = Motion.Enabled ? Progress(now) : (Inside ? 1 : 0);
        _to = Inside ? 1 : 0;
        _startedAt = now;
        InvalidateVisual();
    }

    private double Progress(double now)
    {
        double k = Math.Clamp((now - _startedAt) / 0.75, 0, 1);
        k = k * k * (3 - 2 * k);
        return _from + (_to - _from) * k;
    }

    private static double Smooth(double a, double b, double x)
    {
        double k = Math.Clamp((x - a) / (b - a), 0, 1);
        return k * k * (3 - 2 * k);
    }

    private static BitmapImage Load(string name)
    {
        var image = new BitmapImage();
        image.BeginInit();
        image.UriSource = new Uri($"pack://application:,,,/Assets/{name}.png");
        image.CacheOption = BitmapCacheOption.OnLoad;
        image.EndInit();
        image.Freeze();
        return image;
    }

    private static BitmapImage Arthur() => _arthur ??= Load("arthur");

    /// <summary>A soft shadow of his outline, with a margin of 0.1208 of his width all round.</summary>
    private static BitmapImage ArthurShadow() => _shadow ??= Load("arthur_shadow");

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth, h = ActualHeight;
        if (w <= 0 || h <= 0) return;
        double now = Seconds;
        double t = Motion.Enabled ? now : 30; // standing still: the same picture every time
        double p = Motion.Enabled ? Progress(now) : _to;
        var f = new SceneFrame(w, h);
        if (p < 1)
        {
            Point door = f.CottageWindow();
            double zoom = 1 + 6 * p * p;
            dc.PushTransform(new ScaleTransform(zoom, zoom, door.X, door.Y));
            dc.PushOpacity(1 - Smooth(0.45, 1, p));
            if (p <= 0) dc.DrawImage(Still(false, f), new Rect(0, 0, w, h));
            else DrawNight(dc, f);
            Snow(dc, f, t);
            dc.Pop();
            dc.Pop();
        }
        if (p > 0)
        {
            double s = 1.1 - 0.1 * p;
            dc.PushTransform(new ScaleTransform(s, s, w / 2, h / 2));
            dc.PushOpacity(Smooth(0.3, 0.95, p));
            if (p >= 1) dc.DrawImage(Still(true, f), new Rect(0, 0, w, h));
            else DrawRoom(dc, f, t, moving: false);
            DrawRoom(dc, f, t, moving: true);
            dc.DrawRectangle(B(0x1F000000), null, new Rect(0, 0, w, h)); // a touch darker, so text over the room reads easily
            dc.Pop();
            dc.Pop();
        }
    }

    // ------------------------------------------------------------------ layout

    private sealed class SceneFrame
    {
        public readonly double W, H, Dw, Dh, U, Dx;
        public readonly bool Portrait;

        public SceneFrame(double w, double h)
        {
            W = w;
            H = h;
            Portrait = w < h * 0.8;
            Dw = Portrait ? 393 : 1044;
            Dh = Portrait ? 852 : 720;
            U = Portrait ? w / Dw : Math.Min(w / Dw, h / Dh);
            Dx = (w - Dw * U) / 2;
        }

        public double X(double v) => Dx + v * U;
        public double Yb(double v) => H - (Dh - v) * U;
        public double S(double v) => v * U;

        public double Horizon => Yb(Portrait ? 650 : 560);
        public (double X, double Y, double R) Moon => Portrait ? (X(330), S(96), S(16)) : (W - S(54), S(58), S(20));
        public (double X, double Y, double K) Cottage => Portrait ? (X(300), Yb(660), 0.9) : (X(840), Yb(615), 1.0);
        public (double X, double Y, double H)[] Pines => Portrait
            ? new[] { (40.0, 690.0, 70.0), (82.0, 700.0, 52.0), (120.0, 712.0, 40.0), (352.0, 705.0, 60.0), (230.0, 720.0, 34.0) }
            : new[] { (300.0, 600.0, 80.0), (360.0, 612.0, 58.0), (640.0, 610.0, 52.0), (980.0, 600.0, 74.0), (700.0, 622.0, 40.0) };

        public Point CottageWindow()
        {
            var (cx, cy, k) = Cottage;
            return new Point(cx, cy + S(7 * k));
        }

        public double FloorY => Yb(Portrait ? 690 : 600);
        public Rect Window => Portrait ? new Rect(X(215), S(70), S(150), S(190)) : new Rect(X(330), S(90), S(190), S(210));
        public (double X, double Y, double K) Fireplace => Portrait ? (X(110), Yb(692), 0.78) : (X(560), Yb(602), 0.95);
        public (double X, double Y, double K) Tree => Portrait ? (X(320), Yb(704), 0.82) : (X(900), Yb(610), 1.05);
        // Arthur lies across the rug, head towards the fire; his mug of cocoa stands by his trunk
        public (double X, double Y, double K) Elephant => Portrait ? (X(196), Yb(736), 0.47) : (X(770), Yb(662), 0.686);
        public Rect Rug => Portrait ? new Rect(X(86), Yb(698), S(220), S(80)) : new Rect(X(645), Yb(620), S(250), S(88));
        public (double X, double Y, double K) Cocoa => Portrait ? (X(140), Yb(752), 0.8) : (X(688), Yb(680), 1.0);
    }

    // ------------------------------------------------------------------ brushes and shapes

    private static readonly Dictionary<uint, SolidColorBrush> Solids = new();

    private static Color Col(uint argb) => Color.FromArgb((byte)(argb >> 24), (byte)(argb >> 16), (byte)(argb >> 8), (byte)argb);

    private static Brush B(uint argb)
    {
        if (Solids.TryGetValue(argb, out var brush)) return brush;
        brush = new SolidColorBrush(Col(argb));
        brush.Freeze();
        return Solids[argb] = brush;
    }

    private static Brush VGrad(double y0, double y1, params (double At, uint Colour)[] stops)
    {
        var g = new LinearGradientBrush { MappingMode = BrushMappingMode.Absolute, StartPoint = new Point(0, y0), EndPoint = new Point(0, y1) };
        foreach (var (at, colour) in stops) g.GradientStops.Add(new GradientStop(Col(colour), at));
        g.Freeze();
        return g;
    }

    private static Brush Radial(Point c, double r, params (double At, uint Colour)[] stops)
    {
        var g = new RadialGradientBrush { MappingMode = BrushMappingMode.Absolute, Center = c, GradientOrigin = c, RadiusX = r, RadiusY = r };
        foreach (var (at, colour) in stops) g.GradientStops.Add(new GradientStop(Col(colour), at));
        g.Freeze();
        return g;
    }

    private static Pen P(uint argb, double width, bool round = false)
    {
        var pen = new Pen(B(argb), width);
        if (round) pen.StartLineCap = pen.EndLineCap = PenLineCap.Round;
        pen.Freeze();
        return pen;
    }

    private static Geometry Poly(params Point[] pts)
    {
        var g = new StreamGeometry();
        using (var c = g.Open())
        {
            c.BeginFigure(pts[0], true, true);
            for (int i = 1; i < pts.Length; i++) c.LineTo(pts[i], true, false);
        }
        g.Freeze();
        return g;
    }

    private static uint WithAlpha(uint argb, double alpha) => ((uint)Math.Clamp(alpha * 255, 0, 255) << 24) | (argb & 0xFFFFFF);

    // ------------------------------------------------------------------ night

    private static readonly double[][] Stars = MakeStars();

    private static double[][] MakeStars()
    {
        var r = new Random(3);
        var stars = new double[90][];
        for (int i = 0; i < stars.Length; i++)
            stars[i] = new[] { r.NextDouble(), r.NextDouble() * 0.55, 0.5 + r.NextDouble() * 0.9, 0.25 + r.NextDouble() * 0.45 };
        return stars;
    }

    /// <summary>The night without its snow (the snow is drawn on top, every frame).</summary>
    private static void DrawNight(DrawingContext dc, SceneFrame f)
    {
        double w = f.W, h = f.H;
        dc.DrawRectangle(VGrad(0, h, (0, 0xFF090E1B), (1, 0xFF18223B)), null, new Rect(0, 0, w, h));
        foreach (double[] s in Stars)
        {
            double r = Math.Max(f.S(s[2]), 0.8);
            dc.DrawEllipse(B(WithAlpha(0xFFDCE3F0, s[3])), null, new Point(s[0] * w, s[1] * h), r, r);
        }
        var (mx, my, mr) = f.Moon;
        dc.DrawEllipse(Radial(new Point(mx, my), mr * 5, (0, 0x38ECE6D2), (1, 0x00ECE6D2)), null, new Point(mx, my), mr * 5, mr * 5);
        dc.DrawEllipse(B(0xEBECE6D2), null, new Point(mx, my), mr, mr);

        double hz = f.Horizon;
        var far = new StreamGeometry();
        using (var c = far.Open())
        {
            c.BeginFigure(new Point(0, hz + f.S(20)), true, true);
            c.QuadraticBezierTo(new Point(w * 0.25, hz - f.S(30)), new Point(w * 0.5, hz + f.S(5)), true, true);
            c.QuadraticBezierTo(new Point(w * 0.75, hz + f.S(40)), new Point(w, hz - f.S(10)), true, true);
            c.LineTo(new Point(w, h), true, false);
            c.LineTo(new Point(0, h), true, false);
        }
        dc.DrawGeometry(VGrad(hz - f.S(30), h, (0, 0xFF3A4560), (1, 0xFF1D2640)), null, far);
        var near = new StreamGeometry();
        using (var c = near.Open())
        {
            c.BeginFigure(new Point(0, hz + f.S(60)), true, true);
            c.QuadraticBezierTo(new Point(w * 0.35, hz + f.S(10)), new Point(w * 0.7, hz + f.S(45)), true, true);
            c.QuadraticBezierTo(new Point(w * 1.05, hz + f.S(80)), new Point(w, hz + f.S(40)), true, true);
            c.LineTo(new Point(w, h), true, false);
            c.LineTo(new Point(0, h), true, false);
        }
        dc.DrawGeometry(VGrad(hz, h, (0, 0xE65F6B84), (1, 0xE62A3349)), null, near);
        foreach (var (px, py, ph) in f.Pines) Pine(dc, f.X(px), f.Yb(py), f.S(ph));
        var (cx, cy, k) = f.Cottage;
        Cottage(dc, cx, cy, f.S(k));
    }

    private static void Pine(DrawingContext dc, double x, double y, double h, uint dark = 0xFF0E1828, uint snow = 0xFF6C7891)
    {
        double w = h * 0.62;
        dc.DrawRectangle(B(0xFF16121A), null, new Rect(x - h * 0.04, y - h * 0.06, h * 0.08, h * 0.1));
        foreach (var (k, ww) in new[] { (0.0, 1.0), (0.28, 0.78), (0.52, 0.56) })
        {
            double top = y - h * (0.55 + k * 0.8), baseY = y - h * k * 0.85;
            dc.DrawGeometry(B(dark), null, Poly(new Point(x - w * ww / 2, baseY), new Point(x, top), new Point(x + w * ww / 2, baseY)));
            dc.DrawGeometry(B(snow), null, Poly(new Point(x - w * ww * 0.18, top + h * 0.12), new Point(x, top), new Point(x + w * ww * 0.18, top + h * 0.12)));
        }
    }

    private static void Cottage(DrawingContext dc, double x, double y, double s)
    {
        Point O(double a, double b) => new(x + a * s, y + b * s);
        dc.DrawRectangle(B(0xFF2A2232), null, new Rect(O(-26, -8), new Size(52 * s, 32 * s)));
        dc.DrawGeometry(B(0xFF8F9AB0), null, Poly(O(-32, -6), O(0, -30), O(32, -6)));
        dc.DrawRectangle(B(0xFF2A2232), null, new Rect(O(12, -30), new Size(7 * s, 14 * s)));
        var smoke = new StreamGeometry();
        using (var c = smoke.Open())
        {
            c.BeginFigure(O(15, -34), false, false);
            c.QuadraticBezierTo(O(21, -42), O(15, -48), true, true);
            c.QuadraticBezierTo(O(9, -55), O(17, -62), true, true);
        }
        dc.DrawGeometry(null, P(0x597D879C, 2.5 * s), smoke);
        dc.DrawRectangle(B(0xFFFFC970), null, new Rect(O(-16, 2), new Size(11 * s, 10 * s)));
        dc.DrawRectangle(B(0xFFFFC970), null, new Rect(O(5, 2), new Size(11 * s, 10 * s)));
        dc.DrawEllipse(Radial(O(0, 7), 18 * s, (0, 0x8CFFB15E), (1, 0x00FFB15E)), null, O(0, 7), 18 * s, 18 * s);
    }

    // snowfall in three depths, outside only; every flake melts away over the lowest fifth
    private static readonly (double X, double Y, double Speed, double Phase, double Size, double Sway, uint Colour)[] Flakes = MakeFlakes();

    private static (double, double, double, double, double, double, uint)[] MakeFlakes()
    {
        var random = new Random(7);
        double[] speed = { 12, 20, 30 }, size = { 1.8, 2.8, 4.2 }, alpha = { 0.28, 0.45, 0.62 }, sway = { 3, 5, 8 };
        var flakes = new (double, double, double, double, double, double, uint)[42];
        for (int i = 0; i < flakes.Length; i++)
        {
            int depth = i % 3;
            flakes[i] = (random.NextDouble(), random.NextDouble(), speed[depth] * (0.85 + random.NextDouble() * 0.3),
                random.NextDouble() * Math.PI * 2, size[depth] + random.NextDouble(), sway[depth],
                WithAlpha(0xFFFFFFFF, alpha[depth] + random.NextDouble() * 0.12));
        }
        return flakes;
    }

    private static void Snow(DrawingContext dc, SceneFrame f, double t)
    {
        double w = f.W, h = f.H;
        foreach (var fl in Flakes)
        {
            double travel = h + fl.Size * 2;
            double dist = fl.Y * travel + fl.Speed * t;
            double y = dist % travel - fl.Size;
            double lap = Math.Floor(dist / travel);
            double x = ((fl.X + lap * 0.618) % 1.0) * w + Math.Sin(t * 0.7 + fl.Phase) * fl.Sway;
            double melt = Math.Clamp((h - y) / (h * 0.2), 0, 1);
            double r = fl.Size / 2 * (0.6 + 0.4 * melt);
            if (melt < 1) dc.PushOpacity(melt);
            dc.DrawEllipse(B(fl.Colour), null, new Point(x, y), r, r);
            if (melt < 1) dc.Pop();
        }
    }

    // ------------------------------------------------------------------ room

    private static readonly double[][] WindowSnow = MakeWindowSnow();

    private static double[][] MakeWindowSnow()
    {
        var r = new Random(11);
        var flakes = new double[16][];
        for (int i = 0; i < flakes.Length; i++)
            flakes[i] = new[] { r.NextDouble(), r.NextDouble(), 6 + r.NextDouble() * 8, r.NextDouble() * 6.3, 0.6 + r.NextDouble() * 0.9 };
        return flakes;
    }

    private static readonly (double X, double Y, uint Colour)[] Bulbs =
    {
        (-22, -60, 0xFFD7B56D), (18, -72, 0xFFC95A64), (-8, -110, 0xFF8FB9D6), (26, -118, 0xFFD7B56D), (-26, -128, 0xFFC95A64),
        (6, -160, 0xFFD7B56D), (-14, -176, 0xFF8FB9D6), (12, -198, 0xFFC95A64), (-34, -86, 0xFF8FB9D6), (36, -90, 0xFFC95A64),
    };

    private static double Twinkle(double t, int i) => 0.55 + 0.45 * (0.5 + 0.5 * Math.Sin(t * 1.3 + i * 1.7));

    /// <summary>
    /// The room in two passes: moving false draws what stands still (into the bitmap), true draws what moves
    /// on top of it every frame: snow behind the window panes, the fire's flicker, lights, a blink, the steam.
    /// The darkening over everything is the caller's.
    /// </summary>
    private static void DrawRoom(DrawingContext dc, SceneFrame f, double t, bool moving)
    {
        double w = f.W, h = f.H, fy = f.FloorY;
        if (moving)
        {
            DrawWindow(dc, f, t, moving: true);
            var (mx, my, mk) = f.Fireplace;
            Fireplace(dc, mx, my, f.S(mk), t, moving: true);
            var (mtx, mty, mtk) = f.Tree;
            Tree(dc, mtx, mty, f.S(mtk), t, moving: true);
            var (max, may, mak) = f.Elephant;
            Elephant(dc, max, may, f.S(140 * mak), t, moving: true);
            var (mcx, mcy, mck) = f.Cocoa;
            Cocoa(dc, mcx, mcy, f.S(mck), t, moving: true);
            return;
        }
        dc.DrawRectangle(VGrad(0, fy, (0, 0xFF141A2B), (1, 0xFF1D1A28)), null, new Rect(0, 0, w, Math.Max(fy, 0)));
        for (double sx = 0; sx < w; sx += f.S(44)) dc.DrawRectangle(B(0x05FFFFFF), null, new Rect(sx, 0, f.S(14), Math.Max(fy, 0)));
        dc.DrawRectangle(B(0xFF1A1826), null, new Rect(0, fy - f.S(70), w, f.S(70)));
        dc.DrawRectangle(B(0xFF26222F), null, new Rect(0, fy - f.S(72), w, f.S(4)));
        dc.DrawRectangle(VGrad(fy, h, (0, 0xFF2B2019), (1, 0xFF1B140F)), null, new Rect(0, fy, w, Math.Max(h - fy, 0)));
        for (double py = fy + f.S(16); py < h; py += f.S(22)) dc.DrawLine(P(0x38000000, f.S(2)), new Point(0, py), new Point(w, py));

        DrawWindow(dc, f, t, moving: false);
        var (fx, fyy, fk) = f.Fireplace;
        Fireplace(dc, fx, fyy, f.S(fk), t, moving: false);
        Rect rug = f.Rug;
        dc.DrawEllipse(B(0xFF6B2732), null, new Point(rug.X + rug.Width / 2, rug.Y + rug.Height / 2), rug.Width / 2, rug.Height / 2);
        dc.DrawEllipse(null, P(0xFF8A3A44, f.S(3)), new Point(rug.X + rug.Width / 2, rug.Y + rug.Height / 2), rug.Width / 2 - f.S(12), rug.Height / 2 - f.S(6));
        var (tx, ty, tk) = f.Tree;
        Tree(dc, tx, ty, f.S(tk), t, moving: false);
        var (ax, ay, ak) = f.Elephant;
        Elephant(dc, ax, ay, f.S(140 * ak), t, moving: false);
        var (cx, cy, ck) = f.Cocoa;
        Cocoa(dc, cx, cy, f.S(ck), t, moving: false);
    }

    private static void DrawWindow(DrawingContext dc, SceneFrame f, double t, bool moving)
    {
        Rect r = f.Window;
        void Bars()
        {
            dc.DrawRoundedRectangle(null, P(0xFF3A2C24, f.S(9)), r, f.S(4), f.S(4));
            dc.DrawLine(P(0xFF3A2C24, f.S(6)), new Point(r.Left + r.Width / 2, r.Top), new Point(r.Left + r.Width / 2, r.Bottom));
            dc.DrawLine(P(0xFF3A2C24, f.S(6)), new Point(r.Left, r.Top + r.Height * 0.45), new Point(r.Right, r.Top + r.Height * 0.45));
        }
        if (moving)
        {
            // snow outside, then the frame again over it: the flakes stay behind the glass
            dc.PushClip(new RectangleGeometry(r));
            foreach (double[] s in WindowSnow)
            {
                double y = r.Top + (s[1] * r.Height + f.S(s[2]) * t) % (r.Height + f.S(4)) - f.S(2);
                double x = r.Left + s[0] * r.Width + Math.Sin(t * 0.7 + s[3]) * f.S(2);
                dc.DrawEllipse(B(0xCCFFFFFF), null, new Point(x, y), f.S(s[4]), f.S(s[4]));
            }
            dc.Pop();
            Bars();
            return;
        }
        dc.PushClip(new RectangleGeometry(r));
        dc.DrawRectangle(VGrad(r.Top, r.Bottom, (0, 0xFF090E1B), (1, 0xFF18223B)), null, r);
        for (int i = 0; i < 14; i++)
        {
            double[] s = Stars[i];
            double rad = Math.Max(f.S(s[2]), 0.8);
            dc.DrawEllipse(B(WithAlpha(0xFFDCE3F0, s[3])), null, new Point(r.Left + s[0] * r.Width, r.Top + s[1] * r.Height * 0.9), rad, rad);
        }
        dc.DrawEllipse(B(0xE6ECE6D2), null, new Point(r.Left + r.Width * 0.72, r.Top + r.Height * 0.24), r.Width * 0.09, r.Width * 0.09);
        var hill = new StreamGeometry();
        using (var c = hill.Open())
        {
            c.BeginFigure(new Point(r.Left, r.Top + r.Height * 0.78), true, true);
            c.QuadraticBezierTo(new Point(r.Left + r.Width * 0.5, r.Top + r.Height * 0.62), new Point(r.Right, r.Top + r.Height * 0.8), true, true);
            c.LineTo(r.BottomRight, true, false);
            c.LineTo(r.BottomLeft, true, false);
        }
        dc.DrawGeometry(VGrad(r.Top + r.Height * 0.6, r.Bottom, (0, 0xFF5F6B84), (1, 0xFF2A3349)), null, hill);
        Pine(dc, r.Left + r.Width * 0.22, r.Top + r.Height * 0.82, r.Height * 0.34);
        Pine(dc, r.Left + r.Width * 0.4, r.Top + r.Height * 0.8, r.Height * 0.26);
        Pine(dc, r.Left + r.Width * 0.8, r.Top + r.Height * 0.84, r.Height * 0.3);
        dc.Pop();
        Bars();
        dc.DrawRoundedRectangle(B(0xFF46362C), null, new Rect(r.Left - f.S(10), r.Bottom, r.Width + f.S(20), f.S(9)), f.S(2), f.S(2));
        dc.DrawRoundedRectangle(B(0xBFC9D1DE), null, new Rect(r.Left - f.S(6), r.Bottom - f.S(4), r.Width + f.S(12), f.S(5)), f.S(3), f.S(3));
    }

    private static void Bulb(DrawingContext dc, Point at, double r, uint colour, double k)
    {
        dc.DrawEllipse(B(WithAlpha(colour, 0.16 * k + 0.04)), null, at, r * 2.4, r * 2.4);
        Color c = Col(colour);
        double dim = 0.35 * (1 - k);
        dc.DrawEllipse(B(0xFF000000u | ((uint)(c.R * (1 - dim)) << 16) | ((uint)(c.G * (1 - dim)) << 8) | (uint)(c.B * (1 - dim))), null, at, r, r);
    }

    private static void Fireplace(DrawingContext dc, double x, double y, double s, double t, bool moving)
    {
        Point O(double a, double b) => new(x + a * s, y + b * s);
        void Glow(double alpha) => dc.DrawEllipse(
            Radial(O(0, -60), 240 * s, (0, WithAlpha(0xFFFF9A4A, alpha)), (0.5, WithAlpha(0xFFFF9A4A, alpha * 0.33)), (1, 0x00FF9A4A)),
            null, O(0, -60), 240 * s, 240 * s);
        if (moving)
        {
            // the warm light breathes over the still glow
            Glow(Math.Max(0, 0.06 + 0.05 * Math.Sin(t * 3.1) + 0.03 * Math.Sin(t * 7.3)));
            Flames(dc, O, t);
            var lights = new[] { (-62.0, -191.0, 0xFFD7B56Du), (-14.0, -193.0, 0xFFC95A64u), (30.0, -192.0, 0xFF8FB9D6u), (72.0, -191.0, 0xFFD7B56Du) };
            for (int i = 0; i < lights.Length; i++) Bulb(dc, O(lights[i].Item1, lights[i].Item2), 4 * s, lights[i].Item3, Twinkle(t, i + 20));
            return;
        }
        Glow(0.2);
        dc.DrawRectangle(B(0xFF3B3337), null, new Rect(O(-85, -185), new Size(170 * s, 185 * s)));
        Pen joint = P(0xFF2C2629, 2 * s);
        dc.DrawLine(joint, O(-85, -150), O(85, -150));
        foreach (double row in new[] { -115.0, -80.0, -45.0 })
        {
            dc.DrawLine(joint, O(-85, row), O(-50, row));
            dc.DrawLine(joint, O(50, row), O(85, row));
        }
        foreach (var (ax, ay, by) in new[] { (-40.0, -185.0, -150.0), (20.0, -185.0, -150.0), (-60.0, -150.0, -115.0), (60.0, -150.0, -115.0) })
            dc.DrawLine(joint, O(ax, ay), O(ax, by));
        dc.DrawRoundedRectangle(B(0xFF4C3A2F), null, new Rect(O(-100, -200), new Size(200 * s, 18 * s)), 3 * s, 3 * s);
        var box = new StreamGeometry();
        using (var c = box.Open())
        {
            c.BeginFigure(O(-50, 0), true, true);
            c.LineTo(O(-50, -95), true, false);
            c.QuadraticBezierTo(O(0, -130), O(50, -95), true, true);
            c.LineTo(O(50, 0), true, false);
        }
        dc.DrawGeometry(B(0xFF0F0A0B), null, box);
        dc.DrawRoundedRectangle(B(0xFF4A2E20), null, new Rect(O(-38, -14), new Size(76 * s, 9 * s)), 4 * s, 4 * s);
        dc.PushTransform(new RotateTransform(-8, O(0, -18).X, O(0, -18).Y));
        dc.DrawRoundedRectangle(B(0xFF5A3826), null, new Rect(O(-30, -22), new Size(60 * s, 9 * s)), 4 * s, 4 * s);
        dc.Pop();
        Mantel(dc, O, s);
    }

    /// <summary>The fire: its tips sway and stretch a little.</summary>
    private static void Flames(DrawingContext dc, Func<double, double, Point> O, double t)
    {
        double a1 = Math.Sin(t * 5.1), a2 = Math.Sin(t * 4.3 + 1), b1 = Math.Sin(t * 7.3), b2 = Math.Sin(t * 6.1 + 2);
        var outer = new StreamGeometry();
        using (var c = outer.Open())
        {
            c.BeginFigure(O(-30, -14), true, true);
            c.BezierTo(O(-34, -40), O(-14, -46), O(-12 + 3 * a1, -70 + 4 * b1), true, true);
            c.BezierTo(O(-2, -52), O(6, -60), O(4 + 4 * a2, -84 + 5 * b2), true, true);
            c.BezierTo(O(20, -62), O(30, -44), O(28, -14), true, true);
        }
        dc.DrawGeometry(VGrad(O(0, -84).Y, O(0, -14).Y, (0, 0xFFE0663A), (0.55, 0xFFF2A541), (1, 0xFFFFD98A)), null, outer);
        var inner = new StreamGeometry();
        using (var c = inner.Open())
        {
            c.BeginFigure(O(-12, -14), true, true);
            c.BezierTo(O(-14, -30), O(-4, -36), O(-2 + 2 * a2, -50 + 3 * b1), true, true);
            c.BezierTo(O(6, -38), O(14, -32), O(12, -14), true, true);
        }
        dc.DrawGeometry(B(0xE6FFE7A8), null, inner);
    }

    /// <summary>The garland on the mantel (its lights twinkle in the moving pass) and a stocking.</summary>
    private static void Mantel(DrawingContext dc, Func<double, double, Point> O, double s)
    {
        var swag = new StreamGeometry();
        using (var c = swag.Open())
        {
            c.BeginFigure(O(-96, -200), false, false);
            c.QuadraticBezierTo(O(-60, -186), O(-30, -198), true, true);
            c.QuadraticBezierTo(O(0, -186), O(30, -198), true, true);
            c.QuadraticBezierTo(O(60, -186), O(96, -200), true, true);
        }
        dc.DrawGeometry(null, P(0xFF1F5A42, 9 * s, round: true), swag);

        // a stocking
        Point S0(double a, double b) => O(55 + a, -182 + b);
        var stocking = new StreamGeometry();
        using (var c = stocking.Open())
        {
            c.BeginFigure(S0(0, 0), true, true);
            c.LineTo(S0(18, 0), true, false);
            c.LineTo(S0(18, 34), true, false);
            c.QuadraticBezierTo(S0(18, 44), S0(8, 44), true, true);
            c.LineTo(S0(-8, 44), true, false);
            c.QuadraticBezierTo(S0(-16, 44), S0(-16, 37), true, true);
            c.QuadraticBezierTo(S0(-16, 30), S0(-8, 30), true, true);
            c.LineTo(S0(0, 30), true, false);
        }
        dc.DrawGeometry(B(0xFFA83A46), null, stocking);
        dc.DrawRoundedRectangle(B(0xFFE9E4DA), null, new Rect(S0(-2, -4), new Size(22 * s, 9 * s)), 2 * s, 2 * s);
    }

    private static void Tree(DrawingContext dc, double x, double y, double s, double t, bool moving)
    {
        Point O(double a, double b) => new(x + a * s, y + b * s);
        if (moving)
        {
            for (int i = 0; i < Bulbs.Length; i++) Bulb(dc, O(Bulbs[i].X, Bulbs[i].Y), 5 * s, Bulbs[i].Colour, Twinkle(t, i));
            dc.DrawEllipse(B(WithAlpha(0xFFE7C877, 0.12 + 0.08 * Math.Sin(t * 1.1))), null, O(0, -224), 18 * s, 18 * s);
            return;
        }
        dc.DrawRectangle(B(0xFF3B291E), null, new Rect(O(-9, -28), new Size(18 * s, 28 * s)));
        dc.DrawGeometry(B(0xFF1D5340), null, Poly(O(-62, -28), O(0, -120), O(62, -28)));
        dc.DrawGeometry(B(0xFF22614B), null, Poly(O(-50, -84), O(0, -170), O(50, -84)));
        dc.DrawGeometry(B(0xFF287054), null, Poly(O(-36, -140), O(0, -222), O(36, -140)));
        Pen tinsel = P(0x80D7B56D, 2 * s);
        foreach (var (a, cp, b) in new[] { ((-50.0, -48.0), (0.0, -30.0), (46.0, -60.0)), ((-36.0, -104.0), (4.0, -90.0), (36.0, -116.0)), ((-24.0, -160.0), (2.0, -150.0), (22.0, -170.0)) })
        {
            var g = new StreamGeometry();
            using (var c = g.Open())
            {
                c.BeginFigure(O(a.Item1, a.Item2), false, false);
                c.QuadraticBezierTo(O(cp.Item1, cp.Item2), O(b.Item1, b.Item2), true, true);
            }
            dc.DrawGeometry(null, tinsel, g);
        }
        dc.DrawGeometry(B(0xFFE7C877), null, Poly(O(0, -240), O(6, -228), O(19, -226), O(9, -217), O(12, -204), O(0, -211), O(-12, -204), O(-9, -217), O(-19, -226), O(-6, -228)));
        dc.DrawRectangle(B(0xFFA83A46), null, new Rect(O(-58, -32), new Size(36 * s, 30 * s)));
        dc.DrawRectangle(B(0xFFD7B56D), null, new Rect(O(-43, -32), new Size(6 * s, 30 * s)));
        dc.DrawRectangle(B(0xFFD7B56D), null, new Rect(O(-58, -21), new Size(36 * s, 6 * s)));
        dc.DrawRectangle(B(0xFF3E5E86), null, new Rect(O(26, -24), new Size(30 * s, 22 * s)));
        dc.DrawRectangle(B(0xFFE9E4DA), null, new Rect(O(38, -24), new Size(6 * s, 22 * s)));
    }

    /// <summary>
    /// Arthur lying across the rug, centred at (x, y): his drawing [width] wide (as GoosEK5 drew it, never squashed),
    /// turned a quarter clockwise so his head points at the fire. A soft shadow of his own outline keeps him on the rug;
    /// now and then he blinks.
    /// </summary>
    private static void Elephant(DrawingContext dc, double x, double y, double width, double t, bool moving)
    {
        BitmapImage image = Arthur();
        double height = width * image.PixelHeight / image.PixelWidth;
        var dst = new Rect(x - width / 2, y - height / 2, width, height);
        double pad = width * 0.1208;
        if (moving)
        {
            Blink(dc, x, y, width, dst, t);
            return;
        }

        // the fire is on the left: the shadow falls a little right and down
        dc.PushTransform(new TranslateTransform(width * 0.02, width * 0.03));
        dc.PushTransform(new RotateTransform(90, x, y));
        dc.DrawImage(ArthurShadow(), new Rect(dst.Left - pad, dst.Top - pad, dst.Width + 2 * pad, dst.Height + 2 * pad));
        dc.Pop();
        dc.Pop();

        dc.PushTransform(new RotateTransform(90, x, y));
        dc.DrawImage(image, dst);
        dc.Pop();
    }

    private static void Blink(DrawingContext dc, double x, double y, double width, Rect dst, double t)
    {
        double phase = t % 5.2;
        if (phase >= 0.18) return;
        dc.PushTransform(new RotateTransform(90, x, y));
        {
            double shut = Math.Sin(phase / 0.18 * Math.PI); // 0 → 1 → 0
            foreach (var (cx, cy, rx, ry) in new[] { (0.2795, 0.6230, 0.110, 0.0783), (0.7011, 0.6275, 0.1228, 0.0727) })
            {
                var eye = new Rect(dst.Left + (cx - rx) * dst.Width, dst.Top + (cy - ry) * dst.Height, 2 * rx * dst.Width, 2 * ry * dst.Height);
                dc.PushClip(new EllipseGeometry(eye));
                dc.DrawRectangle(B(0xFFBDA689), null, new Rect(eye.Left, eye.Top, eye.Width, eye.Height * shut));
                dc.DrawLine(P(0xFF8E7A5E, width * 0.012), new Point(eye.Left, eye.Top + eye.Height * shut), new Point(eye.Right, eye.Top + eye.Height * shut));
                dc.Pop();
            }
        }
        dc.Pop();
    }

    /// <summary>A mug of hot cocoa by Arthur's trunk, its base centred at (x, y); s is pixels per design unit. The steam drifts up.</summary>
    private static void Cocoa(DrawingContext dc, double x, double y, double s, double t, bool moving)
    {
        Point O(double a, double b) => new(x + a * s, y + b * s);
        if (moving)
        {
            Steam(dc, O, s, t);
            return;
        }
        dc.DrawEllipse(B(0x47000000), null, O(0, 0), 13 * s, 2.5 * s);
        dc.DrawEllipse(null, P(0xFFB5453F, 2.6 * s), O(-10.5, -11), 5 * s, 5 * s); // the handle, away from Arthur
        var body = new StreamGeometry();
        using (var c = body.Open())
        {
            c.BeginFigure(O(-10, -20), true, true);
            c.LineTo(O(10, -20), true, false);
            c.LineTo(O(9, -2), true, false);
            c.QuadraticBezierTo(O(9, 0), O(7, 0), true, true);
            c.LineTo(O(-7, 0), true, false);
            c.QuadraticBezierTo(O(-9, 0), O(-9, -2), true, true);
        }
        dc.DrawGeometry(B(0xFFB5453F), null, body);
        dc.DrawRectangle(B(0xFFE9E4DA), null, new Rect(O(-9.6, -13), new Size(19.2 * s, 3 * s)));
        dc.DrawEllipse(B(0xFFD9CFC0), null, O(0, -20), 10 * s, 2.5 * s);
        dc.DrawEllipse(B(0xFF6B3F2A), null, O(0, -20), 8.5 * s, 1.8 * s);
        dc.DrawRoundedRectangle(B(0xFFF4EFE6), null, new Rect(O(-5, -22.4), new Size(4.5 * s, 2.8 * s)), s, s);
        dc.DrawRoundedRectangle(B(0xFFF4EFE6), null, new Rect(O(1, -22.9), new Size(4.5 * s, 2.8 * s)), s, s);
    }

    /// <summary>Steam over the mug: three wisps rising and fading, one after another.</summary>
    private static void Steam(DrawingContext dc, Func<double, double, Point> O, double s, double t)
    {
        for (int i = 0; i < 3; i++)
        {
            double phase = (t * 0.35 + i / 3.0) % 1.0;
            double alpha = Math.Sin(phase * Math.PI) * 0.45;
            double bx = -4 + i * 4, y0 = -24 - phase * 14, sway = Math.Sin(t * 1.7 + i * 2.1) * 2;
            var wisp = new StreamGeometry();
            using (var c = wisp.Open())
            {
                c.BeginFigure(O(bx, y0), false, false);
                c.QuadraticBezierTo(O(bx + 3 + sway, y0 - 5), O(bx + sway * 0.5, y0 - 10), true, true);
                c.QuadraticBezierTo(O(bx - 3 + sway, y0 - 15), O(bx + sway, y0 - 20), true, true);
            }
            dc.DrawGeometry(null, P(WithAlpha(0xFFFFFFFF, alpha), 1.6 * s, round: true), wisp);
        }
    }
}
