using System;
using NAudio.Wave;

namespace MicBridge.Audio;

/// <summary>
/// Smooths out network jitter: the network thread writes 10 ms frames, the sound card
/// pulls whatever it needs.
/// <list type="bullet">
/// <item>The delay adapts: every time the buffer runs dry it grows by 10 ms (up to 300 ms),
/// and after 15 calm seconds it shrinks back by 5 ms towards the minimum the user chose —
/// so a too-small setting or a bad Wi‑Fi moment can't make the voice choppy for long.</item>
/// <item>Gaps fade out and back in over 2 ms, and audio dropped because of clock drift is
/// cross-faded, so there are no clicks ("robot" sound) when the network hiccups.</item>
/// </list>
/// </summary>
public sealed class JitterBuffer : ISampleProvider
{
    private const int Fade = 96;            // 2 ms at 48 kHz
    private const int GrowStep = 480;        // 10 ms
    private const int ShrinkStep = 240;      // 5 ms
    private const long CalmMs = 15_000;

    private readonly object _lock = new();
    private readonly float[] _ring;
    private readonly int _maxTarget;
    private int _read;
    private int _count;
    private bool _priming = true;
    private int _fadeIn = Fade;              // < Fade while fading back in after a gap
    private int _minTarget;
    private int _target;
    private long _calmSince = Environment.TickCount64;
    private float _last;                     // the last sample handed to the sound card

    public JitterBuffer(int sampleRate, int capacitySeconds = 2)
    {
        _ring = new float[sampleRate * capacitySeconds];
        _maxTarget = sampleRate * 300 / 1000;
        WaveFormat = WaveFormat.CreateIeeeFloatWaveFormat(sampleRate, 1);
        SetTargetMs(40);
    }

    public WaveFormat WaveFormat { get; }

    public long Underruns { get; private set; }
    public long Drops { get; private set; }

    /// <summary>The smallest delay; the buffer grows above it by itself when the network needs it.</summary>
    public void SetTargetMs(int ms)
    {
        lock (_lock)
        {
            _minTarget = Math.Clamp(WaveFormat.SampleRate * ms / 1000, 480, _maxTarget);
            _target = Math.Max(_target, _minTarget);
            if (_target > _minTarget) _calmSince = Environment.TickCount64; // shrink gently from here
        }
    }

    /// <summary>The delay the buffer aims for right now (≥ the minimum).</summary>
    public int TargetMs
    {
        get { lock (_lock) return (int)(_target * 1000L / WaveFormat.SampleRate); }
    }

    public int BufferedMs
    {
        get { lock (_lock) return (int)(_count * 1000L / WaveFormat.SampleRate); }
    }

    public void Clear()
    {
        lock (_lock)
        {
            _read = 0;
            _count = 0;
            _priming = true;
            _target = _minTarget;
            _calmSince = Environment.TickCount64;
        }
    }

    public void Write(ReadOnlySpan<float> data)
    {
        lock (_lock)
        {
            int len = _ring.Length;
            foreach (float s in data)
            {
                if (_count == len)
                {
                    _read = (_read + 1) % len;
                    _count--;
                }
                _ring[(_read + _count) % len] = s;
                _count++;
            }

            long now = Environment.TickCount64;
            if (_target > _minTarget && now - _calmSince > CalmMs)
            {
                _target = Math.Max(_minTarget, _target - ShrinkStep);
                _calmSince = now;
            }

            // Phone and PC clocks drift apart slowly; trim back to the target when the delay grows.
            int limit = _target + Math.Max(_target, 960);
            if (_count > limit)
            {
                int drop = _count - _target;
                int from = _read;
                int to = (_read + drop) % len;
                // Cross-fade the audio we skip into the audio we keep: no click at the cut.
                int fade = Math.Min(Fade, Math.Min(drop, _count - drop));
                for (int i = 0; i < fade; i++)
                {
                    float w = (i + 1f) / (fade + 1f);
                    int a = (from + i) % len, b = (to + i) % len;
                    _ring[b] = _ring[a] * (1f - w) + _ring[b] * w;
                }
                _read = to;
                _count -= drop;
                Drops++;
            }
        }
    }

    public int Read(float[] buffer, int offset, int count)
    {
        lock (_lock)
        {
            if (_priming)
            {
                if (_count >= _target)
                {
                    _priming = false;
                    _fadeIn = 0;
                }
                else
                {
                    Array.Clear(buffer, offset, count);
                    _last = 0f;
                    return count;
                }
            }

            int n = Math.Min(count, _count);
            int len = _ring.Length;
            int first = Math.Min(n, len - _read);
            Array.Copy(_ring, _read, buffer, offset, first);
            if (n > first) Array.Copy(_ring, 0, buffer, offset + first, n - first);
            _read = (_read + n) % len;
            _count -= n;

            for (int i = 0; i < n && _fadeIn < Fade; i++, _fadeIn++)
                buffer[offset + i] *= (_fadeIn + 1f) / Fade;

            if (n < count)
            {
                // Ran dry: fade out what we have, wait a bit longer next time.
                int fade = Math.Min(Fade, n);
                for (int i = 0; i < fade; i++)
                    buffer[offset + n - fade + i] *= 1f - (i + 1f) / fade;
                Array.Clear(buffer, offset + n, count - n);
                if (n == 0)
                {
                    // Emptied exactly at the end of the previous read: ramp down from where the sound stopped.
                    int ramp = Math.Min(Fade, count);
                    for (int i = 0; i < ramp; i++) buffer[offset + i] = _last * (1f - (i + 1f) / ramp);
                }
                _priming = true;
                Underruns++;
                _target = Math.Min(_maxTarget, _target + GrowStep);
                _calmSince = Environment.TickCount64;
            }
            if (count > 0) _last = buffer[offset + count - 1];
            return count;
        }
    }
}
