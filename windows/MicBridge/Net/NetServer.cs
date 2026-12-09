using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Threading;

namespace MicBridge.Net;

/// <summary>PCM16 audio and the phone's audio flags (Protocol.FlagMuted, Protocol.FlagCall).</summary>
public delegate void AudioReceivedHandler(ReadOnlySpan<byte> pcm, byte flags);

public sealed record ClientInfo(string Name, bool IsUsb, string Address, bool Secure);

/// <summary>Where replies to a phone go: a UDP endpoint or a TCP (USB) connection.</summary>
public interface IClientChannel
{
    bool IsUsb { get; }
    string Address { get; }
    bool IsSecure => false;
    void Send(byte[] data);
}

internal sealed record UdpChannel(Socket Socket, IPEndPoint Endpoint) : IClientChannel
{
    public bool IsUsb => false;
    public string Address => Endpoint.Address.ToString();

    public void Send(byte[] data)
    {
        try { Socket.SendTo(data, Endpoint); }
        catch (Exception) { /* phone went away; the timeout handles it */ }
    }
}

internal sealed class TcpChannel : IClientChannel
{
    private readonly TcpClient _client;
    private readonly object _writeLock = new();

    public TcpChannel(TcpClient client) => _client = client;

    public bool IsUsb => true;
    public string Address => "USB";

    public void Send(byte[] data)
    {
        lock (_writeLock)
        {
            try
            {
                var frame = new byte[data.Length + 2];
                frame[0] = (byte)(data.Length >> 8);
                frame[1] = (byte)data.Length;
                data.CopyTo(frame, 2);
                _client.GetStream().Write(frame, 0, frame.Length);
            }
            catch (Exception) { /* connection closed */ }
        }
    }

    public void Close()
    {
        try { _client.Close(); } catch (Exception) { }
    }
}

/// <summary>
/// Listens for phones on UDP (Wi‑Fi, any interface) and TCP (USB, localhost only).
/// One phone is active at a time; a new HELLO takes over.
/// </summary>
public sealed class NetServer : IDisposable
{
    private const int TimeoutMs = 3000;
    private const int SIO_UDP_CONNRESET = -1744830452;

    private readonly object _gate = new();
    private readonly List<TcpChannel> _tcpClients = new();
    private Socket? _udp;
    private TcpListener? _tcp;
    private TcpListener? _tcp6;
    private volatile bool _stopping;

    private readonly Dictionary<IClientChannel, SecureSession> _sessions = new();
    private long _lastRejectAt;
    private long _lastPairRequestAt;
    private PairingKey _key = PairingKey.Generate();
    private IClientChannel? _active;
    private string _activeName = "";
    private readonly Dictionary<string, string> _names = new();
    private long _lastSeen;
    private uint _expectedSeq;
    private bool _hasSeq;
    private long _received;
    private long _lost;
    private long _recovered;
    private readonly object _opusGate = new();
    private readonly OpusReceiver _opus = new();
    private volatile bool _opusFresh; // a new phone: its first Opus frame starts a clean decoder

    public event Action<ClientInfo>? Connected;
    /// <summary>The phone left; true when it vanished (timeout, cable pulled) rather than said goodbye.</summary>
    public event Action<bool>? Disconnected;
    public event AudioReceivedHandler? AudioReceived;

    /// <summary>Battery of the active phone: 0–100 % (255 = unknown) and whether it is charging.</summary>
    public event Action<int, bool>? BatteryReceived;

    /// <summary>The phone muted or unmuted itself (the mute switch is shared by both sides).</summary>
    public event Action<bool>? MuteReceived;

    /// <summary>A shared setting from the phone (theme, later language).</summary>
    public event Action<string, string>? PrefReceived;

    /// <summary>
    /// A phone wants to pair (it tapped "Сполучити") or knocked with an old key.
    /// The bool is true for the old-key case.
    /// </summary>
    public event Action<string, bool>? PairingRequested;

    /// <summary>When true (default), only phones that scanned this PC's QR code may connect.</summary>
    public bool RequirePairing { get; set; } = true;

    public PairingKey Key
    {
        get { lock (_gate) return _key; }
    }

    /// <summary>New key: every phone has to scan the QR code again; whoever is connected now is dropped.</summary>
    public void SetKey(PairingKey key)
    {
        bool wasActive;
        lock (_gate)
        {
            _key = key;
            foreach (SecureSession session in _sessions.Values) session.Dispose();
            _sessions.Clear();
            wasActive = _active != null;
            _active = null;
        }
        if (wasActive) Disconnected?.Invoke(false);
    }

