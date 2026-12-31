using System;
using System.Buffers.Binary;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Threading;
using System.Threading.Tasks;

namespace Quadstellar;

/// <summary>Sequential commands for one case selected on the desktop or phone.</summary>
internal sealed class Controller : IDisposable
{
    internal sealed record CaseInfo(string Mac, int FanCount, string Firmware);
    internal sealed record Readings(double? Celsius, int? Intake, int? Exhaust);

    private readonly byte[] _installation, _mac;
    private readonly IPAddress _local;
    private readonly IPEndPoint _target;
    private readonly Func<IPAddress, IPort> _open;
    private IPort? _verified;
    private bool _disposed;
    private long _lastTick;

    internal Controller(string installation, string mac, string ip, string localIp)
        : this(installation, mac, ip, localIp, address => new UdpPort(address)) { }

    internal Controller(string installation, string mac, string ip, string localIp,
                        Func<IPAddress, IPort> open)
    {
        _installation = Identifier(installation, 16);
        _mac = Identifier(mac, 6);
        _target = new IPEndPoint(PrivateAddress(ip), 5876);
        _local = PrivateAddress(localIp);
        if (_local.Equals(_target.Address))
            throw new ArgumentException("Two distinct local addresses are required.");
        _open = open;
    }

    private static IPAddress PrivateAddress(string value)
    {
        if (IPAddress.TryParse(value, out var address) &&
            address.AddressFamily == AddressFamily.InterNetwork && address.ToString() == value)
        {
            byte[] b = address.GetAddressBytes();
            if (b[0] == 10 || (b[0] == 172 && b[1] >= 16 && b[1] <= 31) ||
                (b[0] == 192 && b[1] == 168)) return address;
        }
        throw new ArgumentException("Expected a private IPv4 address.");
    }

    private static byte[] Identifier(string value, int size)
    {
        if (value is not null && value.Length == size * 2 && Array.TrueForAll(value.ToCharArray(), char.IsAsciiHexDigit))
        {
            byte[] bytes = Convert.FromHexString(value);
            if (!Array.TrueForAll(bytes, b => b == 0) && !Array.TrueForAll(bytes, b => b == 255))
                return bytes;
        }
        throw new ArgumentException("Invalid pairing identifier.");
    }

    // Only the explicit desktop pairing action may submit wbind. Never broadcast it
    // or repeat it on reconnect, verification or a regular telemetry request.
    internal static Task<CaseInfo?> PairAsync(string installation, string ip, string localIp, CancellationToken ct) =>
        PairAsync(installation, ip, localIp, ct, address => new UdpPort(address));

    internal static async Task<CaseInfo?> PairAsync(string installation, string ip, string localIp,
                                                   CancellationToken ct, Func<IPAddress, IPort> open)
    {
        ct.ThrowIfCancellationRequested();
        byte[] id = Identifier(installation, 16);
        var target = new IPEndPoint(PrivateAddress(ip), 5876);
        var local = PrivateAddress(localIp);
        if (target.Address.Equals(local))
            throw new ArgumentException("Two distinct local addresses are required.");

        byte[] request = new byte[50];
        request[0] = 1;
        "wbind"u8.CopyTo(request.AsSpan(1));
        id.CopyTo(request, 6);
        request[26] = 74;
        using var port = open(local);
        // Android requires the full six-zone response (58 + 5 × 9 bytes).
        byte[]? reply = await ExchangeAsync(port, target, request, 3, p =>
            p.Length >= 103 && p[0] == 1 && p[2] == 100 &&
            p.AsSpan(7, 16).SequenceEqual(id) && p[40] <= 9 && p[42] is 1 or 2 && p[55] == 6 &&
            p.AsSpan(27, 6).ContainsAnyExcept((byte)0) &&
            p.AsSpan(27, 6).ContainsAnyExcept((byte)255), ct)
            .ConfigureAwait(false);
        return reply is null ? null : new CaseInfo(Convert.ToHexString(reply.AsSpan(27, 6)),
            reply[42], $"{reply[34]}.{reply[35]}.{reply[36]}");
    }

    private byte[] Packet(byte type, int length)
    {
        byte[] packet = new byte[length];
        packet[0] = type;
        packet[2] = 100;
        // The V1.3 counter has 16 ms resolution. Consecutive sends still need distinct values.
        _lastTick = Math.Max(_lastTick + 1, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() >> 4);
        BinaryPrimitives.WriteUInt32LittleEndian(packet.AsSpan(3), unchecked((uint)_lastTick));
        _installation.CopyTo(packet, 7);
        _mac.CopyTo(packet, 27);
        return packet;
    }

