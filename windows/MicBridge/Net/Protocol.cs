using System;
using System.Buffers.Binary;
using System.Text;

namespace MicBridge.Net;

/// <summary>
/// Wire protocol shared with the Android app (android/.../net/Protocol.kt).
/// Every packet starts with [Magic, type]. Header fields are big-endian,
/// PCM is signed 16-bit little-endian, 48 kHz mono, 10 ms per packet.
/// UDP: one packet per datagram. TCP (USB via adb reverse): [u16 length][packet].
/// </summary>
public static class Protocol
{
    public const byte Magic = 0xA7;
    public const byte Version = 2;
    public const int Port = 47820;
    public const int SampleRate = 48000;
    public const int AudioHeader = 7;
    public const byte FlagMuted = 1;
    /// <summary>Audio flag: a call is ringing or going on on the phone; the frames are silence.</summary>
    public const byte FlagCall = 2;

    public const byte TDiscover = 1;
    public const byte TDiscoverReply = 2;
    public const byte THello = 3;
    public const byte TWelcome = 4;
    public const byte TAudio = 5;
    public const byte TPing = 6;
    public const byte TPong = 7;
    public const byte TBye = 8;
    public const byte TMute = 9;

    // pairing / session (cleartext); everything else travels inside TSecure — see SecureSession
    public const byte THello2 = 10;
    public const byte TWelcome2 = 11;
    public const byte TAuth = 12;
    public const byte TReject = 13;
    public const byte TSecure = 14;
    public const byte TPairRequest = 15;

    /// <summary>A shared setting inside SECURE: [key length][key][value], e.g. theme = glass.</summary>
    public const byte TPref = 16;

    /// <summary>
    /// Audio with a backup of the previous frame, so the PC can rebuild one lost packet:
    /// [magic][17][seq u32][flags][backup length u16 LE][backup: μ-law, half rate][PCM16 LE].
    /// The phone sends it only after the PC says it understands it (PcFlagRedundancy in PONG).
    /// </summary>
    public const byte TAudioRed = 17;

    /// <summary>PONG flag: this PC can rebuild lost packets from TAudioRed.</summary>
    public const byte PcFlagRedundancy = 2;

    /// <summary>
    /// Opus over Wi‑Fi (3.0): [magic][18][seq u32][flags][backup length u16 LE][previous frame][this frame],
    /// both Opus, 10 ms. About a sixth of the PCM traffic; a single lost packet comes back exactly from the
    /// backup in the next one. The phone sends it only to a PC that sets PcFlagOpus; USB stays PCM.
    /// </summary>
    public const byte TAudioOpus = 18;

    /// <summary>PONG flag: this PC decodes TAudioOpus.</summary>
    public const byte PcFlagOpus = 4;

    /// <summary>PONG flag (4.0): this PC removes noise itself, so the phone switches its own suppressor off (no double suppression).</summary>
    public const byte PcFlagDenoise = 8;

    /// <summary>Samples in one 10 ms frame.</summary>
    public const int FrameSamples = 480;

    public const byte RejectNotPaired = 1;
    public const byte RejectNoSession = 2;
    public const byte RejectPairingRequired = 3;

    public const int NonceSize = 16;
    public const int ProofSize = 16;
    public const int PcIdSize = 8;

    /// <summary>[magic][type][version][u16 port][pcId 8][utf8 name] — the id lets paired phones recognise this PC.</summary>
    public static byte[] DiscoverReply(string pcName, int port, byte[] pcId)
    {
        byte[] name = Utf8(pcName, 64);
        var b = new byte[5 + PcIdSize + name.Length];
        b[0] = Magic;
        b[1] = TDiscoverReply;
        b[2] = Version;
        BinaryPrimitives.WriteUInt16BigEndian(b.AsSpan(3), (ushort)port);
        pcId.AsSpan(0, PcIdSize).CopyTo(b.AsSpan(5));
        name.CopyTo(b, 5 + PcIdSize);
        return b;
    }

    /// <summary>[magic][type][version][pcNonce 16][proof 16][utf8 PC name]</summary>
    public static byte[] Welcome2(byte[] pcNonce, byte[] proof, string pcName)
    {
        byte[] name = Utf8(pcName, 64);
        var b = new byte[3 + NonceSize + ProofSize + name.Length];
        b[0] = Magic;
        b[1] = TWelcome2;
        b[2] = Version;
        pcNonce.CopyTo(b, 3);
        proof.AsSpan(0, ProofSize).CopyTo(b.AsSpan(3 + NonceSize));
        name.CopyTo(b, 3 + NonceSize + ProofSize);
        return b;
    }

