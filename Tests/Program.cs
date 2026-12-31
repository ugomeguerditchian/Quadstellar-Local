using System.Buffers.Binary;
using System.Net;
using System.Net.Sockets;
using Quadstellar;

// Use the in-memory port for every controller to keep tests offline.
static class Program
{
    const string Id = "00112233445566778899aabbccddeeff", Mac = "02ABCDEF0123";
    const string Ip = "192.168.10.45", Local = "192.168.10.15";
    static int checks;
    static readonly CancellationToken None = CancellationToken.None;
    static readonly int[] Six = [0xff0000, 0xff00, 0xff, 0xffffff, 0, 0x012345];
    static byte[] Hex(string text) => Convert.FromHexString(text.Replace(" ", ""));
    static void Check(bool success)
    {
        if (!success) throw new Exception("Failed check " + (checks + 1));
        checks++;
    }

    static async Task Throws<T>(Func<Task> run) where T : Exception
    {
        try { await run(); }
        catch (T) { checks++; return; }
        throw new Exception("Missing exception " + typeof(T));
    }

    sealed class Fake : Controller.IPort
    {
        public readonly List<byte[]> Sent = [];
        public readonly Queue<UdpReceiveResult> Replies = new();
        public bool Closed;
        public bool TimeoutWhenEmpty;
        public Action<byte[]>? AfterSend;
        public void Add(byte[] data, string ip = Ip) =>
            Replies.Enqueue(new UdpReceiveResult(data, new IPEndPoint(IPAddress.Parse(ip), 5876)));
        public ValueTask SendAsync(byte[] data, IPEndPoint target, CancellationToken ct)
        {
            ct.ThrowIfCancellationRequested();
            Check(!Closed && target.Address.ToString() == Ip && target.Port == 5876);
            if (data[0] == 1)
            {
                Check(data.Length == 50 && data.AsSpan(0, 27).SequenceEqual(Hex("017762696e64" + Id + "000000004a")));
                Check(data.Skip(27).All(b => b == 0));
            }
            else
            {
                Check(data[1] == 0 && data[2] == 100);
                Check(data.AsSpan(7, 26).SequenceEqual(Hex(Id + "00000000" + Mac)));
            }
            if (Sent.Count != 0) Check(BinaryPrimitives.ReadUInt32LittleEndian(data.AsSpan(3)) !=
                                        BinaryPrimitives.ReadUInt32LittleEndian(Sent[^1].AsSpan(3)));
            Sent.Add(data);
            AfterSend?.Invoke(data);
            return ValueTask.CompletedTask;
        }
        public async ValueTask<UdpReceiveResult> ReceiveAsync(CancellationToken ct)
        {
            Check(!Closed);
            if (Replies.Count != 0) return Replies.Dequeue();
            if (TimeoutWhenEmpty) throw new SocketException((int)SocketError.TimedOut);
            await Task.Delay(-1, ct);
            throw new Exception("Expected a timeout");
        }
        public void Dispose() => Closed = true;
        public void Expect(int index, string body)
        {
            byte[] data = Sent[index];
            Check(data[0] == 2 && data.AsSpan(33).SequenceEqual(Hex(body)));
        }
    }

    static async Task DirectPairing()
    {
        var fake = new Fake { TimeoutWhenEmpty = true };
        Task<Controller.CaseInfo?> Pair(string ip = Ip, string id = Id, CancellationToken ct = default) =>
            Controller.PairAsync(id, ip, Local, ct, address => { Check(address.ToString() == Local); return fake; });
        foreach (var ip in new[]{ "0.0.0.0", "255.255.255.255", "127.0.0.1", "224.0.0.1", "203.0.113.1", Local })
            await Throws<ArgumentException>(() => Pair(ip));
        await Throws<ArgumentException>(() => Pair(id: new string('0', 32)));
        await Throws<OperationCanceledException>(() => Pair(ct: new CancellationToken(true)));
        Check(fake.Sent.Count == 0);

        // Same offsets and firmware as the Android QuadTransportTest discovery fixture.
        byte[] response = new byte[110];
        response[0] = 1;
        response[2] = 100;
        Hex(Id).CopyTo(response, 7);
        Hex(Mac).CopyTo(response, 27);
        response[34] = 1;
        response[36] = 9;
        response[39] = 31;
        response[40] = 7;
        response[42] = 2;
        response[55] = 6;
        fake.Add(response, "192.168.10.77");
        fake.Add(response[..102]);
        fake.Add(new byte[0]);
        fake.Add([..response, ..new byte[91]]);
        foreach (int i in new[]{ 0, 2, 7, 22, 40, 42, 55 })
        {
            byte[] bad = (byte[])response.Clone();
            bad[i] ^= 0x80;
            fake.Add(bad);
        }
        foreach (byte value in new byte[]{0, 255})
        {
            byte[] bad = (byte[])response.Clone();
            bad.AsSpan(27, 6).Fill(value);
            fake.Add(bad);
        }
        byte[] five = (byte[])response.Clone();
        five[55] = 5;
        fake.Add(five);
        fake.Add(response);
        Check(await Pair() == new Controller.CaseInfo(Mac, 2, "1.0.9"));
        Check(fake.Closed && fake.Sent.Count == 1 && fake.Sent[0][0] == 1 && fake.Replies.Count == 0);

        fake = new Fake { TimeoutWhenEmpty = true };
        Check(await Pair() is null && fake.Closed && fake.Sent.Count == 1);
        fake = new Fake();
        response[42] = 1;
        fake.Add(response[..103]);
        Check(await Pair() == new Controller.CaseInfo(Mac, 1, "1.0.9"));

        using var cancel = new CancellationTokenSource();
        fake = new Fake { AfterSend = _ => cancel.Cancel() };
        await Throws<OperationCanceledException>(() => Pair(ct: cancel.Token));
        Check(fake.Closed && fake.Sent.Count == 1);
    }