    internal async Task<bool> VerifyAsync(CancellationToken ct)
    {
        ObjectDisposedException.ThrowIf(_disposed, this);
        // A new ephemeral port avoids receiving an old sample from this session.
        _verified?.Dispose();
        _verified = null;
        ct.ThrowIfCancellationRequested();
        var port = _open(_local);
        try
        {
            // Request fan speed only if the temperature request produced no valid response.
            if (await TelemetryAsync(port, 3, ct).ConfigureAwait(false) is null &&
                await TelemetryAsync(port, 2, ct).ConfigureAwait(false) is null) return false;
            ct.ThrowIfCancellationRequested();
            ObjectDisposedException.ThrowIf(_disposed, this);
            _verified = port;
            return true;
        }
        finally
        {
            if (_verified != port) port.Dispose();
        }
    }

    internal async Task<Readings> ReadAsync(CancellationToken ct)
    {
        ObjectDisposedException.ThrowIf(_disposed, this);
        var port = _verified ?? throw new InvalidOperationException("Check the connection to the case.");
        byte[]? fans = await TelemetryAsync(port, 2, ct).ConfigureAwait(false);
        byte[]? temp = await TelemetryAsync(port, 3, ct).ConfigureAwait(false);
        // One sensor can time out independently. Don't replace missing values with zero.
        return new Readings(
            temp is null ? null : unchecked((sbyte)temp[35]) + temp[36] / 10.0,
            fans is null ? null : BinaryPrimitives.ReadUInt16BigEndian(fans.AsSpan(39)),
            fans is { Length: >= 46 } ? BinaryPrimitives.ReadUInt16BigEndian(fans.AsSpan(44)) : null);
    }

    private Task<byte[]?> TelemetryAsync(IPort port, byte subject, CancellationToken ct)
    {
        byte[] query = Packet(12, 50);
        query[33] = 74;
        query[37] = subject;
        return ExchangeAsync(port, _target, query, 1, p =>
            p.Length >= 37 && p[0] == 12 && p[2] == 100 &&
            p[34] == subject && (subject == 3 ? p[36] <= 9 : p.Length >= 41) &&
            p.AsSpan(7, 16).SequenceEqual(_installation) && p.AsSpan(27, 6).SequenceEqual(_mac), ct);
    }

    private static async Task<byte[]?> ExchangeAsync(IPort port, IPEndPoint target, byte[] request,
                                                    int seconds, Func<byte[], bool> accept, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        using var limit = CancellationTokenSource.CreateLinkedTokenSource(ct);
        limit.CancelAfter(TimeSpan.FromSeconds(seconds));
        try
        {
            await port.SendAsync(request, target, limit.Token).ConfigureAwait(false);
            while (true)
            {
                limit.Token.ThrowIfCancellationRequested();
                var response = await port.ReceiveAsync(limit.Token).ConfigureAwait(false);
                byte[] p = response.Buffer;
                if (!response.RemoteEndPoint.Address.Equals(target.Address) || p.Length > 200 || !accept(p)) continue;
                limit.Token.ThrowIfCancellationRequested();
                return p;
            }
        }
        catch (OperationCanceledException) when (!ct.IsCancellationRequested)
        {
            return null;
        }
        catch (SocketException e) when (e.SocketErrorCode is SocketError.ConnectionReset or
                                       SocketError.ConnectionRefused or SocketError.TimedOut)
        {
            ct.ThrowIfCancellationRequested();
            return null;
        }
    }

    internal Task FanAsync(int group, int profile, int speed, CancellationToken ct)
    {
        if (group is < 0 or > 1) throw new ArgumentOutOfRangeException(nameof(group));
        if (profile is < 0 or > 3) throw new ArgumentOutOfRangeException(nameof(profile));
        if (speed is < 30 or > 100) throw new ArgumentOutOfRangeException(nameof(speed));
        return SendAsync([8, 2, 1, (byte)group, (byte)(profile == 3 ? 3 : 1), (byte)profile, (byte)speed, 0], ct);
    }

    internal Task VentsAsync(bool open, CancellationToken ct) =>
        SendAsync([8, 3, 1, (byte)(open ? 1 : 0), 0, 0, 0, 0], ct);

    internal Task PowerAsync(int rgb, int brightness, CancellationToken ct) =>
        SendAsync(Light(true, 0, [rgb], brightness, 50, true), ct);

