using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Data;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Shapes;
using MicBridge.Services;

namespace MicBridge;

/// <summary>How a theme moves: the three groups the user chose, the old one split by era (same as the phone).</summary>
public enum MotionStyle { Main, Glass, Xmas, Summer, Aero, Hud, Classic, Steam, Blocks }

/// <summary>
/// Small one-shot animations, in three groups:
/// main themes (Dark, Light, Indigo, Glass) — smooth: things flow, buttons spring;
/// themed ones (Christmas, Summer) — festive: snowflakes, water rings, sun rays, a garland meter;
/// old ones (Aero, Amber, Olive, Navy, Blocks) — each moves the way its era did.
/// Every effect is a function of t = 0..1 driven by the render clock while it plays (well under a
/// second; the Navy notice 2.4 s), so nothing runs in the background. The self-test can stop each one
/// at a chosen moment and photograph it.
/// </summary>
public static class Motion
{
    private static readonly Dictionary<object, EventHandler> Running = new();
    private static readonly List<(Action<double> Frame, Action? Done)> Frozen = new();

    /// <summary>The self-test turns animations off for its normal pictures.</summary>
    internal static bool TestMode { get; set; }

    /// <summary>Self-test: every effect started now shows this moment and stays until <see cref="FinishFrozen"/>.</summary>
    internal static double? FreezeAt { get; set; }

    /// <summary>Self-test: animations on whatever Windows says, to click through the app as a person would.</summary>
    internal static bool ForceOn { get; set; }

    private static bool _userOff;

    /// <summary>"Вимкнути анімації" on the Look page.</summary>
    public static bool UserOff
    {
        get => _userOff;
        set
        {
            if (_userOff == value) return;
            _userOff = value;
            UserOffChanged?.Invoke(null, EventArgs.Empty);
        }
    }

    /// <summary>The backdrops (snow, glass colours, the Christmas scene) start or stop.</summary>
    public static event EventHandler? UserOffChanged;

    /// <summary>Off when Windows' "Show animations" is off, or the user turned them off here: then the app stands still too.</summary>
    public static bool Enabled => FreezeAt.HasValue || ForceOn || (!TestMode && !UserOff && SystemParameters.ClientAreaAnimation);

    public static MotionStyle Style => ThemeManager.CurrentId switch
    {
        "glass" => MotionStyle.Glass,
        "xmas" => MotionStyle.Xmas,
        "summer" => MotionStyle.Summer,
        "aero" => MotionStyle.Aero,
        "amber" => MotionStyle.Hud,
        "olive" => MotionStyle.Classic,
        "navy" => MotionStyle.Steam,
        "pixel" => MotionStyle.Blocks,
        _ => MotionStyle.Main,
    };

    /// <summary>Plays <paramref name="frame"/> from t = 0 to 1 over <paramref name="ms"/>; a new play with the same key replaces the old one.</summary>
    public static void Play(object key, double ms, Action<double> frame, Action? done = null)
    {
        Stop(key);
        if (FreezeAt is double at)
        {
            frame(at);
            Frozen.Add((frame, done));
            return;
        }
        var clock = Stopwatch.StartNew();
        EventHandler? tick = null;
        tick = (_, _) =>
        {
            double t = Math.Min(1, clock.Elapsed.TotalMilliseconds / ms);
            frame(t);
            if (t >= 1)
            {
                Stop(key);
                done?.Invoke();
            }
        };
        Running[key] = tick;
        CompositionTarget.Rendering += tick;
        frame(0);
    }

    private static void Stop(object key)
    {
        if (Running.Remove(key, out EventHandler? old)) CompositionTarget.Rendering -= old;
    }

    /// <summary>Self-test: ends the frozen effects so the next picture starts clean.</summary>
    internal static void FinishFrozen()
    {
        foreach (var (frame, done) in Frozen)
        {
            frame(1);
            done?.Invoke();
        }
        Frozen.Clear();
    }

    // ------------------------------------------------------------------ helpers

