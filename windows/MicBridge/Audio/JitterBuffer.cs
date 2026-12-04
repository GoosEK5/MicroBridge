using System;
using NAudio.Wave;

namespace MicBridge.Audio;

/// <summary>
/// Smooths out network jitter: the network thread writes 10 ms frames, the sound card
/// pulls whatever it needs. Keeps the delay near the target by dropping old audio when
/// it piles up, and waits to refill after running dry instead of crackling.
/// </summary>
public sealed class JitterBuffer : ISampleProvider
{
    private readonly object _lock = new();
    private readonly float[] _ring;
    private int _read;
    private int _count;
    private bool _priming = true;
    private int _target;

    public JitterBuffer(int sampleRate, int capacitySeconds = 2)
    {
        _ring = new float[sampleRate * capacitySeconds];
        WaveFormat = WaveFormat.CreateIeeeFloatWaveFormat(sampleRate, 1);
        SetTargetMs(40);
    }

    public WaveFormat WaveFormat { get; }

    public long Underruns { get; private set; }
    public long Drops { get; private set; }

    public void SetTargetMs(int ms)
    {
        lock (_lock) _target = Math.Clamp(WaveFormat.SampleRate * ms / 1000, 240, _ring.Length / 2);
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

            // Phone and PC clocks drift apart slowly; trim back to the target when the delay grows.
            int limit = _target + Math.Max(_target, 960);
            if (_count > limit)
            {
                int drop = _count - _target;
                _read = (_read + drop) % len;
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
                }
                else
                {
                    Array.Clear(buffer, offset, count);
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

            if (n < count)
            {
                Array.Clear(buffer, offset + n, count - n);
                _priming = true;
                Underruns++;
            }
            return count;
        }
    }
}
