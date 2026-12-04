"""
Fake phone for testing the Windows app without a phone.

Finds MicBridge on the network (or uses the IP you pass), connects like the
Android app does and streams a test tone for a few seconds.

    python fake_phone.py               # auto-discovery
    python fake_phone.py 192.168.1.20  # specific PC
    python fake_phone.py 127.0.0.1 10  # this PC, 10 seconds

It speaks the old, unpaired protocol: first switch off «Пускати лише сполучені телефони»
in MicBridge (card «Сполучення»), and switch it back on afterwards.

You should see "Fake phone" connect in MicBridge and hear a beeping tone in
"CABLE Output" (or on your speakers with "Слухати себе" on).
"""
import math
import socket
import struct
import sys
import time

MAGIC = 0xA7
PORT = 47820
RATE = 48000
FRAME = 480  # 10 ms


def discover(timeout=3.0):
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
    s.settimeout(0.3)
    end = time.time() + timeout
    while time.time() < end:
        s.sendto(bytes([MAGIC, 1, 1]), ("255.255.255.255", PORT))
        try:
            data, addr = s.recvfrom(512)
            if len(data) >= 5 and data[0] == MAGIC and data[1] == 2:
                print(f"Found {data[5:].decode(errors='replace')} at {addr[0]}")
                return addr[0]
        except socket.timeout:
            pass
    return None


def main():
    host = sys.argv[1] if len(sys.argv) > 1 and sys.argv[1] else discover()
    seconds = float(sys.argv[2]) if len(sys.argv) > 2 else 6
    if not host:
        print("MicBridge not found. Is it running? Is the firewall rule added? Try passing the PC's IP.")
        return

    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.settimeout(0.001)
    target = (host, PORT)
    s.sendto(bytes([MAGIC, 3, 1]) + struct.pack(">IB", RATE, 1) + "Fake phone".encode(), target)

    phase = 0.0
    start = time.perf_counter()
    next_frame = start
    seq = 0
    last_ping = -1.0
    while time.perf_counter() - start < seconds:
        # 440 Hz beeps: 300 ms on, 200 ms off
        t = time.perf_counter() - start
        on = (t % 0.5) < 0.3
        samples = []
        for _ in range(FRAME):
            samples.append(int(math.sin(phase) * 9000) if on else 0)
            phase += 2 * math.pi * 440 / RATE
        packet = bytes([MAGIC, 5]) + struct.pack(">IB", seq & 0xFFFFFFFF, 0) + struct.pack("<%dh" % FRAME, *samples)
        s.sendto(packet, target)
        seq += 1

        if t - last_ping >= 1:
            last_ping = t
            s.sendto(bytes([MAGIC, 6]) + struct.pack(">q", time.perf_counter_ns()), target)
        try:
            data, _ = s.recvfrom(512)
            if data[:2] == bytes([MAGIC, 4]):
                print("Connected to", data[3:].decode(errors="replace"))
            elif data[:2] == bytes([MAGIC, 7]):
                rtt = (time.perf_counter_ns() - struct.unpack(">q", data[2:10])[0]) / 1e6
                print(f"Ping {rtt:.1f} ms")
        except (socket.timeout, ConnectionResetError, BlockingIOError):
            pass

        next_frame += FRAME / RATE
        delay = next_frame - time.perf_counter()
        if delay > 0:
            time.sleep(delay)

    s.sendto(bytes([MAGIC, 8]), target)
    print("Done")


if __name__ == "__main__":
    main()