    /// <summary>A value through (time, value) points, straight between them.</summary>
    public static double Track(double t, params (double T, double V)[] points)
    {
        if (t <= points[0].T) return points[0].V;
        for (int i = 1; i < points.Length; i++)
        {
            if (t <= points[i].T)
            {
                var (t0, v0) = points[i - 1];
                var (t1, v1) = points[i];
                return v0 + (v1 - v0) * ((t - t0) / (t1 - t0));
            }
        }
        return points[^1].V;
    }

    public static double EaseOut(double t) => 1 - Math.Pow(1 - t, 3);

    /// <summary>Overshoots a little and settles, like a spring.</summary>
    public static double Back(double t, double amount = 1.2)
    {
        double u = t - 1;
        return 1 + (amount + 1) * u * u * u + amount * u * u;
    }

    public static double Steps(double t, int n) => t >= 1 ? 1 : Math.Floor(t * n) / n;

    private static (ScaleTransform S, RotateTransform R, TranslateTransform T) Transforms(UIElement e)
    {
        if (e.RenderTransform is TransformGroup g && g.Children.Count == 3 &&
            g.Children[0] is ScaleTransform s && g.Children[1] is RotateTransform r && g.Children[2] is TranslateTransform tr)
        {
            return (s, r, tr);
        }
        var group = new TransformGroup();
        var scale = new ScaleTransform();
        var rotate = new RotateTransform();
        var move = new TranslateTransform();
        group.Children.Add(scale);
        group.Children.Add(rotate);
        group.Children.Add(move);
        e.RenderTransform = group;
        return (scale, rotate, move);
    }

    private static void ResetTransforms(UIElement e)
    {
        var (s, r, m) = Transforms(e);
        s.ScaleX = s.ScaleY = 1;
        r.Angle = 0;
        m.X = m.Y = 0;
    }

    // ------------------------------------------------------------------ page change

    public static void PageIn(FrameworkElement page)
    {
        if (!Enabled) return;
        var (s, _, m) = Transforms(page);
        page.RenderTransformOrigin = new Point(0.5, 0);
        Action<double>? frame = Style switch
        {
            MotionStyle.Main => t => { page.Opacity = t; m.Y = 8 * (1 - EaseOut(t)); },
            MotionStyle.Glass => t =>
            {
                page.Opacity = Math.Min(1, t * 1.5);
                double b = Back(t, 1.0);
                m.Y = 8 * (1 - b);
                s.ScaleX = s.ScaleY = 0.98 + 0.02 * b;
            },
            MotionStyle.Xmas => t => { page.Opacity = t; m.Y = -12 * (1 - EaseOut(t)); },
            MotionStyle.Summer => t => { page.Opacity = Math.Min(1, t * 1.5); m.X = 16 * (1 - Back(t, 1.4)); },
            MotionStyle.Aero or MotionStyle.Steam => t => page.Opacity = t,
            MotionStyle.Hud => t => page.Opacity = Track(t, (0, 0), (0.3, 1), (0.5, 0.3), (1, 1)),
            MotionStyle.Blocks => t => m.X = 16 * (1 - Steps(t, 4)),
            _ => null,
        };
        if (frame == null) return;
        double ms = Style switch
        {
            MotionStyle.Glass or MotionStyle.Summer => 300,
            MotionStyle.Xmas => 320,
            MotionStyle.Aero or MotionStyle.Steam => 150,
            MotionStyle.Hud => 180,
            MotionStyle.Blocks => 200,
            _ => 220,
        };
        Play(page, ms, frame, () =>
        {
            page.Opacity = 1;
            ResetTransforms(page);
        });
    }

    // ------------------------------------------------------------------ status text

    /// <summary>A new status: fades in, or (amber) types itself with a cursor, then the binding takes over again.</summary>
    public static void StatusChanged(TextBlock title, TextBlock subtitle, string text, string bindingPath)
    {
        if (!Enabled) return;
        switch (Style)
        {
            case MotionStyle.Hud:
                int len = text.Length;
                double typing = 40.0 * len;
                Play(title, typing + 480, t =>
                {
                    double ms = t * (typing + 480);
                    if (ms < typing)
                    {
                        title.Text = text[..(int)(ms / 40)] + "_";
                    }
                    else
                    {
                        bool cursor = (int)((ms - typing) / 120) % 2 == 1;
                        title.Text = text + (cursor ? "_" : "");
                    }
                }, () => BindingOperations.SetBinding(title, TextBlock.TextProperty, new Binding(bindingPath)));
                break;
            case MotionStyle.Classic or MotionStyle.Blocks:
                break;
            default:
                double fade = Style is MotionStyle.Aero or MotionStyle.Steam ? 240 : 300;
                Play(subtitle, fade, t =>
                {
                    title.Opacity = t;
                    subtitle.Opacity = t;
                }, () => title.Opacity = subtitle.Opacity = 1);
                break;
        }
    }

