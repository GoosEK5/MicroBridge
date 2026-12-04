using System;
using System.Buffers.Binary;
using System.Collections.Generic;
using NAudio.CoreAudioApi;
using NAudio.Wave;
using NAudio.Wave.SampleProviders;

namespace MicBridge.Audio;

public sealed record OutputDevice(string Id, string Name)
{
    /// <summary>VB-Audio's cable: what we play into "CABLE Input" shows up as the "CABLE Output" microphone.</summary>
    public bool IsVirtualCable =>
        Name.Contains("CABLE Input", StringComparison.OrdinalIgnoreCase) ||
        Name.Contains("VB-Audio Virtual Cable", StringComparison.OrdinalIgnoreCase);
}

/// <summary>
/// phone PCM → DSP → jitter buffer → (resample, channel map) → WASAPI output device.
/// The output device is normally VB-Cable's "CABLE Input"; an optional second output
/// plays the same sound on the speakers so you can hear yourself.
/// </summary>
public sealed class AudioEngine : IDisposable
{
    public const int SampleRate = 48000;

    private readonly object _pushLock = new();
    private readonly JitterBuffer _main = new(SampleRate);
    private readonly JitterBuffer _monitor = new(SampleRate);
    private float[] _frame = new float[4800];
    private WasapiOut? _out;
    private WasapiOut? _monitorOut;
    private volatile bool _monitorEnabled;

    public Dsp Dsp { get; } = new(SampleRate);
    public JitterBuffer Buffer => _main;
    public string? OutputDeviceId { get; private set; }

    /// <summary>True while the output device is open and playing.</summary>
    public bool IsOutputActive => _out != null && _out.PlaybackState == PlaybackState.Playing;
    public string? LastError { get; private set; }

    /// <summary>Raised (on an audio thread) when an output device stops unexpectedly, e.g. it was removed.</summary>
    public event Action<string>? OutputFailed;

    public static List<OutputDevice> ListOutputs()
    {
        var list = new List<OutputDevice>();
        using var enumerator = new MMDeviceEnumerator();
        foreach (MMDevice d in enumerator.EnumerateAudioEndPoints(DataFlow.Render, DeviceState.Active))
        {
            try { list.Add(new OutputDevice(d.ID, d.FriendlyName)); }
            catch (Exception) { /* device vanished while listing */ }
            finally { d.Dispose(); }
        }
        list.Sort((a, b) => string.Compare(a.Name, b.Name, StringComparison.CurrentCultureIgnoreCase));
        return list;
    }

    public void SetBufferMs(int ms)
    {
        _main.SetTargetMs(ms);
        _monitor.SetTargetMs(ms);
    }

    /// <summary>Called from network threads with raw s16le PCM.</summary>
    public void PushPcm(ReadOnlySpan<byte> pcm)
    {
        int n = pcm.Length / 2;
        lock (_pushLock)
        {
            if (_frame.Length < n) _frame = new float[n];
            for (int i = 0; i < n; i++)
                _frame[i] = BinaryPrimitives.ReadInt16LittleEndian(pcm.Slice(i * 2, 2)) / 32768f;

            Span<float> span = _frame.AsSpan(0, n);
            Dsp.Process(span);
            _main.Write(span);
            if (_monitorEnabled) _monitor.Write(span);
        }
    }

    public void ClearBuffers()
    {
        _main.Clear();
        _monitor.Clear();
    }

    /// <summary>Opens the output device (null = none). Returns false and sets LastError on failure.</summary>
    public bool SetOutputDevice(string? deviceId)
    {
        StopOutput(ref _out);
        OutputDeviceId = deviceId;
        if (deviceId == null) return true;
        try
        {
            using var enumerator = new MMDeviceEnumerator();
            MMDevice device = enumerator.GetDevice(deviceId);
            _main.Clear();
            _out = CreateOutput(device, _main);
            _out.Play();
            LastError = null;
            return true;
        }
        catch (Exception ex)
        {
            StopOutput(ref _out);
            LastError = ex.Message;
            return false;
        }
    }

    /// <summary>Plays the processed voice on the default speakers as well.</summary>
    public bool SetMonitor(bool enabled)
    {
        _monitorEnabled = false;
        StopOutput(ref _monitorOut);
        if (!enabled) return true;
        try
        {
            using var enumerator = new MMDeviceEnumerator();
            MMDevice device = enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
            if (device.ID == OutputDeviceId) return false; // would double the signal on the same device
            _monitor.Clear();
            _monitorOut = CreateOutput(device, _monitor);
            _monitorOut.Play();
            _monitorEnabled = true;
            return true;
        }
        catch (Exception ex)
        {
            StopOutput(ref _monitorOut);
            LastError = ex.Message;
            return false;
        }
    }

    private WasapiOut CreateOutput(MMDevice device, JitterBuffer source)
    {
        WaveFormat mix;
        using (AudioClient client = device.AudioClient) mix = client.MixFormat;

        ISampleProvider chain = source;
        if (mix.SampleRate != SampleRate) chain = new WdlResamplingSampleProvider(chain, mix.SampleRate);
        chain = new MonoToMultiChannelProvider(chain, mix.Channels);

        var output = new WasapiOut(device, AudioClientShareMode.Shared, true, 20);
        output.PlaybackStopped += (_, e) =>
        {
            if (e.Exception != null) OutputFailed?.Invoke(e.Exception.Message);
        };
        output.Init(chain);
        return output;
    }

    private static void StopOutput(ref WasapiOut? output)
    {
        if (output == null) return;
        try
        {
            output.Stop();
            output.Dispose();
        }
        catch (Exception) { }
        output = null;
    }

    public void Dispose()
    {
        _monitorEnabled = false;
        StopOutput(ref _monitorOut);
        StopOutput(ref _out);
        lock (_pushLock) Dsp.Dispose();
    }
}

/// <summary>Copies a mono signal to every channel of the output device.</summary>
public sealed class MonoToMultiChannelProvider : ISampleProvider
{
    private readonly ISampleProvider _source;
    private readonly int _channels;
    private float[] _buffer = Array.Empty<float>();

    public MonoToMultiChannelProvider(ISampleProvider source, int channels)
    {
        _source = source;
        _channels = Math.Max(1, channels);
        WaveFormat = WaveFormat.CreateIeeeFloatWaveFormat(source.WaveFormat.SampleRate, _channels);
    }

    public WaveFormat WaveFormat { get; }

    public int Read(float[] buffer, int offset, int count)
    {
        int frames = count / _channels;
        if (_buffer.Length < frames) _buffer = new float[frames];
        int got = _source.Read(_buffer, 0, frames);
        int o = offset;
        for (int i = 0; i < got; i++)
        {
            float s = _buffer[i];
            for (int c = 0; c < _channels; c++) buffer[o++] = s;
        }
        return got * _channels;
    }
}
