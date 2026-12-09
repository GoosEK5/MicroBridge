using System;
using System.Threading;

namespace MicBridge.Audio;

/// <summary>
/// Voice processing on the PC side, per sample:
/// [RNNoise, mixed with the untouched voice by strength] → high-pass (removes rumble) →
/// [voice closer: EQ → leveller → compressor] → gain → noise gate → limiter (no clipping) → mute.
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
    private volatile float _denoiseStrength = 0.9f;
    private volatile bool _voiceCloser = true;

    private Rnnoise? _rnnoise;
    private readonly float[] _rnIn = new float[Rnnoise.FrameSize];
    private readonly float[] _rnOut = new float[Rnnoise.FrameSize];
    private readonly float[] _rnDry = new float[Rnnoise.FrameSize]; // the input of the frame RNNoise is giving back now

    // "Голос ближче": less boom and room, more presence, an even level, softer peaks
    private readonly Biquad _boxCut, _presence, _air;
    private readonly float _rmsCoef, _levelUp, _levelDown, _compAttack, _compRelease;
    private float _ms;               // mean square, about 300 ms
    private float _levelDb;          // the leveller's gain, dB
    private float _floorDb = -60f;   // the room's own noise, followed slowly
    private readonly float _floorRise;
    private float _compEnvDb = -90f; // the compressor's envelope, dB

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

        _boxCut = Biquad.Peaking(sampleRate, 250, 0.9, -2.5);
        _presence = Biquad.Peaking(sampleRate, 3500, 0.8, 3.0);
        _air = Biquad.HighShelf(sampleRate, 9000, 1.5);
        _rmsCoef = (float)(1 - Math.Exp(-1.0 / (0.3 * sampleRate)));
        _levelUp = (float)(1 - Math.Exp(-1.0 / (2.0 * sampleRate)));   // slow to raise a quiet voice
        _levelDown = (float)(1 - Math.Exp(-1.0 / (0.5 * sampleRate))); // quicker to calm a loud one
        _floorRise = (float)(1 - Math.Exp(-1.0 / (5.0 * sampleRate)));
        _compAttack = (float)(1 - Math.Exp(-1.0 / (0.005 * sampleRate)));
        _compRelease = (float)(1 - Math.Exp(-1.0 / (0.12 * sampleRate)));
    }

    private const float LevelTargetDb = -20f;  // speech RMS the leveller aims at
    private const float LevelMaxUpDb = 12f;
    private const float LevelMaxDownDb = -6f;
    private const float VoiceFloorDb = -50f;   // quieter than this is a pause: the leveller holds still
    private const float CompThresholdDb = -22f;
    private const float CompRatio = 3f;
    private const float CompKneeDb = 6f;
    private const float CompMakeupDb = 3f;

    public float GainDb { get => _gainDb; set => _gainDb = Math.Clamp(value, -20f, 30f); }
    public float GateThresholdDb { get => _gateThresholdDb; set => _gateThresholdDb = Math.Clamp(value, GateMinDb, GateMaxDb); }
    public bool HighPassEnabled { get => _highPassEnabled; set => _highPassEnabled = value; }
    public bool GateEnabled { get => _gateEnabled; set => _gateEnabled = value; }
    public bool Muted { get => _muted; set => _muted = value; }
    public bool NoiseSuppression { get => _noiseSuppression; set => _noiseSuppression = value; }
    /// <summary>How much of RNNoise's result to use (0..1); the rest is the untouched voice, so it never sounds underwater.</summary>
    public float DenoiseStrength { get => _denoiseStrength; set => _denoiseStrength = Math.Clamp(value, 0f, 1f); }
    /// <summary>"Голос ближче": EQ, a slow leveller and a gentle compressor, so the voice sounds even and close.</summary>
    public bool VoiceCloser { get => _voiceCloser; set => _voiceCloser = value; }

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
        bool closer = _voiceCloser;
        bool gate = _gateEnabled;
        bool muted = _muted;
        float peak = 0f;

        for (int i = 0; i < x.Length; i++)
        {
            float s = x[i];
            if (hp) s = _highPass.Process(s);
            if (closer) s = Closer(s);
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

    private float Closer(float s)
    {
        s = _air.Process(_presence.Process(_boxCut.Process(s)));

        // leveller: follows the voice's loudness over ~300 ms and moves its gain slowly towards the target;
        // in pauses (near the room's own noise) it holds still, so the background is not pumped up
        _ms += (s * s - _ms) * _rmsCoef;
        float rmsDb = 10f * MathF.Log10(_ms + 1e-12f);
        _floorDb = rmsDb < _floorDb ? rmsDb : _floorDb + (rmsDb - _floorDb) * _floorRise;
        if (rmsDb > VoiceFloorDb && rmsDb > _floorDb + 10f)
        {
            float want = Math.Clamp(LevelTargetDb - rmsDb, LevelMaxDownDb, LevelMaxUpDb);
            _levelDb += (want - _levelDb) * (want > _levelDb ? _levelUp : _levelDown);
        }
        s *= MathF.Pow(10f, _levelDb / 20f);

        // compressor with a soft knee: evens out syllables, then a little make-up gain
        float inDb = 20f * MathF.Log10(MathF.Abs(s) + 1e-9f);
        _compEnvDb += (inDb - _compEnvDb) * (inDb > _compEnvDb ? _compAttack : _compRelease);
        float over = _compEnvDb - CompThresholdDb;
        float reduceDb;
        if (over <= -CompKneeDb / 2) reduceDb = 0f;
        else if (over >= CompKneeDb / 2) reduceDb = over * (1f - 1f / CompRatio);
        else
        {
            float k = over + CompKneeDb / 2;
            reduceDb = (1f - 1f / CompRatio) * k * k / (2f * CompKneeDb);
        }
        return s * MathF.Pow(10f, (CompMakeupDb - reduceDb) / 20f);
    }

    /// <summary>
    /// RNNoise works on 480-sample blocks in 16-bit scale and gives back the previous block (10 ms late),
    /// so the untouched voice mixed in for the strength is that same previous block.
    /// </summary>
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
            float wet = _denoiseStrength, dry = 1f - wet;
            for (int i = 0; i < Rnnoise.FrameSize; i++)
            {
                x[off + i] = (_rnOut[i] * wet + _rnDry[i] * dry) / 32768f;
                _rnDry[i] = _rnIn[i];
            }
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

        // RBJ cookbook
        public static Biquad Peaking(int sampleRate, double freq, double q, double gainDb)
        {
            double a = Math.Pow(10, gainDb / 40), w0 = 2 * Math.PI * freq / sampleRate;
            double cos = Math.Cos(w0), alpha = Math.Sin(w0) / (2 * q);
            return new Biquad(1 + alpha * a, -2 * cos, 1 - alpha * a, 1 + alpha / a, -2 * cos, 1 - alpha / a);
        }

        public static Biquad HighShelf(int sampleRate, double freq, double gainDb)
        {
            double a = Math.Pow(10, gainDb / 40), w0 = 2 * Math.PI * freq / sampleRate;
            double cos = Math.Cos(w0), alpha = Math.Sin(w0) / 2 * Math.Sqrt(2); // shelf slope 1
            double sq = 2 * Math.Sqrt(a) * alpha;
            return new Biquad(
                a * ((a + 1) + (a - 1) * cos + sq), -2 * a * ((a - 1) + (a + 1) * cos), a * ((a + 1) + (a - 1) * cos - sq),
                (a + 1) - (a - 1) * cos + sq, 2 * ((a - 1) - (a + 1) * cos), (a + 1) - (a - 1) * cos - sq);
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