    // ------------------------------------------------------------------ connected

    /// <summary>
    /// The moment a phone connects. <paramref name="tile"/> is a canvas at the centre of the status icon,
    /// <paramref name="card"/> a clipped canvas over the status card, <paramref name="screen"/> one over the page,
    /// <paramref name="banner"/> one over the blocky picture.
    /// </summary>
    public static void Connected(Canvas tile, Canvas card, Canvas screen, Canvas banner, TextBlock title, Border notice, double tileSize)
    {
        if (!Enabled) return;
        Brush live = (Brush)Application.Current.Resources["LiveBrush"];
        Brush accent = (Brush)Application.Current.Resources["AccentBrush"];
        switch (Style)
        {
            case MotionStyle.Main:
                Ring(tile, tileSize, live, 2, 0, 750, 750);
                break;
            case MotionStyle.Glass:
                Ring(tile, tileSize, Brushes.White, 2.1, 0, 800, 800);
                break;
            case MotionStyle.Summer:
                // two rings, like a drop falling into water
                Ring(tile, tileSize, accent, 2.3, 0, 1100, 1340);
                Ring(tile, tileSize, accent, 2.3, 240, 1100, 1340, "ring2");
                break;
            case MotionStyle.Xmas:
                Burst(tile, 12, 950, 70, tileSize * 0.6, i => i % 2 == 1 ? Dot(Color.FromRgb(0xD7, 0xB5, 0x6D)) : Snowflake(), EaseOut, stepped: false);
                break;
            case MotionStyle.Blocks:
                Burst(banner, 8, 600, 70, 24, _ => Block(), t => Steps(t, 6), stepped: true, centreOfCanvas: true);
                break;
            case MotionStyle.Aero:
                Glint(card);
                break;
            case MotionStyle.Hud:
                ScanLine(screen);
                break;
            case MotionStyle.Classic:
                Play(title, 700, t => title.Opacity = t < 1 && (int)Math.Floor(t * 4) % 2 == 1 ? 0 : 1, () => title.Opacity = 1);
                break;
            case MotionStyle.Steam:
                var (_, _, m) = Transforms(notice);
                notice.Visibility = Visibility.Visible;
                Play(notice, 2400, t => m.Y = Track(t, (0, 1), (0.15, 0), (0.85, 0), (1, 1)) * 140,
                    () => notice.Visibility = Visibility.Collapsed);
                break;
        }
    }

    private static void Ring(Canvas host, double size, Brush brush, double to, double delay, double ms, double total, string key = "ring")
    {
        var ring = new Border
        {
            Width = size,
            Height = size,
            BorderBrush = brush,
            BorderThickness = new Thickness(2),
            CornerRadius = (CornerRadius)Application.Current.Resources["SmallRadius"],
            Opacity = 0,
            RenderTransformOrigin = new Point(0.5, 0.5),
            IsHitTestVisible = false,
        };
        var scale = new ScaleTransform();
        ring.RenderTransform = scale;
        Canvas.SetLeft(ring, -size / 2);
        Canvas.SetTop(ring, -size / 2);
        host.Children.Add(ring);
        Play((host, key), total, t =>
        {
            double local = (t * total - delay) / ms;
            if (local < 0 || local > 1)
            {
                ring.Opacity = 0;
                return;
            }
            double e = EaseOut(local);
            scale.ScaleX = scale.ScaleY = 1 + (to - 1) * e;
            ring.Opacity = 0.75 * (1 - e);
        }, () => host.Children.Remove(ring));
    }

