using System;
using System.Buffers.Binary;
using System.Collections.Generic;
using System.Security.Cryptography;
using System.Text;

namespace MicBridge.Net;

/// <summary>
/// The pairing key this PC shows as a QR code (and as a 16-letter code under it).
/// 10 random bytes; the PC id is derived from it, so a new key also means a new id
/// and every phone paired with the old key is locked out.
/// </summary>
public sealed class PairingKey
{
    public const int Size = 10;

    private PairingKey(byte[] bytes)
    {
        Bytes = bytes;
        PcId = SHA256.HashData(Concat(Encoding.ASCII.GetBytes("MB-id"), bytes)).AsSpan(0, Protocol.PcIdSize).ToArray();
    }

    public byte[] Bytes { get; }
    public byte[] PcId { get; }
    public string Code => Base32.Encode(Bytes);

    /// <summary>ABCD-EFGH-IJKL-MNOP, easier to read and type.</summary>
    public string DisplayCode => string.Join("-", Chunks(Code, 4));

    public static PairingKey Generate() => new(RandomNumberGenerator.GetBytes(Size));

    public static PairingKey? FromCode(string? code)
    {
        if (string.IsNullOrWhiteSpace(code)) return null;
        var clean = new StringBuilder();
        foreach (char c in code.ToUpperInvariant())
            if (char.IsLetterOrDigit(c)) clean.Append(c);
        byte[]? bytes = Base32.Decode(clean.ToString());
        return bytes is { Length: Size } ? new PairingKey(bytes) : null;
    }

    internal static byte[] Concat(params byte[][] parts)
    {
        int len = 0;
        foreach (byte[] p in parts) len += p.Length;
        var all = new byte[len];
        int o = 0;
        foreach (byte[] p in parts)
        {
            p.CopyTo(all, o);
            o += p.Length;
        }
        return all;
    }

    private static IEnumerable<string> Chunks(string s, int size)
    {
        for (int i = 0; i < s.Length; i += size) yield return s.Substring(i, Math.Min(size, s.Length - i));
    }
}

/// <summary>
/// One phone's session (the Android side is net/SecureLink.kt):
///   phone → HELLO2(pcId, phoneNonce) → PC → WELCOME2(pcNonce, proof) → phone → AUTH(proof).
/// Both proofs are HMACs over both nonces; then every packet travels inside SECURE,
/// sealed with AES-128-GCM under a key derived for this session only.
/// </summary>
public sealed class SecureSession : IDisposable
{
    private const byte DirPhoneToPc = 1;
    private const byte DirPcToPhone = 2;

    private readonly object _lock = new();
    private readonly AesGcm _aes;
    private uint _sendSeq;
    private long _recvHighest = -1;

    public SecureSession(PairingKey key, byte[] phoneNonce, string phoneName)
    {
        PhoneNonce = phoneNonce;
        PhoneName = phoneName;
        PcNonce = RandomNumberGenerator.GetBytes(Protocol.NonceSize);
        WelcomeProof = Hmac(key, "MB-pc", PhoneNonce, PcNonce).AsSpan(0, Protocol.ProofSize).ToArray();
        ExpectedAuth = Hmac(key, "MB-phone", PcNonce, PhoneNonce).AsSpan(0, Protocol.ProofSize).ToArray();
        _aes = new AesGcm(Hmac(key, "MB-session", PhoneNonce, PcNonce).AsSpan(0, 16).ToArray(), 16);
    }

    public byte[] PhoneNonce { get; }
    public byte[] PcNonce { get; }
    public string PhoneName { get; }
    public byte[] WelcomeProof { get; }
    private byte[] ExpectedAuth { get; }
    public bool Established { get; set; }

    public bool VerifyAuth(ReadOnlySpan<byte> proof) =>
        proof.Length >= Protocol.ProofSize &&
        CryptographicOperations.FixedTimeEquals(proof.Slice(0, Protocol.ProofSize), ExpectedAuth);