    /// <summary>Tells the active phone that the shared mute switch changed here (sent twice, it is tiny).</summary>
    public void SendMute(bool muted)
    {
        IClientChannel? active;
        lock (_gate) active = _active;
        if (active == null) return;
        byte[] packet = Protocol.Mute(muted);
        active.Send(packet);
        active.Send(packet);
    }

    /// <summary>Sends a shared setting (e.g. theme) to the connected phone; twice, as UDP may lose one.</summary>
    public bool SendPref(string key, string value)
    {
        IClientChannel? active;
        lock (_gate) active = _active;
        if (active == null || !active.IsSecure) return false;
        byte[] packet = Protocol.Pref(key, value);
        active.Send(packet);
        active.Send(packet);
        return true;
    }

    private string _lastPref = "";
    private long _lastPrefAt;

    /// <summary>Sent to the phone in every PONG so it can show that the PC muted it.</summary>
    public bool PcMuted { get; set; }

    /// <summary>RNNoise is on here: told to the phone in every PONG.</summary>
    public bool PcDenoises { get; set; }

    public long PacketsReceived => Interlocked.Read(ref _received);
    public long PacketsLost => Interlocked.Read(ref _lost);
    /// <summary>Lost packets rebuilt from the backup in the next one (not counted as lost).</summary>
    public long PacketsRecovered => Interlocked.Read(ref _recovered);

    public void Start()
    {
        _stopping = false;

        var udp = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp);
        try
        {
            // Without this, an ICMP "port unreachable" from a phone that closed the app
            // makes every following ReceiveFrom throw on Windows.
            udp.IOControl(SIO_UDP_CONNRESET, new byte[] { 0, 0, 0, 0 }, null);
        }
        catch (Exception) { }
        udp.ReceiveTimeout = 250;
        udp.ReceiveBufferSize = 1 << 20;
        udp.Bind(new IPEndPoint(IPAddress.Any, Protocol.Port));
        _udp = udp;

        var tcp = new TcpListener(IPAddress.Loopback, Protocol.Port);
        tcp.Start();
        _tcp = tcp;
        // adb usually forwards to 127.0.0.1, but some setups resolve "localhost" to ::1 first.
        try
        {
            var tcp6 = new TcpListener(IPAddress.IPv6Loopback, Protocol.Port);
            tcp6.Start();
            _tcp6 = tcp6;
        }
        catch (Exception)
        {
            _tcp6 = null; // IPv6 switched off: IPv4 is enough
        }

