using System;
using System.Net;
using System.Net.Sockets;
using System.Threading;
using System.Threading.Tasks;

namespace Quadstellar;

/// <summary>Boîtier factice pour les tests d'intégration. Aucune socket ni journal.</summary>
internal sealed class FakePort : Controller.IPort
{
    public static volatile bool Fail;
    public static int Frames;
    public static int Commands;
    private UdpReceiveResult? _response;
    private bool _disposed;

    public FakePort() { }

    public ValueTask SendAsync(byte[] data, IPEndPoint target, CancellationToken ct)
    {
        ObjectDisposedException.ThrowIf(_disposed, this);
        ct.ThrowIfCancellationRequested();
        if (target.Port != 5876 || data.Length < 35 || data[2] != 100) return ValueTask.CompletedTask;
        if (data[0] == 12 && data.Length == 50 && data[33] == 74 && data[37] is 2 or 3)
        {
            _response = null;
            if (!Fail)
            {
                byte[] reply = new byte[46];
                Array.Copy(data, reply, 33);
                reply[34] = data[37];
                if (reply[34] == 3)
                {
                    reply[35] = 31;
                    reply[36] = 4;
                }
                else
                {
                    reply[39] = 4;
                    reply[40] = 176;
                    reply[44] = 6;
                    reply[45] = 64;
                }
                _response = new UdpReceiveResult(reply, target);
            }
        }
        else if (data[0] == 2 && data[34] == 1 && data[33] == data.Length - 33 &&
                 data.Length is 48 or 98)
        {
            Interlocked.Increment(ref Commands);
            if (data.Length == 98 && data[37] == 6) Interlocked.Increment(ref Frames);
        }
        return ValueTask.CompletedTask;
    }

    public async ValueTask<UdpReceiveResult> ReceiveAsync(CancellationToken ct)
    {
        ObjectDisposedException.ThrowIf(_disposed, this);
        ct.ThrowIfCancellationRequested();
        var response = _response;
        _response = null;
        if (!Fail && response.HasValue) return response.Value;
        await Task.Delay(Timeout.Infinite, ct).ConfigureAwait(false);
        throw new OperationCanceledException(ct);
    }

    public void Dispose()
    {
        _disposed = true;
        _response = null;
    }
}