    private static void Burst(Canvas host, int count, double ms, double distance, double start, Func<int, FrameworkElement> make,
        Func<double, double> ease, bool stepped, bool centreOfCanvas = false)
    {
        var bits = new List<(FrameworkElement E, double Dx, double Dy, double D)>();
        double cx = centreOfCanvas ? host.ActualWidth / 2 : 0;
        double cy = centreOfCanvas ? host.ActualHeight * 0.4 : 0;
        for (int i = 0; i < count; i++)
        {
            double jitter = i * 37 % 11 / 11.0;
            double a = i / (double)count * 2 * Math.PI + jitter * 0.4;
            FrameworkElement e = make(i);
            e.IsHitTestVisible = false;
            host.Children.Add(e);
            bits.Add((e, Math.Cos(a), Math.Sin(a), distance + jitter * 16));
        }
        Play((host, "burst"), ms, t =>
        {
            double e = ease(t);
            foreach (var (el, dx, dy, d) in bits)
            {
                double r = start + d * e;
                Canvas.SetLeft(el, cx + dx * r - el.Width / 2);
                Canvas.SetTop(el, cy + dy * r - el.Height / 2);
                el.Opacity = 1 - (stepped ? e : t); // the blocky bits fade in jumps too
            }
        }, () =>
        {
            foreach (var bit in bits) host.Children.Remove(bit.E);
        });
    }

    private static FrameworkElement Dot(Color c) => new Ellipse { Width = 6, Height = 6, Fill = new SolidColorBrush(c) };

    private static FrameworkElement Block() => new Rectangle { Width = 8, Height = 8, Fill = new SolidColorBrush(Color.FromRgb(0x52, 0xA5, 0x35)) };

    private static FrameworkElement Snowflake() => new Path
    {
        Width = 12,
        Height = 12,
        Stretch = Stretch.None,
        Stroke = new SolidColorBrush(Color.FromRgb(0xF6, 0xF2, 0xE7)),
        StrokeThickness = 1.5,
        StrokeStartLineCap = PenLineCap.Round,
        StrokeEndLineCap = PenLineCap.Round,
        Data = Geometry.Parse("M6,0 L6,12 M0.8,3 L11.2,9 M0.8,9 L11.2,3"),
    };

    private static void Glint(Canvas card)
    {
        double w = card.ActualWidth, h = card.ActualHeight;
        if (w <= 0 || h <= 0) return;
        var band = new Polygon
        {
            Points = new PointCollection { new(18, 0), new(52, 0), new(34, h), new(0, h) },
            Fill = new SolidColorBrush(Color.FromArgb(0x8C, 0xFF, 0xFF, 0xFF)),
            IsHitTestVisible = false,
        };
        card.Children.Add(band);
        Play(card, 650, t => Canvas.SetLeft(band, -60 + (w + 80) * (0.5 - 0.5 * Math.Cos(Math.PI * t))),
            () => card.Children.Remove(band));
    }

    private static void ScanLine(Canvas screen)
    {
        double w = screen.ActualWidth, h = screen.ActualHeight;
        if (w <= 0 || h <= 0) return;
        var glow = new Rectangle { Width = w, Height = 24, Fill = new SolidColorBrush(Color.FromArgb(0x1F, 0xFF, 0xA0, 0x00)) };
        var line = new Rectangle { Width = w, Height = 2, Fill = new SolidColorBrush(Color.FromArgb(0xCC, 0xFF, 0xA0, 0x00)) };
        screen.Children.Add(glow);
        screen.Children.Add(line);
        Play(screen, 700, t =>
        {
            Canvas.SetTop(line, h * t);
            Canvas.SetTop(glow, h * t - 24);
        }, () =>
        {
            screen.Children.Remove(glow);
            screen.Children.Remove(line);
        });
    }

    // ------------------------------------------------------------------ press

