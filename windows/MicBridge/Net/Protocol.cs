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
    public const byte Version = 1;
    public const int Port = 47820;
    public const int SampleRate = 48000;
    public const int AudioHeader = 7;
    public const byte FlagMuted = 1;

    public const byte TDiscover = 1;
    public const byte TDiscoverReply = 2;
    public const byte THello = 3;
    public const byte TWelcome = 4;
    public const byte TAudio = 5;
    public const byte TPing = 6;
    public const byte TPong = 7;
    public const byte TBye = 8;

    public static byte[] DiscoverReply(string pcName, int port)
    {
        byte[] name = Utf8(pcName, 64);
        var b = new byte[5 + name.Length];
        b[0] = Magic;
        b[1] = TDiscoverReply;
        b[2] = Version;
        BinaryPrimitives.WriteUInt16BigEndian(b.AsSpan(3), (ushort)port);
        name.CopyTo(b, 5);
        return b;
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

    /// <summary>HELLO = [magic][type][version][u32 sampleRate][u8 channels][utf8 name]</summary>
    public static string HelloName(ReadOnlySpan<byte> p) =>
        p.Length > 8 ? Encoding.UTF8.GetString(p.Slice(8)).Trim() : "";

    public static uint AudioSeq(ReadOnlySpan<byte> p) => BinaryPrimitives.ReadUInt32BigEndian(p.Slice(2, 4));

    private static byte[] Utf8(string s, int max)
    {
        byte[] b = Encoding.UTF8.GetBytes(s);
        return b.Length <= max ? b : b.AsSpan(0, max).ToArray();
    }
}
