using System;
using System.Buffers.Binary;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Threading;
using System.Threading.Tasks;

namespace Quadstellar;

/// <summary>Éclairage d'un seul boîtier choisi sur le téléphone. Appels séquentiels.</summary>
internal sealed class Controller : IDisposable
{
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
            throw new ArgumentException("Deux adresses locales distinctes sont nécessaires.");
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
        throw new ArgumentException("Adresse IPv4 privée attendue.");
    }

    private static byte[] Identifier(string value, int size)
    {
        if (value is not null && value.Length == size * 2 && Array.TrueForAll(value.ToCharArray(), char.IsAsciiHexDigit))
        {
            byte[] bytes = Convert.FromHexString(value);
            if (!Array.TrueForAll(bytes, b => b == 0) && !Array.TrueForAll(bytes, b => b == 255))
                return bytes;
        }
        throw new ArgumentException("Identifiant de jumelage incorrect.");
    }

    private byte[] Packet(byte type, int length)
    {
        byte[] packet = new byte[length];
        packet[0] = type;
        packet[2] = 100;
        // Compteur de la V1.3, résolution de 16 ms. Deux envois rapprochés restent distincts.
        _lastTick = Math.Max(_lastTick + 1, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() >> 4);
        BinaryPrimitives.WriteUInt32LittleEndian(packet.AsSpan(3), unchecked((uint)_lastTick));
        _installation.CopyTo(packet, 7);
        _mac.CopyTo(packet, 27);
        return packet;
    }

    internal async Task<bool> VerifyAsync(CancellationToken ct)
    {
        ObjectDisposedException.ThrowIf(_disposed, this);
        // Un port éphémère neuf évite de relire une ancienne mesure de la même session.
        _verified?.Dispose();
        _verified = null;
        ct.ThrowIfCancellationRequested();
        var port = _open(_local);
        try
        {
            // Température, puis vitesse des ventilateurs seulement en l'absence de réponse valide.
            if (!await CheckTelemetryAsync(port, 3, ct).ConfigureAwait(false) &&
                !await CheckTelemetryAsync(port, 2, ct).ConfigureAwait(false)) return false;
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

    private async Task<bool> CheckTelemetryAsync(IPort port, byte subject, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        using var limit = CancellationTokenSource.CreateLinkedTokenSource(ct);
        limit.CancelAfter(TimeSpan.FromSeconds(1));
        try
        {
            byte[] query = Packet(12, 50);
            query[33] = 74;
            query[37] = subject;
            await port.SendAsync(query, _target, limit.Token).ConfigureAwait(false);
            while (true)
            {
                limit.Token.ThrowIfCancellationRequested();
                var response = await port.ReceiveAsync(limit.Token).ConfigureAwait(false);
                byte[] p = response.Buffer;
                if (!response.RemoteEndPoint.Address.Equals(_target.Address) ||
                    p.Length is < 37 or > 200 || p[0] != 12 || p[2] != 100 ||
                    p[34] != subject || (subject == 3 ? p[36] > 9 : p.Length < 41) ||
                    !p.AsSpan(7, 16).SequenceEqual(_installation) ||
                    !p.AsSpan(27, 6).SequenceEqual(_mac)) continue;
                limit.Token.ThrowIfCancellationRequested();
                return true;
            }
        }
        catch (OperationCanceledException) when (!ct.IsCancellationRequested)
        {
            return false;
        }
        catch (SocketException e) when (e.SocketErrorCode is SocketError.ConnectionReset or
                                       SocketError.ConnectionRefused or SocketError.TimedOut)
        {
            ct.ThrowIfCancellationRequested();
            return false;
        }
    }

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
        // À l'extinction, l'écran Android quitte la carte mère et le direct en mode fixe.
        if (!on && !zones && (mode == 20 || mode is >= 100 and <= 111)) mode = 0;
        bool common = mode is 0 or 1 or 4 or 5 or 6 or 9 or 10 or 18;
        if (!common && !(zones ? mode == 19 : mode is 3 or 16 or 20 or 21 or 22))
            throw new ArgumentException("Mode lumineux incompatible.");
        if (zones && on) RequireZones(colors);
        if (mode == 20)
        {
            await SendAsync(Light(true, 20, [rgb], brightness, speed, false), ct).ConfigureAwait(false);
            return;
        }

        int powerMode = mode == 19 || (!on && zones) ? 0 : mode;
        byte[] power = Light(on, powerMode, [rgb], brightness, speed, true);
        // Copier les couleurs dans la trame avant la première attente asynchrone.
        byte[]? settings = on ? Light(true, mode, zones ? colors : [rgb], brightness, speed, false) : null;
        await SendAsync(power, ct).ConfigureAwait(false);
        if (settings is null) return;
        await Task.Delay(100, ct).ConfigureAwait(false);
        await SendAsync(settings, ct).ConfigureAwait(false);
    }

    private static void RequireZones(int[] colors)
    {
        if (colors is not { Length: 6 }) throw new ArgumentException("Six couleurs sont nécessaires.");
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
            // Le canal alpha Android est ignoré. La V1.3 tronque les composantes atténuées.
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
        var port = _verified ?? throw new InvalidOperationException("Vérifiez la connexion au boîtier.");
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

    // Transport substituable pour les tests entièrement en mémoire.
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
                throw new IOException("Envoi UDP incomplet.");
        }
        public ValueTask<UdpReceiveResult> ReceiveAsync(CancellationToken ct) => _udp.ReceiveAsync(ct);
        public void Dispose() => _udp.Dispose();
    }
}