    /// <summary>[magic][SECURE][u32 seq][ciphertext][16-byte tag]; the 6 header bytes are authenticated too.</summary>
    public byte[] Seal(byte[] inner)
    {
        lock (_lock)
        {
            uint seq = _sendSeq++;
            var packet = new byte[6 + inner.Length + 16];
            packet[0] = Protocol.Magic;
            packet[1] = Protocol.TSecure;
            BinaryPrimitives.WriteUInt32BigEndian(packet.AsSpan(2), seq);
            _aes.Encrypt(Nonce(DirPcToPhone, seq), inner, packet.AsSpan(6, inner.Length),
                packet.AsSpan(6 + inner.Length, 16), packet.AsSpan(0, 6));
            return packet;
        }
    }

    /// <summary>The inner packet, or null if it was forged, damaged or replayed.</summary>
    public byte[]? Open(ReadOnlySpan<byte> packet)
    {
        if (packet.Length < 6 + 16 || packet[1] != Protocol.TSecure) return null;
        uint seq = BinaryPrimitives.ReadUInt32BigEndian(packet.Slice(2, 4));
        var plain = new byte[packet.Length - 6 - 16];
        lock (_lock)
        {
            try
            {
                _aes.Decrypt(Nonce(DirPhoneToPc, seq), packet.Slice(6, plain.Length),
                    packet.Slice(6 + plain.Length, 16), plain, packet.Slice(0, 6));
            }
            catch (CryptographicException)
            {
                return null;
            }
            if (seq <= _recvHighest) return null; // replayed
            _recvHighest = seq;
        }
        return plain;
    }

    private static byte[] Nonce(byte direction, uint seq)
    {
        var n = new byte[12];
        n[0] = direction;
        BinaryPrimitives.WriteUInt32BigEndian(n.AsSpan(8), seq);
        return n;
    }

    private static byte[] Hmac(PairingKey key, string label, byte[] a, byte[] b) =>
        HMACSHA256.HashData(key.Bytes, PairingKey.Concat(Encoding.ASCII.GetBytes(label), a, b));

    public void Dispose() => _aes.Dispose();
}

/// <summary>Replies to a paired phone go through its session, sealed.</summary>
internal sealed class SecureChannel : IClientChannel
{
    public SecureChannel(IClientChannel raw, SecureSession session)
    {
        Raw = raw;
        Session = session;
    }

    public IClientChannel Raw { get; }
    public SecureSession Session { get; }
    public bool IsUsb => Raw.IsUsb;
    public string Address => Raw.Address;
    public bool IsSecure => true;

    public void Send(byte[] data) => Raw.Send(Session.Seal(data));

    public override bool Equals(object? obj) =>
        obj is SecureChannel other && Equals(other.Raw, Raw) && ReferenceEquals(other.Session, Session);

    public override int GetHashCode() => Raw.GetHashCode();
}

/// <summary>RFC 4648 base32 without padding (the same as the phone's).</summary>
public static class Base32
{
    private const string Alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    public static string Encode(byte[] data)
    {
        var sb = new StringBuilder();
        int buffer = 0, bits = 0;
        foreach (byte b in data)
        {
            buffer = (buffer << 8) | b;
            bits += 8;
            while (bits >= 5)
            {
                sb.Append(Alphabet[(buffer >> (bits - 5)) & 31]);
                bits -= 5;
            }
        }
        if (bits > 0) sb.Append(Alphabet[(buffer << (5 - bits)) & 31]);
        return sb.ToString();
    }

    public static byte[]? Decode(string text)
    {
        var output = new List<byte>();
        int buffer = 0, bits = 0;
        foreach (char c in text)
        {
            int v = Alphabet.IndexOf(c);
            if (v < 0) return null;
            buffer = (buffer << 5) | v;
            bits += 5;
            if (bits >= 8)
            {
                output.Add((byte)((buffer >> (bits - 8)) & 0xFF));
                bits -= 8;
            }
        }
        return output.ToArray();
    }
}