    static async Task DesktopControls()
    {
        var fake = new Fake { TimeoutWhenEmpty = true };
        using var c = new Controller(Id, Mac, Ip, Local, _ => fake);
        await Throws<InvalidOperationException>(() => c.ReadAsync(None));
        await Throws<InvalidOperationException>(() => c.VentsAsync(true, None));
        await Throws<InvalidOperationException>(() => c.FanAsync(0, 1, 100, None));
        Check(fake.Sent.Count == 0);
        byte[] temp = Hex("0c006401020304" + Id + "00000000" + Mac + "00032001");
        byte[] fans = Hex("0c006401020304" + Id + "00000000" + Mac + "00020000000004b00000000640");
        fake.Add(temp);
        Check(await c.VerifyAsync(None));
        fake.Add(temp);
        fake.Add(fans, "192.168.10.77");
        fake.Add(fans[..40]);
        fake.Add(fans);
        fake.Add(temp);
        Check(await c.ReadAsync(None) == new Controller.Readings(32.1, 1200, 1600));
        Check(fake.Sent[1][37] == 2 && fake.Sent[2][37] == 3 && fake.Replies.Count == 0);
        fake.Add(fans[..41]);
        Check(await c.ReadAsync(None) == new Controller.Readings(null, 1200, null));
        Check(await c.ReadAsync(None) == new Controller.Readings(null, null, null));
        fake.AfterSend = p => { if (p[0] == 12 && p[37] == 3) fake.Add(temp); };
        Check(await c.ReadAsync(None) == new Controller.Readings(32.1, null, null));
        fake.AfterSend = null;
        fake.Add(fans);
        temp[35] = 254;
        temp[36] = 5;
        fake.Add(temp);
        Check(await c.ReadAsync(None) == new Controller.Readings(-1.5, 1200, 1600));

        int first = fake.Sent.Count;
        await c.FanAsync(0, 0, 100, None);
        await c.FanAsync(0, 1, 100, None);
        await c.FanAsync(1, 2, 65, None);
        await c.FanAsync(1, 3, 75, None);
        await c.FanAsync(0, 3, 30, None);
        await c.VentsAsync(true, None);
        await c.VentsAsync(false, None);
        fake.Expect(first, "08 02 01 00 01 00 64 00");
        fake.Expect(first + 1, "08 02 01 00 01 01 64 00");
        fake.Expect(first + 2, "08 02 01 01 01 02 41 00");
        fake.Expect(first + 3, "08 02 01 01 03 03 4b 00");
        fake.Expect(first + 4, "08 02 01 00 03 03 1e 00");
        fake.Expect(first + 5, "08 03 01 01 00 00 00 00");
        fake.Expect(first + 6, "08 03 01 00 00 00 00 00");
        foreach (var group in new[] {-1, 2})
            await Throws<ArgumentOutOfRangeException>(() => c.FanAsync(group, 1, 100, None));
        foreach (var profile in new[] {-1, 4})
            await Throws<ArgumentOutOfRangeException>(() => c.FanAsync(1, profile, 100, None));
        foreach (var speed in new[] {0, 29, 101})
            await Throws<ArgumentOutOfRangeException>(() => c.FanAsync(1, 3, speed, None));
        await Throws<OperationCanceledException>(() => c.ReadAsync(new CancellationToken(true)));
        await Throws<OperationCanceledException>(() => c.VentsAsync(false, new CancellationToken(true)));
        Check(fake.Sent.Count == first + 7);
    }

