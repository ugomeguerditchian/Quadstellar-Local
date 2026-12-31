using System.Net;
using System.Net.Sockets;

namespace Quadstellar;

/// <summary>Exercise the real controller codec, engine and persistence without hardware.</summary>
internal static class Program
{
    static readonly Adapter Nic = new("test", "test", "192.168.9.20", IPAddress.Parse("255.255.255.0"), true);
    const string Address = "192.168.9.42";
    const string Mac = "020000000042";
    static int checks, bindings, requests;
    static bool badIdentity;
    static readonly List<byte[]> commands = new();

    static void Check(bool success, string condition)
    {
        if (!success) throw new InvalidOperationException(condition);
        checks++;
    }

    sealed class Capture : Controller.IPort
    {
        readonly FakePort port = new();
        UdpReceiveResult? binding;
        bool invalidReply;

        public ValueTask SendAsync(byte[] data, IPEndPoint target, CancellationToken ct)
        {
            ct.ThrowIfCancellationRequested();
            if (target.Address.ToString() != Address || target.Port != 5876)
                throw new InvalidOperationException("Unexpected target");
            requests++;
            if (data[0] == 1)
            {
                bindings++;
                if (!data.AsSpan(1, 5).SequenceEqual("wbind"u8)) throw new InvalidOperationException("Expected a binding request");
                byte[] p = new byte[103];
                p[0] = 1;
                p[2] = 100;
                data.AsSpan(6, 16).CopyTo(p.AsSpan(7));
                Convert.FromHexString(Mac).CopyTo(p, 27);
                p[34] = 1;
                p[35] = 2;
                p[36] = 3;
                p[42] = 1;
                p[55] = 6;
                binding = new UdpReceiveResult(p, target);
                return ValueTask.CompletedTask;
            }
            if (data[0] == 2) commands.Add(data[33..]);
            invalidReply = false;
            return port.SendAsync(data, target, ct);
        }

        public async ValueTask<UdpReceiveResult> ReceiveAsync(CancellationToken ct)
        {
            ct.ThrowIfCancellationRequested();
            if (binding is { } reply)
            {
                binding = null;
                return reply;
            }
            // Return a packet from the wrong controller, then simulate a timeout.
            if (invalidReply) throw new SocketException((int)SocketError.TimedOut);
            var sample = await port.ReceiveAsync(ct);
            if (badIdentity)
            {
                sample.Buffer[27] ^= 1;
                invalidReply = true;
            }
            return sample;
        }

        public void Dispose() => port.Dispose();
    }

    static RelayEngine Create(LocalData data)
    {
        var engine = new RelayEngine(data,
            (link, nic) => new Controller(link.Installation, link.Mac, link.Ip, nic.Ip, _ => new Capture()),
            (installation, ip, local, ct) => Controller.PairAsync(installation, ip, local, ct, _ => new Capture()));
        engine.Changed = () => { };
        engine.OnStudio = _ => { };
        engine.Approve = _ => throw new InvalidOperationException("Unexpected phone prompt");
        return engine;
    }