    /// <summary>Feedback for the microphone buttons, in the theme's way.</summary>
    public static void Pressed(Control button)
    {
        if (!Enabled) return;
        var (s, r, m) = Transforms(button);
        button.RenderTransformOrigin = Style == MotionStyle.Xmas ? new Point(0.5, 0) : new Point(0.5, 0.5);
        Action<double>? frame = null;
        Action? done = null;
        switch (Style)
        {
            case MotionStyle.Main:
                frame = t => s.ScaleX = s.ScaleY = Track(t, (0, 1), (0.35, 0.96), (0.75, 1.01), (1, 1));
                break;
            case MotionStyle.Glass:
                frame = t => s.ScaleX = s.ScaleY = Track(t, (0, 1), (0.3, 0.93), (0.7, 1.03), (1, 1));
                break;
            case MotionStyle.Xmas:
                // swings from the top, like a bell
                frame = t => r.Angle = Track(t, (0, 0), (0.2, -3), (0.45, 2.5), (0.7, -1.2), (1, 0));
                break;
            case MotionStyle.Summer:
                frame = t =>
                {
                    s.ScaleX = Track(t, (0, 1), (0.3, 1.05), (0.6, 0.98), (1, 1));
                    s.ScaleY = Track(t, (0, 1), (0.3, 0.9), (0.6, 1.04), (1, 1));
                };
                break;
            case MotionStyle.Aero or MotionStyle.Steam:
                // the blue glow of a pressed glass button; a light flash in the launcher
                var glow = new DropShadowEffect
                {
                    Color = Style == MotionStyle.Aero ? Color.FromRgb(0x6E, 0xBE, 0xFF) : Colors.White,
                    ShadowDepth = 0,
                    BlurRadius = Style == MotionStyle.Aero ? 18 : 12,
                    Opacity = 0,
                };
                button.Effect = glow;
                frame = t => glow.Opacity = Track(t, (0, 0), (0.3, Style == MotionStyle.Aero ? 0.9 : 0.7), (1, 0));
                done = () => button.ClearValue(UIElement.EffectProperty);
                break;
            case MotionStyle.Blocks:
                frame = t => m.Y = t < 0.9 ? 3 : 0;
                break;
            case MotionStyle.Classic:
                // pressed in: the bevel turns over and the face moves by a pixel
                Brush tl = Bevel.GetTopLeft(button), br = Bevel.GetBottomRight(button);
                frame = t =>
                {
                    bool down = t < 0.9;
                    m.X = m.Y = down ? 1 : 0;
                    Bevel.SetTopLeft(button, down ? br : tl);
                    Bevel.SetBottomRight(button, down ? tl : br);
                };
                done = () =>
                {
                    button.ClearValue(Bevel.TopLeftProperty);
                    button.ClearValue(Bevel.BottomRightProperty);
                };
                break;
            case MotionStyle.Hud:
                // inverted for a moment
                var amber = new SolidColorBrush(Color.FromRgb(0xFF, 0xA0, 0x00));
                frame = t =>
                {
                    if (t < 0.9)
                    {
                        button.Background = amber;
                        button.Foreground = Brushes.Black;
                    }
                    else
                    {
                        button.ClearValue(Control.BackgroundProperty);
                        button.ClearValue(Control.ForegroundProperty);
                    }
                };
                break;
        }
        if (frame == null) return;
        double ms = Style switch
        {
            MotionStyle.Glass or MotionStyle.Summer => 460,
            MotionStyle.Xmas => 560,
            MotionStyle.Aero => 420,
            MotionStyle.Steam or MotionStyle.Classic => 220,
            MotionStyle.Blocks => 200,
            MotionStyle.Hud => 160,
            _ => 320,
        };
        Play(button, ms, frame, () =>
        {
            frame(1);
            ResetTransforms(button);
            done?.Invoke();
        });
    }
}

/// <summary>Attach to a button to give it the theme's press feedback: local:Press.On="True".</summary>
public static class Press
{
    public static readonly DependencyProperty OnProperty = DependencyProperty.RegisterAttached(
        "On", typeof(bool), typeof(Press), new PropertyMetadata(false, (d, e) =>
        {
            if (d is Control c && e.NewValue is true) c.PreviewMouseLeftButtonDown += (_, _) => Motion.Pressed(c);
        }));

    public static bool GetOn(DependencyObject d) => (bool)d.GetValue(OnProperty);

    public static void SetOn(DependencyObject d, bool value) => d.SetValue(OnProperty, value);
}
