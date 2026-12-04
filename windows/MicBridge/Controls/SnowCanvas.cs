using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Shapes;

namespace MicBridge;

/// <summary>Gentle falling snow for the Christmas theme. Animates only while visible.</summary>
public sealed class SnowCanvas : Canvas
{
    private sealed class Flake
    {
        public Ellipse Shape = null!;
        public double X;
        public double Y;
        public double Speed;
        public double Phase;
        public double Size;
    }

    private readonly List<Flake> _flakes = new();
    private readonly Random _random = new(7);
    private TimeSpan _last = TimeSpan.Zero;
    private bool _running;

    public SnowCanvas()
    {
        IsHitTestVisible = false;
        ClipToBounds = true;
        IsVisibleChanged += (_, _) => UpdateRunning();
        Loaded += (_, _) => UpdateRunning();
        Unloaded += (_, _) => Stop();
    }

    private void UpdateRunning()
    {
        if (IsVisible && IsLoaded) Start();
        else Stop();
    }

    private void Start()
    {
        if (_running) return;
        if (_flakes.Count == 0)
        {
            for (int i = 0; i < 36; i++)
            {
                double size = 2 + _random.NextDouble() * 3;
                var shape = new Ellipse
                {
                    Width = size,
                    Height = size,
                    Fill = Brushes.White,
                    Opacity = 0.3 + _random.NextDouble() * 0.6,
                };
                Children.Add(shape);
                _flakes.Add(new Flake
                {
                    Shape = shape,
                    X = _random.NextDouble(),
                    Y = _random.NextDouble(),
                    Speed = 10 + _random.NextDouble() * 22,
                    Phase = _random.NextDouble() * Math.PI * 2,
                    Size = size,
                });
            }
        }
        _last = TimeSpan.Zero;
        CompositionTarget.Rendering += OnRendering;
        _running = true;
    }

    private void Stop()
    {
        if (!_running) return;
        CompositionTarget.Rendering -= OnRendering;
        _running = false;
    }

    private void OnRendering(object? sender, EventArgs e)
    {
        if (e is not RenderingEventArgs re || re.RenderingTime == _last) return;
        double dt = _last == TimeSpan.Zero ? 0.016 : Math.Min((re.RenderingTime - _last).TotalSeconds, 0.1);
        _last = re.RenderingTime;

        double w = ActualWidth;
        double h = ActualHeight;
        if (w <= 0 || h <= 0) return;
        double t = re.RenderingTime.TotalSeconds;

        foreach (Flake f in _flakes)
        {
            f.Y += f.Speed * dt / h;
            if (f.Y > 1)
            {
                f.Y -= 1;
                f.X = _random.NextDouble();
            }
            SetLeft(f.Shape, f.X * w + Math.Sin(t * 0.8 + f.Phase) * 6);
            SetTop(f.Shape, f.Y * (h + f.Size) - f.Size);
        }
    }
}