    internal Task FrameAsync(int[] colors, int brightness, CancellationToken ct)
    {
        RequireZones(colors);
        return SendAsync(Light(true, 0, colors, brightness, 50, false), ct);
    }

    internal async Task ApplyAsync(bool on, int mode, bool zones, int rgb, int[] colors,
                                   int brightness, int speed, CancellationToken ct)
    {
        // On power off, Android switches motherboard and live modes to solid color.
        if (!on && !zones && (mode == 20 || mode is >= 100 and <= 111)) mode = 0;
        bool common = mode is 0 or 1 or 4 or 5 or 6 or 9 or 10 or 18;
        if (!common && !(zones ? mode == 19 : mode is 3 or 16 or 20 or 21 or 22))
            throw new ArgumentException("Unsupported lighting mode.");
        if (zones && on) RequireZones(colors);
        if (mode == 20)
        {
            await SendAsync(Light(true, 20, [rgb], brightness, speed, false), ct).ConfigureAwait(false);
            return;
        }

        int powerMode = mode == 19 || (!on && zones) ? 0 : mode;
        byte[] power = Light(on, powerMode, [rgb], brightness, speed, true);
        // Copy the colors into the frame before the first asynchronous wait.
        byte[]? settings = on ? Light(true, mode, zones ? colors : [rgb], brightness, speed, false) : null;
        await SendAsync(power, ct).ConfigureAwait(false);
        if (settings is null) return;
        await Task.Delay(100, ct).ConfigureAwait(false);
        await SendAsync(settings, ct).ConfigureAwait(false);
    }

    private static void RequireZones(int[] colors)
    {
        if (colors is not { Length: 6 }) throw new ArgumentException("Six colors are required.");
    }

    private static byte[] Light(bool on, int mode, int[] colors, int brightness, int speed, bool power)
    {
        if (brightness is < 2 or > 100) throw new ArgumentOutOfRangeException(nameof(brightness));
        if (speed is < 0 or > 100) throw new ArgumentOutOfRangeException(nameof(speed));
        bool global = colors.Length == 1;
        byte[] payload = new byte[5 + 10 * colors.Length];
        payload[0] = (byte)payload.Length;
        payload[1] = 1;
        payload[2] = on ? (byte)1 : (byte)0;
        payload[3] = (byte)mode;
        if (mode == 20) return payload;
        payload[4] = global ? (byte)255 : (byte)6;
        for (int i = 0; i < colors.Length; i++)
        {
            int offset = 5 + i * 10;
            payload[offset] = global ? (byte)255 : (byte)i;
            payload[offset + 1] = power ? (byte)1 : (byte)0x2e;
            payload[offset + 2] = payload[2];
            // Ignore Android alpha. V1.3 truncates scaled color components.
            for (int channel = 0; channel < 3; channel++)
            {
                int component = (colors[i] >> (16 - 8 * channel)) & 255;
                payload[offset + 4 + channel] = (byte)(component * brightness / 100);
            }
            payload[offset + 7] = (byte)brightness;
            payload[offset + 8] = 100;
            payload[offset + 9] = (byte)speed;
        }
        return payload;
    }

    private async Task SendAsync(byte[] payload, CancellationToken ct)
    {
        ObjectDisposedException.ThrowIf(_disposed, this);
        ct.ThrowIfCancellationRequested();
        var port = _verified ?? throw new InvalidOperationException("Check the connection to the case.");
        byte[] packet = Packet(2, 33 + payload.Length);
        payload.CopyTo(packet, 33);
        await port.SendAsync(packet, _target, ct).ConfigureAwait(false);
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
        _verified?.Dispose();
        _verified = null;
        Array.Clear(_installation);
        Array.Clear(_mac);
    }

    // Swappable transport for in-memory tests.
    internal interface IPort : IDisposable
    {
        ValueTask SendAsync(byte[] data, IPEndPoint target, CancellationToken ct);
        ValueTask<UdpReceiveResult> ReceiveAsync(CancellationToken ct);
    }

    private sealed class UdpPort(IPAddress address) : IPort
    {
        private readonly UdpClient _udp = new(new IPEndPoint(address, 0)) { EnableBroadcast = false };
        public async ValueTask SendAsync(byte[] data, IPEndPoint target, CancellationToken ct)
        {
            if (await _udp.SendAsync(data.AsMemory(), target, ct).ConfigureAwait(false) != data.Length)
                throw new IOException("UDP send was incomplete.");
        }
        public ValueTask<UdpReceiveResult> ReceiveAsync(CancellationToken ct) => _udp.ReceiveAsync(ct);
        public void Dispose() => _udp.Dispose();
    }
}