        StartThread("MicBridge UDP", UdpLoop);
        StartThread("MicBridge TCP", () => AcceptLoop(tcp));
        if (_tcp6 is TcpListener v6) StartThread("MicBridge TCP6", () => AcceptLoop(v6));
    }

    public void ResetStats()
    {
        Interlocked.Exchange(ref _received, 0);
        Interlocked.Exchange(ref _lost, 0);
        Interlocked.Exchange(ref _recovered, 0);
    }

    // ------------------------------------------------------------------ loops

    private void UdpLoop()
    {
        var buf = new byte[4096];
        while (!_stopping)
        {
            var udp = _udp;
            if (udp == null) break;
            int n;
            EndPoint remote = new IPEndPoint(IPAddress.Any, 0);
            try
            {
                n = udp.ReceiveFrom(buf, ref remote);
            }
            catch (SocketException e) when (e.SocketErrorCode == SocketError.TimedOut)
            {
                CheckTimeout();
                continue;
            }
            catch (SocketException)
            {
                if (_stopping) break;
                continue;
            }
            catch (ObjectDisposedException)
            {
                break;
            }

            if (remote is IPEndPoint ep)
            {
                try
                {
                    Handle(new UdpChannel(udp, ep), buf.AsSpan(0, n));
                }
                catch (Exception)
                {
                    // one bad packet (or a session dropped mid-way) must never stop the listener
                }
            }
            CheckTimeout();
        }
    }

    private void AcceptLoop(TcpListener listener)
    {
        while (!_stopping)
        {
            TcpClient client;
            try
            {
                client = listener.AcceptTcpClient();
            }
            catch (Exception)
            {
                if (_stopping) break;
                Thread.Sleep(100);
                continue;
            }
            client.NoDelay = true;
            StartThread("MicBridge USB client", () => TcpClientLoop(client));
        }
    }

    private void TcpClientLoop(TcpClient client)
    {
        var ch = new TcpChannel(client);
        lock (_gate) _tcpClients.Add(ch);
        var header = new byte[2];
        var buf = new byte[8192];
        try
        {
            NetworkStream s = client.GetStream();
            while (!_stopping)
            {
                s.ReadExactly(header, 0, 2);
                int len = (header[0] << 8) | header[1];
                if (len > buf.Length) break;
                s.ReadExactly(buf, 0, len);
                Handle(ch, buf.AsSpan(0, len));
            }
        }
        catch (Exception)
        {
            // EndOfStream or reset: the phone or adb closed the link
        }
        finally
        {
            ch.Close();
            bool wasActive;
            lock (_gate)
            {
                _tcpClients.Remove(ch);
                wasActive = ReferenceEquals(_active, ch) || (_active is SecureChannel sc && ReferenceEquals(sc.Raw, ch));
                if (wasActive) _active = null;
                if (_sessions.Remove(ch, out SecureSession? gone)) gone.Dispose();
            }
            if (wasActive) Disconnected?.Invoke(true); // the cable link closed without a goodbye
        }
    }

    // ------------------------------------------------------------------ protocol

    private void Handle(IClientChannel ch, ReadOnlySpan<byte> p)
    {
        if (p.Length < 2 || p[0] != Protocol.Magic) return;

        switch (p[1])
        {
            case Protocol.TDiscover:
                // Over USB too: the phone asks which PC is across the cable to pick the right key.
                ch.Send(Protocol.DiscoverReply(Environment.MachineName, Protocol.Port, Key.PcId));
                return;

            case Protocol.TPairRequest:
                if (Environment.TickCount64 - Interlocked.Read(ref _lastPairRequestAt) > 2000)
                {
                    Interlocked.Exchange(ref _lastPairRequestAt, Environment.TickCount64);
                    PairingRequested?.Invoke(Utf8(p.Slice(2)), false);
                }
                return;

            case Protocol.THello2:
                HandleHello2(ch, p);
                return;

            case Protocol.TAuth:
                HandleAuth(ch, p);
                return;

            case Protocol.TSecure:
                HandleSecure(ch, p);
                return;
        }

        // Version 1 packets (no pairing, e.g. tools/fake_phone.py): only when pairing is switched off.
        if (RequirePairing)
        {
            RejectLimited(ch, Protocol.RejectPairingRequired);
            return;
        }
        HandleInner(ch, p);
    }

    private void HandleHello2(IClientChannel ch, ReadOnlySpan<byte> p)
    {
        if (p.Length < 3 + Protocol.PcIdSize + Protocol.NonceSize) return;
        PairingKey key = Key;
        string name = Protocol.Hello2Name(p);
        if (!p.Slice(3, Protocol.PcIdSize).SequenceEqual(key.PcId))
        {
            // Paired with an older key of this PC (or with another PC): ask it to scan again.
            RejectLimited(ch, Protocol.RejectNotPaired);
            if (Environment.TickCount64 - Interlocked.Read(ref _lastPairRequestAt) > 10_000)
            {
                Interlocked.Exchange(ref _lastPairRequestAt, Environment.TickCount64);
                PairingRequested?.Invoke(name, true);
            }
            return;
        }

        var session = new SecureSession(key, p.Slice(3 + Protocol.PcIdSize, Protocol.NonceSize).ToArray(), name);
        lock (_gate)
        {
            if (_sessions.TryGetValue(ch, out SecureSession? old) && !IsActiveSession(old)) old.Dispose();
            _sessions[ch] = session;
            TrimSessions();
        }
        ch.Send(Protocol.Welcome2(session.PcNonce, session.WelcomeProof, Environment.MachineName));
    }

    private void HandleAuth(IClientChannel ch, ReadOnlySpan<byte> p)
    {
        SecureSession? session;
        lock (_gate) _sessions.TryGetValue(ch, out session);
        if (session == null || !session.VerifyAuth(p.Slice(2))) return;

        var secure = new SecureChannel(ch, session);
        // The phone repeats AUTH until it hears from us; the sealed WELCOME is that answer.
        secure.Send(Protocol.Welcome(Environment.MachineName));
        if (session.Established) return;
        session.Established = true;
        Activate(secure, session.PhoneName);
        secure.Send(Protocol.Mute(PcMuted)); // the PC's mute switch wins at the start of a session
    }

    private void HandleSecure(IClientChannel ch, ReadOnlySpan<byte> p)
    {
        SecureSession? session;
        lock (_gate) _sessions.TryGetValue(ch, out session);
        if (session == null || !session.Established)
        {
            // Unknown session (this app restarted): tell the phone to shake hands again.
            RejectLimited(ch, Protocol.RejectNoSession);
            return;
        }
        byte[]? inner = session.Open(p);
        if (inner != null) HandleInner(new SecureChannel(ch, session), inner);
    }

    private void HandleInner(IClientChannel ch, ReadOnlySpan<byte> p)
    {
        if (p.Length < 2 || p[0] != Protocol.Magic) return;

        switch (p[1])
        {
            case Protocol.THello:
                if (ch.IsSecure) break;
                Activate(ch, Protocol.HelloName(p));
                ch.Send(Protocol.Welcome(Environment.MachineName));
                break;

            case Protocol.TPing:
                if (!IsActiveOrClaim(ch)) break;
                ch.Send(Protocol.Pong(p, (byte)((PcMuted ? 1 : 0) | Protocol.PcFlagRedundancy | Protocol.PcFlagOpus | (PcDenoises ? Protocol.PcFlagDenoise : 0))));
                if (p.Length >= 12) BatteryReceived?.Invoke(p[10], p[11] != 0);
                break;

            case Protocol.TAudio:
                if (p.Length <= Protocol.AudioHeader || !IsActiveOrClaim(ch)) break;
                if (SequenceGap(Protocol.AudioSeq(p)) < 0) break;
                AudioReceived?.Invoke(p.Slice(Protocol.AudioHeader), p[6]);
                break;

            case Protocol.TAudioRed:
            {
                if (p.Length <= Protocol.AudioHeader + 2 || !IsActiveOrClaim(ch)) break;
                int backupLength = p[Protocol.AudioHeader] | (p[Protocol.AudioHeader + 1] << 8);
                int pcmStart = Protocol.AudioHeader + 2 + backupLength;
                if (pcmStart >= p.Length) break;
                int gap = SequenceGap(Protocol.AudioSeq(p));
                if (gap < 0) break;
                byte audioFlags = p[6];
                if (gap == 1 && backupLength > 0)
                {
                    // exactly the previous packet went missing: its backup rides in this one
                    Interlocked.Decrement(ref _lost);
                    Interlocked.Increment(ref _recovered);
                    AudioReceived?.Invoke(Protocol.DecodeBackup(p.Slice(Protocol.AudioHeader + 2, backupLength)), audioFlags);
                }
                AudioReceived?.Invoke(p.Slice(pcmStart), audioFlags);
                break;
            }

            case Protocol.TAudioOpus:
            {
                if (p.Length <= Protocol.AudioHeader + 2 || !IsActiveOrClaim(ch)) break;
                int backupLength = p[Protocol.AudioHeader] | (p[Protocol.AudioHeader + 1] << 8);
                int frameStart = Protocol.AudioHeader + 2 + backupLength;
                if (frameStart >= p.Length) break;
                int gap = SequenceGap(Protocol.AudioSeq(p));
                if (gap < 0) break;
                byte audioFlags = p[6];
                lock (_opusGate)
                {
                    if (_opusFresh)
                    {
                        _opusFresh = false;
                        _opus.Reset();
                    }
                    try
                    {
                        if (gap > 0)
                        {
                            bool rebuild = backupLength > 0;
                            // frames lost before the one in the backup are guessed (a few at most; after a long break just go on)
                            int guess = Math.Min(gap - (rebuild ? 1 : 0), 3);
                            for (int i = 0; i < guess; i++) AudioReceived?.Invoke(_opus.Conceal(), audioFlags);
                            if (rebuild)
                            {
                                // the previous packet went missing: it rides in this one, the very same frame
                                Interlocked.Decrement(ref _lost);
                                Interlocked.Increment(ref _recovered);
                                AudioReceived?.Invoke(_opus.Decode(p.Slice(Protocol.AudioHeader + 2, backupLength)), audioFlags);
                            }
                        }
                        AudioReceived?.Invoke(_opus.Decode(p.Slice(frameStart)), audioFlags);
                    }
                    catch (Exception)
                    {
                        _opus.Reset(); // a broken frame: the next one starts afresh
                    }
                }
                break;
            }

            case Protocol.TMute:
                if (p.Length >= 3 && IsActiveOrClaim(ch)) MuteReceived?.Invoke(p[2] != 0);
                break;

            case Protocol.TPref:
                if (!ch.IsSecure || !IsActiveOrClaim(ch)) break;
                if (Protocol.ParsePref(p) is (string key, string value))
                {
                    // the phone sends it twice: pass it on once
                    string id = key + "=" + value;
                    long now = Environment.TickCount64;
                    if (id == _lastPref && now - Interlocked.Read(ref _lastPrefAt) < 2000) break;
                    _lastPref = id;
                    Interlocked.Exchange(ref _lastPrefAt, now);
                    PrefReceived?.Invoke(key, value);
                }
                break;

            case Protocol.TBye:
                bool was;
                lock (_gate)
                {
                    was = Equals(_active, ch);
                    if (was) _active = null;
                }
                if (was) Disconnected?.Invoke(false); // the phone stopped on purpose
                break;
        }
    }

    private void RejectLimited(IClientChannel ch, byte reason)
    {
        long now = Environment.TickCount64;
        if (now - Interlocked.Read(ref _lastRejectAt) < 200) return;
        Interlocked.Exchange(ref _lastRejectAt, now);
        ch.Send(Protocol.Reject(reason));
    }

    private bool IsActiveSession(SecureSession session) =>
        _active is SecureChannel sc && ReferenceEquals(sc.Session, session);

    /// <summary>Keeps at most 32 half-open sessions (called under the lock).</summary>
    private void TrimSessions()
    {
        if (_sessions.Count <= 32) return;
        foreach (KeyValuePair<IClientChannel, SecureSession> pair in new List<KeyValuePair<IClientChannel, SecureSession>>(_sessions))
        {
            if (_sessions.Count <= 16) break;
            if (IsActiveSession(pair.Value)) continue;
            pair.Value.Dispose();
            _sessions.Remove(pair.Key);
        }
    }

    private static string Utf8(ReadOnlySpan<byte> bytes) =>
        bytes.Length == 0 ? "" : System.Text.Encoding.UTF8.GetString(bytes).Trim();

    /// <summary>
    /// Makes this phone the active one. A repeated HELLO from the active phone only refreshes it
    /// (no new session); names are remembered, so a phone that comes back after a pause or
    /// a PC-side restart keeps its name even before it says hello again.
    /// </summary>
    private void Activate(IClientChannel ch, string name)
    {
        ClientInfo? changed = null;
        lock (_gate)
        {
            string key = ch.IsUsb ? "usb" : ch.Address;
            if (!string.IsNullOrWhiteSpace(name)) _names[key] = name;
            else if (_names.TryGetValue(key, out string? known)) name = known;
            string display = string.IsNullOrWhiteSpace(name) ? Tr.T("Телефон") : name;

            bool same = _active != null && Equals(_active, ch);
            _lastSeen = Environment.TickCount64;
            if (!same)
            {
                _active = ch;
                _hasSeq = false;
                _opusFresh = true;
            }
            if (!same || display != _activeName)
            {
                _activeName = display;
                changed = new ClientInfo(display, ch.IsUsb, ch.Address, ch.IsSecure);
            }
        }
        if (changed != null) Connected?.Invoke(changed);
    }

    /// <summary>True for the active phone; a phone talking while nobody is active becomes active.</summary>
    private bool IsActiveOrClaim(IClientChannel ch)
    {
        lock (_gate)
        {
            if (_active != null && Equals(_active, ch))
            {
                _lastSeen = Environment.TickCount64;
                return true;
            }
            if (_active != null) return false;
        }
        Activate(ch, "");
        return true;
    }

    /// <summary>Counts lost packets and drops late or duplicate ones.</summary>
    /// <summary>
    /// How many audio packets are missing before this one: 0 when it is the next in order,
    /// -1 when it is late or a duplicate (dropped).
    /// </summary>
    private int SequenceGap(uint seq)
    {
        int gap = 0;
        lock (_gate)
        {
            if (_hasSeq)
            {
                int diff = unchecked((int)(seq - _expectedSeq));
                if (diff < 0 && diff > -1000) return -1; // late or duplicate
                if (diff > 0 && diff < 1000)
                {
                    Interlocked.Add(ref _lost, diff);
                    gap = diff;
                }
            }
            _expectedSeq = seq + 1;
            _hasSeq = true;
        }
        Interlocked.Increment(ref _received);
        return gap;
    }

    private void CheckTimeout()
    {
        bool timedOut = false;
        lock (_gate)
        {
            if (_active != null && Environment.TickCount64 - _lastSeen > TimeoutMs)
            {
                _active = null;
                timedOut = true;
            }
        }
        if (timedOut) Disconnected?.Invoke(true);
    }

    private static void StartThread(string name, ThreadStart body)
    {
        new Thread(body) { IsBackground = true, Name = name, Priority = ThreadPriority.AboveNormal }.Start();
    }

    public void Dispose()
    {
        _stopping = true;
        try { _udp?.Close(); } catch (Exception) { }
        try { _tcp?.Stop(); } catch (Exception) { }
        try { _tcp6?.Stop(); } catch (Exception) { }
        lock (_gate)
        {
            foreach (var c in _tcpClients) c.Close();
            _tcpClients.Clear();
        }
        _udp = null;
    }
}
