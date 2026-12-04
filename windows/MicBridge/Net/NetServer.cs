using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Threading;

namespace MicBridge.Net;

public delegate void AudioReceivedHandler(ReadOnlySpan<byte> pcm, bool phoneMuted);

public sealed record ClientInfo(string Name, bool IsUsb, string Address);

/// <summary>Where replies to a phone go: a UDP endpoint or a TCP (USB) connection.</summary>
public interface IClientChannel
{
    bool IsUsb { get; }
    string Address { get; }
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
    private volatile bool _stopping;

    private IClientChannel? _active;
    private string _activeName = "";
    private readonly Dictionary<string, string> _names = new();
    private long _lastSeen;
    private uint _expectedSeq;
    private bool _hasSeq;
    private long _received;
    private long _lost;

    public event Action<ClientInfo>? Connected;
    public event Action? Disconnected;
    public event AudioReceivedHandler? AudioReceived;

    /// <summary>Sent to the phone in every PONG so it can show that the PC muted it.</summary>
    public bool PcMuted { get; set; }

    public long PacketsReceived => Interlocked.Read(ref _received);
    public long PacketsLost => Interlocked.Read(ref _lost);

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

        StartThread("MicBridge UDP", UdpLoop);
        StartThread("MicBridge TCP", AcceptLoop);
    }

    public void ResetStats()
    {
        Interlocked.Exchange(ref _received, 0);
        Interlocked.Exchange(ref _lost, 0);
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
                Handle(new UdpChannel(udp, ep), buf.AsSpan(0, n));
            CheckTimeout();
        }
    }

    private void AcceptLoop()
    {
        while (!_stopping)
        {
            TcpClient client;
            try
            {
                client = _tcp!.AcceptTcpClient();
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
                wasActive = ReferenceEquals(_active, ch);
                if (wasActive) _active = null;
            }
            if (wasActive) Disconnected?.Invoke();
        }
    }

    // ------------------------------------------------------------------ protocol

    private void Handle(IClientChannel ch, ReadOnlySpan<byte> p)
    {
        if (p.Length < 2 || p[0] != Protocol.Magic) return;

        switch (p[1])
        {
            case Protocol.TDiscover:
                if (!ch.IsUsb) ch.Send(Protocol.DiscoverReply(Environment.MachineName, Protocol.Port));
                break;

            case Protocol.THello:
                Activate(ch, Protocol.HelloName(p));
                ch.Send(Protocol.Welcome(Environment.MachineName));
                break;

            case Protocol.TPing:
                if (IsActiveOrClaim(ch))
                    ch.Send(Protocol.Pong(p, PcMuted ? (byte)1 : (byte)0));
                break;

            case Protocol.TAudio:
                if (p.Length <= Protocol.AudioHeader || !IsActiveOrClaim(ch)) break;
                if (!AcceptSequence(Protocol.AudioSeq(p))) break;
                AudioReceived?.Invoke(p.Slice(Protocol.AudioHeader), (p[6] & Protocol.FlagMuted) != 0);
                break;

            case Protocol.TBye:
                bool was;
                lock (_gate)
                {
                    was = Equals(_active, ch);
                    if (was) _active = null;
                }
                if (was) Disconnected?.Invoke();
                break;
        }
    }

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
            string display = string.IsNullOrWhiteSpace(name) ? "Телефон" : name;

            bool same = _active != null && Equals(_active, ch);
            _lastSeen = Environment.TickCount64;
            if (!same)
            {
                _active = ch;
                _hasSeq = false;
            }
            if (!same || display != _activeName)
            {
                _activeName = display;
                changed = new ClientInfo(display, ch.IsUsb, ch.Address);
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
    private bool AcceptSequence(uint seq)
    {
        lock (_gate)
        {
            if (_hasSeq)
            {
                int diff = unchecked((int)(seq - _expectedSeq));
                if (diff < 0 && diff > -1000) return false; // late or duplicate
                if (diff > 0 && diff < 1000) Interlocked.Add(ref _lost, diff);
            }
            _expectedSeq = seq + 1;
            _hasSeq = true;
        }
        Interlocked.Increment(ref _received);
        return true;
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
        if (timedOut) Disconnected?.Invoke();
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
        lock (_gate)
        {
            foreach (var c in _tcpClients) c.Close();
            _tcpClients.Clear();
        }
        _udp = null;
    }
}