    static async Task Test(string dir)
    {
        FakePort.Fail = false;
        var data = new LocalData(dir);
        var prism = new Scene(106, 0x55ffbb, 65, 50);
        using (var engine = Create(data))
        {
            await engine.TickAsync();
            await engine.BindAsync(Nic);
            Check(!engine.Paired && !engine.Ready && !engine.Listening && engine.FanCount == 0, "Empty state");
            Check(!(await engine.RefreshAsync()).Ok && !(await engine.VentsAsync(true)).Ok, "Reject controls without a case");
            foreach (string ip in new[] { Nic.Ip, "192.168.9.0", "192.168.9.255", "192.168.8.42", "not-an-address" })
                Check(!(await engine.PairCaseAsync(Nic, ip)).Ok, "Reject invalid or off-subnet IP");
            Check(requests == 0, "No automatic discovery");

            badIdentity = true;
            Check(!(await engine.PairCaseAsync(Nic, Address)).Ok, "Reject wrong controller during verification");
            Check(!engine.Paired && data.Load().Phone == null && bindings == 1, "Failed verification never persists a pairing");
            string id = data.InstallationId();
            badIdentity = false;
            Check((await engine.PairCaseAsync(Nic, Address)).Ok, "Confirm direct pairing");
            Check(engine.Direct && engine.Paired && engine.Ready && !engine.Listening, "No phone listener in direct mode");
            Check(engine.Pin == "" && !engine.Inviting && !File.Exists(Path.Combine(dir, "tls.bin")), "No phone invitation or certificate");
            Check(data.Load().Phone is { Mac: Mac, TokenHash: "" } paired && paired.Installation == id, "Stable desktop ID");
            Check(engine.Firmware == "1.2.3" && engine.CaseIp == Address && engine.FanCount == 1, "Controller capabilities");
            Check(!(await engine.PairCaseAsync(Nic, Address)).Ok && bindings == 2, "No replacement binding");
            Check((await engine.RefreshAsync()).Ok && engine.Readings is { Celsius: 31.4, Intake: 1200, Exhaust: null }, "Hide missing fan group");
            Check(!(await engine.FanAsync(1, 1, 100)).Ok, "No command for a missing group");
            Check(!(await engine.FanAsync(0, 3, 29)).Ok && !(await engine.FanAsync(0, 4, 80)).Ok, "Reject invalid fan settings");
            Check(commands.Count == 0, "Read-only operations never send control commands");
            Check((await engine.SetAsync(prism)).Ok && engine.Playing && FakePort.Frames == 1, "Start Studio");
            Check((await engine.FanAsync(0, 3, 75)).Ok && commands[^1].SequenceEqual(new byte[] { 8, 2, 1, 0, 3, 3, 75, 0 }), "Set intake fan");
            Check((await engine.VentsAsync(true)).Ok && commands[^1].SequenceEqual(new byte[] { 8, 3, 1, 1, 0, 0, 0, 0 }), "Open vents");
            Check((await engine.VentsAsync(false)).Ok && commands[^1][3] == 0, "Close vents");
            var request = new Request(1, "stop", new string('A', 64), null, null, null, null, null);
            Check(!(await engine.Handle(request)).ok && !(await engine.Handle(request with { op = "pair" })).ok, "No phone commands in direct mode");
            Check(engine.Playing && engine.Current == prism && data.Load().Resume == prism, "Auxiliary commands preserve Studio");
            await Task.Delay(280);
            await engine.TickAsync();
            Check(FakePort.Frames == 2, "Playback continues without a phone");
        }

        using (var engine = Create(new LocalData(dir)))
        {
            int before = requests;
            await engine.BindAsync(Nic with { Key = "another adapter" });
            await engine.TickAsync();
            Check(requests == before && !engine.Ready, "Never reconnect on the wrong adapter");
            await engine.BindAsync(Nic, true);
            await engine.TickAsync();
            Check(engine.Direct && !engine.Listening && !engine.Inviting && engine.Ready, "Restore a direct link only");
            Check(bindings == 2 && FakePort.Frames == 3, "Resume on verified connection without sending another binding");
            int sent = commands.Count;
            badIdentity = true;
            Check(!(await engine.RefreshAsync()).Ok && engine.Readings == null, "Clear stale readings after a mismatch");
            Check(!(await engine.FanAsync(0, 1, 100)).Ok && !(await engine.VentsAsync(true)).Ok, "Refuse control without verified telemetry");
            Check(commands.Count == sent && !engine.Ready && engine.Playing, "Control failure leaves the scene saved and inactive");
            string id = data.InstallationId();
            await engine.ForgetAsync();
            Check(data.Load().Phone == null && data.Load().Resume == null && data.InstallationId() == id, "Forget locally without resetting the controller");
            Check(bindings == 2 && commands.Count == sent, "No automatic retry of pairing or control actions");
        }
    }

    static async Task Main()
    {
        var folder = Directory.CreateTempSubdirectory("QuadstellarEngineTests-");
        try { await Test(folder.FullName); }
        finally { folder.Delete(true); }
        Console.WriteLine($"Engine OK, {checks} offline checks");
    }
}
