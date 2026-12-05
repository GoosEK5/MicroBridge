using System;
using System.Runtime.InteropServices;
using Concentus;

namespace MicBridge.Net;

/// <summary>
/// Decodes the phone's Opus frames (3.0, TAudioOpus). The same codec as on the phone (Concentus, a pure
/// C#/Java port of libopus), so no native opus.dll is needed. Not thread-safe: the server calls it under a lock.
/// </summary>
public sealed class OpusReceiver
{
    static OpusReceiver() => OpusCodecFactory.AttemptToUseNativeLibrary = false; // no probing for an opus.dll

    private IOpusDecoder _decoder = OpusCodecFactory.CreateDecoder(Protocol.SampleRate, 1);
    private readonly short[] _pcm = new short[5760]; // the longest Opus packet, 120 ms

    /// <summary>One frame as PCM16 LE; valid until the next call.</summary>
    public ReadOnlySpan<byte> Decode(ReadOnlySpan<byte> frame)
    {
        int n = _decoder.Decode(frame, _pcm, _pcm.Length);
        return MemoryMarshal.AsBytes(_pcm.AsSpan(0, Math.Max(0, n)));
    }

    /// <summary>A lost 10 ms frame, guessed from what came before (Opus packet loss concealment).</summary>
    public ReadOnlySpan<byte> Conceal()
    {
        int n = _decoder.Decode(ReadOnlySpan<byte>.Empty, _pcm, Protocol.FrameSamples);
        return MemoryMarshal.AsBytes(_pcm.AsSpan(0, Math.Max(0, n)));
    }

    /// <summary>A new phone or a broken stream: start from a clean decoder.</summary>
    public void Reset() => _decoder = OpusCodecFactory.CreateDecoder(Protocol.SampleRate, 1);
}