    public static byte[] Reject(byte reason) => new[] { Magic, TReject, reason };

    public static byte[] Mute(bool muted) => new[] { Magic, TMute, muted ? (byte)1 : (byte)0 };

    public static byte[] Pref(string key, string value)
    {
        byte[] k = System.Text.Encoding.UTF8.GetBytes(key);
        byte[] v = System.Text.Encoding.UTF8.GetBytes(value);
        if (k.Length > 32) Array.Resize(ref k, 32);
        if (v.Length > 64) Array.Resize(ref v, 64);
        var packet = new byte[3 + k.Length + v.Length];
        packet[0] = Magic;
        packet[1] = TPref;
        packet[2] = (byte)k.Length;
        k.CopyTo(packet, 3);
        v.CopyTo(packet, 3 + k.Length);
        return packet;
    }

    /// <summary>Key and value of a PREF packet, or null if it is malformed.</summary>
    public static (string Key, string Value)? ParsePref(ReadOnlySpan<byte> p)
    {
        if (p.Length < 3) return null;
        int kl = p[2];
        if (3 + kl > p.Length) return null;
        return (System.Text.Encoding.UTF8.GetString(p.Slice(3, kl)), System.Text.Encoding.UTF8.GetString(p.Slice(3 + kl)));
    }

    public static byte[] Welcome(string pcName)
    {
        byte[] name = Utf8(pcName, 64);
        var b = new byte[3 + name.Length];
        b[0] = Magic;
        b[1] = TWelcome;
        b[2] = Version;
        name.CopyTo(b, 3);
        return b;
    }

    /// <summary>Echoes the phone's timestamp back so it can measure the round trip.</summary>
    public static byte[] Pong(ReadOnlySpan<byte> ping, byte pcFlags)
    {
        var b = new byte[11];
        b[0] = Magic;
        b[1] = TPong;
        if (ping.Length >= 10) ping.Slice(2, 8).CopyTo(b.AsSpan(2));
        b[10] = pcFlags;
        return b;
    }

    /// <summary>HELLO2 = [magic][type][version][pcId 8][phoneNonce 16][utf8 phone name]</summary>
    public static string Hello2Name(ReadOnlySpan<byte> p) =>
        p.Length > 3 + PcIdSize + NonceSize ? Encoding.UTF8.GetString(p.Slice(3 + PcIdSize + NonceSize)).Trim() : "";

    /// <summary>HELLO (version 1, no pairing) = [magic][type][version][u32 sampleRate][u8 channels][utf8 name]</summary>
    public static string HelloName(ReadOnlySpan<byte> p) =>
        p.Length > 8 ? Encoding.UTF8.GetString(p.Slice(8)).Trim() : "";

    public static uint AudioSeq(ReadOnlySpan<byte> p) => BinaryPrimitives.ReadUInt32BigEndian(p.Slice(2, 4));

    /// <summary>
    /// Turns the backup in a TAudioRed packet (μ-law at 24 kHz) back into PCM16 at 48 kHz.
    /// It only stands in for one lost 10 ms piece, so phone-call quality is plenty.
    /// </summary>
    public static byte[] DecodeBackup(ReadOnlySpan<byte> mulaw)
    {
        int n = mulaw.Length;
        var pcm = new byte[n * 4];
        for (int i = 0; i < n; i++)
        {
            int a = MuLawToLinear(mulaw[i]);
            int b = i + 1 < n ? MuLawToLinear(mulaw[i + 1]) : a;
            BinaryPrimitives.WriteInt16LittleEndian(pcm.AsSpan(i * 4), (short)a);
            BinaryPrimitives.WriteInt16LittleEndian(pcm.AsSpan(i * 4 + 2), (short)((a + b) / 2));
        }
        return pcm;
    }

    /// <summary>G.711 μ-law to linear 16-bit.</summary>
    public static int MuLawToLinear(byte u)
    {
        int v = ~u & 0xFF;
        int sign = v & 0x80;
        int exponent = (v >> 4) & 0x07;
        int mantissa = v & 0x0F;
        int sample = (((mantissa << 3) + 0x84) << exponent) - 0x84;
        return sign != 0 ? -sample : sample;
    }

    private static byte[] Utf8(string s, int max)
    {
        byte[] b = Encoding.UTF8.GetBytes(s);
        return b.Length <= max ? b : b.AsSpan(0, max).ToArray();
    }
}