    static async Task Main()
    {
        await DirectPairing();
        await DesktopControls();
        var fake = new Fake();
        Controller Make(string id = Id, string mac = Mac, string ip = Ip, string local = Local) =>
            new(id, mac, ip, local, address => { Check(address.ToString() == Local); return fake; });
        foreach (var ip in new[] {"0.0.0.0","10.3","10.000.1.1","192.0.2.50","172.32.0.1",
                                 "172.15.255.255", "localhost","169.254.1.1","::1","ff02::1",
                                 "255.255.255.255", "127.0.0.1", "224.1.1.1", Local})
            await Throws<ArgumentException>(() => Make(ip: ip).VerifyAsync(None));
        await Throws<ArgumentException>(() => Make(local: "203.0.113.1").VerifyAsync(None));
        foreach (string value in new[] { "", "AB", new string('G', 32), new string('0', 32), new string('f', 32) })
            await Throws<ArgumentException>(() => Make(id: value).VerifyAsync(None));
        foreach (string value in new[] { "", "ab", "serialnumber", new string('0',12), new string('F',12) })
            await Throws<ArgumentException>(() => Make(mac: value).VerifyAsync(None));
        using var c = Make();
        await Throws<InvalidOperationException>(() => c.PowerAsync(0, 50, None));
        Check(fake.Sent.Count == 0);
        byte[] response = Hex("0c006401020304" + Id + "00000000" + Mac + "00031f04");
        fake.Add(response, "192.168.10.77");
        fake.Add(response[..36]);
        fake.Add([..response, ..new byte[200]]);
        foreach (int i in new[]{0,2,7,22,27,32,34,36})
        {
            byte[] bad = (byte[])response.Clone();
            bad[i] ^= 0x80;
            fake.Add(bad);
        }
        fake.Add(response);
        Check(await c.VerifyAsync(None));
        Check(!fake.Closed && fake.Replies.Count == 0 && fake.Sent.Count == 1);
        Check(fake.Sent[0][0] == 12 && fake.Sent[0].Length == 50 && fake.Sent[0][33] == 74 &&
              fake.Sent[0][37] == 3 && fake.Sent[0].Skip(34).Sum(i => i) == 3);
        await c.PowerAsync(0x0000ff, 2, None);
        fake.Expect(1, "0f 01 01 00 ff ff 01 01 00 00 00 05 02 64 32");
        await c.FrameAsync(Six, 100, None);
        const string zones = "06 00 2e 01 00 ff 00 00 64 64 32 01 2e 01 00 00 ff 00 64 64 32 " +
            "02 2e 01 00 00 00 ff 64 64 32 03 2e 01 00 ff ff ff 64 64 32 " +
            "04 2e 01 00 00 00 00 64 64 32 05 2e 01 00 01 23 45 64 64 32";
        fake.Expect(2, "41 01 01 00 " + zones);
        await c.ApplyAsync(true, 1, false, unchecked((int)0xfff98307), [], 50, 25, None);
        fake.Expect(3, "0f 01 01 01 ff ff 01 01 00 7c 41 03 32 64 19");
        fake.Expect(4, "0f 01 01 01 ff ff 2e 01 00 7c 41 03 32 64 19");
        var changing = Six.ToArray();
        var apply = c.ApplyAsync(true, 19, true, Six[0], changing, 100, 50, None);
        changing[0] = 0;
        await apply;
        fake.Expect(5, "0f 01 01 00 ff ff 01 01 00 ff 00 00 64 64 32");
        fake.Expect(6, "41 01 01 13 " + zones);
        await c.ApplyAsync(true, 20, false, 0x123456, Six, 75, 50, None);
        fake.Expect(7, "0f 01 01 14 00 00 00 00 00 00 00 00 00 00 00");
        foreach (int mode in new[]{0,19,20,100,111})
        {
            int before = fake.Sent.Count;
            await c.ApplyAsync(false, mode, mode == 19, 0xff0000, Six, 100, 50, None);
            fake.Expect(before, "0f 01 00 00 ff ff 01 00 00 ff 00 00 64 64 32");
            Check(fake.Sent.Count == before + 1);
        }
        foreach (int mode in new[]{0,1,3,4,5,6,9,10,16,18,21,22})
        {
            await c.ApplyAsync(false, mode, false, 0, [], 52, 33, None);
            Check(fake.Sent[^1][36] == mode && fake.Sent[^1][35] == 0);
        }
        int sent = fake.Sent.Count;
        foreach (int mode in new[]{-1,2,8,19,100,111,999})
            await Throws<ArgumentException>(() => c.ApplyAsync(true,mode,false,0,Six,100,0,None));
        foreach (int mode in new[]{3,16,20,21,22})
            await Throws<ArgumentException>(() => c.ApplyAsync(true,mode,true,0,Six,100,0,None));
        await Throws<ArgumentException>(() => c.FrameAsync([1], 100, None));
        await Throws<ArgumentException>(() => c.FrameAsync([1,2,3,4,5,6,7], 100, None));
        await Throws<ArgumentException>(() => c.ApplyAsync(true, 1, true, 0, [], 50, 50, None));
        await Throws<ArgumentOutOfRangeException>(() => c.PowerAsync(1,1,None));
        await Throws<ArgumentOutOfRangeException>(() => c.FrameAsync(Six,101,None));
        await Throws<ArgumentOutOfRangeException>(() => c.ApplyAsync(true,0,false,0,Six,99,-1,None));
        await Throws<ArgumentOutOfRangeException>(() => c.ApplyAsync(true,0,false,0,Six,99,101,None));
        await Throws<OperationCanceledException>(() => c.FrameAsync(Six, 55, new CancellationToken(true)));
        Check(fake.Sent.Count == sent);
        using var cancel = new CancellationTokenSource();
        var native = c.ApplyAsync(true, 1, false, 0, Six, 50, 50, cancel.Token);
        cancel.Cancel();
        await Throws<OperationCanceledException>(() => native);
        Check(fake.Sent.Count == sent + 1);
        var old = fake;
        fake = new Fake();
        fake.AfterSend = request =>
        {
            if (request[0] != 12 || request[37] != 2) return;
            byte[] fans = Hex("0c006401020304" + Id + "00000000" + Mac + "00020000000004b00000000640");
            fake.Add(response); // Delayed temperature response
            fake.Add(fans, "192.168.10.77");
            fake.Add(fans[..40]);
            fake.Add([..fans, ..new byte[200]]);
            foreach (int i in new[]{0,2,7,22,27,32,34})
            {
                byte[] bad = (byte[])fans.Clone();
                bad[i] ^= 0x80;
                fake.Add(bad);
            }
            fake.Add(fans);
        };
        Check(await c.VerifyAsync(None) && old.Closed && !fake.Closed);
        Check(fake.Replies.Count == 0 && fake.Sent.Count == 2);
        Check(fake.Sent[0][37] == 3 && fake.Sent[1][37] == 2 && fake.Sent[1][33] == 74 &&
              fake.Sent[1].Length == 50 && fake.Sent[1].Skip(34).Sum(i => i) == 2);
        await c.FrameAsync(Six, 100, None);
        fake.Expect(2, "41 01 01 00 " + zones);
        old = fake;
        fake = new Fake();
        Check(!await c.VerifyAsync(None) && old.Closed && fake.Closed);
        Check(fake.Sent.Count == 2 && fake.Sent[0][37] == 3 && fake.Sent[1][37] == 2);
        await Throws<InvalidOperationException>(() => c.FrameAsync(Six, 50, None));
        fake = new Fake();
        using var stop = new CancellationTokenSource();
        var verify = c.VerifyAsync(stop.Token);
        stop.Cancel();
        await Throws<OperationCanceledException>(() => verify);
        Check(fake.Closed && fake.Sent.Count == 1);
        c.Dispose();
        c.Dispose();
        await Throws<ObjectDisposedException>(() => c.VerifyAsync(None));
        await Throws<ObjectDisposedException>(() => c.FrameAsync(Six, 50, None));
        using var integration = new Controller(Id, Mac, Ip, Local, _ => new FakePort());
        FakePort.Fail = false;
        FakePort.Commands = FakePort.Frames = 0;
        Check(await integration.VerifyAsync(None));
        Check(FakePort.Commands == 0 && FakePort.Frames == 0);
        await integration.PowerAsync(Six[0], 80, None);
        await integration.FrameAsync(Six, 80, None);
        Check(FakePort.Commands == 2 && FakePort.Frames == 1);
        await integration.ApplyAsync(true, 19, true, Six[0], Six, 80, 50, None);
        await integration.ApplyAsync(true, 20, false, 1, [], 80, 50, None);
        await integration.ApplyAsync(false, 0, false, 1, [], 80, 50, None);
        Check(FakePort.Commands == 6 && FakePort.Frames == 2);
        FakePort.Fail = true;
        Check(!await integration.VerifyAsync(None));
        await Throws<InvalidOperationException>(() => integration.PowerAsync(1, 50, None));
        FakePort.Fail = false;
        Check(await integration.VerifyAsync(None));
        Check(FakePort.Commands == 6 && FakePort.Frames == 2);
        Console.WriteLine($"Controller OK, {checks} in-memory checks");
    }
}
