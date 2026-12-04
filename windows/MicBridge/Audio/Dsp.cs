using System;
using System.Threading;

namespace MicBridge.Audio;

/// <summary>
/// Voice processing on the PC side, per sample:
/// [RNNoise] → high-pass (removes rumble) → gain → noise gate → limiter (no clipping) → mute.
/// The gate never closes completely (−30 dB), and its threshold is kept between −70 and −30 dB:
/// a fully closed or too high gate chops words into a quiet, robotic sound.
/// Settings are plain volatile fields so the UI can change them while audio runs.
/// </summary>
public sealed class Dsp : IDisposable
{
    private const float Ceiling = 0.89f; // −1 dBFS
    public const float GateMinDb = -70f;
    public const float GateMaxDb = -30f;
    private const float GateFloor = 0.0316f; // −30 dB while closed

    private readonly Biquad _highPass;
    private readonly float _envRelease;
    private readonly float _gateAttack;
    private readonly float _gateRelease;
    private readonly int _gateHoldSamples;
    private readonly float _limiterRelease;

    private volatile float _gainDb;
    private volatile float _gateThresholdDb = -45f;
    private volatile bool _highPassEnabled = true;
    private volatile bool _gateEnabled;
    private volatile bool _muted;
    private volatile bool _gateOpen = true;
    private volatile bool _noiseSuppression;

    private Rnnoise? _rnnoise;
    private readonly float[] _rnIn = new float[Rnnoise.FrameSize];
    private readonly float[] _rnOut = new float[Rnnoise.FrameSize];

    private float _env;
    private float _gateGain = 1f;
    private int _hold;
    private float _limGain = 1f;
    private float _meterPeak;

    public Dsp(int sampleRate)
    {
        _highPass = Biquad.HighPass(sampleRate, 80, 0.707);
        _envRelease = (float)Math.Exp(-1.0 / (0.05 * sampleRate));
        _gateAttack = (float)(1 - Math.Exp(-1.0 / (0.002 * sampleRate)));
        _gateRelease = (float)(1 - Math.Exp(-1.0 / (0.08 * sampleRate)));
        _gateHoldSamples = (int)(0.15 * sampleRate);
        _limiterRelease = (float)(1 - Math.Exp(-1.0 / (0.1 * sampleRate)));
    }

    public float GainDb { get => _gainDb; set => _gainDb = Math.Clamp(value, -20f, 30f); }
    public float GateThresholdDb { get => _gateThresholdDb; set => _gateThresholdDb = Math.Clamp(value, GateMinDb, GateMaxDb); }
    public bool HighPassEnabled { get => _highPassEnabled; set => _highPassEnabled = value; }
    public bool GateEnabled { get => _gateEnabled; set => _gateEnabled = value; }
    public bool Muted { get => _muted; set => _muted = value; }
    public bool NoiseSuppression { get => _noiseSuppression; set => _noiseSuppression = value; }

    /// <summary>Set when the RNNoise library could not be loaded; suppression then stays off.</summary>
    public bool NoiseSuppressionFailed { get; private set; }

    /// <summary>True while the gate lets the voice through.</summary>
    public bool GateOpen => _gateOpen;

    /// <summary>Peak level (0..1, after gain, before gate) since the last call.</summary>
    public float TakePeak() => Interlocked.Exchange(ref _meterPeak, 0f);

    public void Process(Span<float> x)
    {
        if (_noiseSuppression) Denoise(x);

        float gain = (float)Math.Pow(10, _gainDb / 20.0);
        float threshold = (float)Math.Pow(10, _gateThresholdDb / 20.0);
        bool hp = _highPassEnabled;
        bool gate = _gateEnabled;
        bool muted = _muted;
        float peak = 0f;

        for (int i = 0; i < x.Length; i++)
        {
            float s = x[i];
            if (hp) s = _highPass.Process(s);
            s *= gain;

            float a = Math.Abs(s);
            if (a > peak) peak = a;

            if (gate)
            {
                _env = a > _env ? a : _env * _envRelease;
                bool open = _env > threshold;
                if (open) _hold = _gateHoldSamples;
                else if (_hold > 0) { _hold--; open = true; }
                float target = open ? 1f : GateFloor;
                _gateGain += (target - _gateGain) * (target > _gateGain ? _gateAttack : _gateRelease);
                s *= _gateGain;
            }
            else
            {
                _gateGain = 1f;
            }

            float level = Math.Abs(s);
            if (level * _limGain > Ceiling) _limGain = Ceiling / level;
            else _limGain += (1f - _limGain) * _limiterRelease;
            s *= _limGain;

            x[i] = muted ? 0f : s;
        }

        _gateOpen = !gate || _gateGain > 0.5f;

        while (true)
        {
            float cur = Volatile.Read(ref _meterPeak);
            if (peak <= cur) break;
            if (Interlocked.CompareExchange(ref _meterPeak, peak, cur) == cur) break;
        }
    }

    /// <summary>RNNoise works on 480-sample blocks in 16-bit scale.</summary>
    private void Denoise(Span<float> x)
    {
        if (_rnnoise == null)
        {
            _rnnoise = Rnnoise.TryCreate();
            if (_rnnoise == null)
            {
                _noiseSuppression = false;
                NoiseSuppressionFailed = true;
                return;
            }
        }
        for (int off = 0; off + Rnnoise.FrameSize <= x.Length; off += Rnnoise.FrameSize)
        {
            for (int i = 0; i < Rnnoise.FrameSize; i++) _rnIn[i] = x[off + i] * 32768f;
            _rnnoise.Process(_rnOut, _rnIn);
            for (int i = 0; i < Rnnoise.FrameSize; i++) x[off + i] = _rnOut[i] / 32768f;
        }
    }

    public void Dispose()
    {
        _rnnoise?.Dispose();
        _rnnoise = null;
    }

    private sealed class Biquad
    {
        private readonly float _b0, _b1, _b2, _a1, _a2;
        private float _z1, _z2;

        private Biquad(double b0, double b1, double b2, double a0, double a1, double a2)
        {
            _b0 = (float)(b0 / a0);
            _b1 = (float)(b1 / a0);
            _b2 = (float)(b2 / a0);
            _a1 = (float)(a1 / a0);
            _a2 = (float)(a2 / a0);
        }

        public static Biquad HighPass(int sampleRate, double freq, double q)
        {
            double w0 = 2 * Math.PI * freq / sampleRate;
            double cos = Math.Cos(w0);
            double alpha = Math.Sin(w0) / (2 * q);
            return new Biquad((1 + cos) / 2, -(1 + cos), (1 + cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
        }

        public float Process(float x)
        {
            float y = _b0 * x + _z1;
            _z1 = _b1 * x - _a1 * y + _z2;
            _z2 = _b2 * x - _a2 * y;
            return y;
        }
    }
}
