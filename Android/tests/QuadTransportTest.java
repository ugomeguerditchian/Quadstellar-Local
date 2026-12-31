package fr.quadstellar.local;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

/** In-memory simulation. No network access, including loopback. */
public final class QuadTransportTest {
    private static final String ID = "0123456789abcdef0123456789abcdef";
    private static final String MAC = "02C0FFEE0102";
    private static final String LOCAL = "192.168.3.15";
    private static InetAddress unit, other;
    private static int assertions;

    static final class Fake implements QuadTransport.Port {
        final List<DatagramPacket> sent = new ArrayList<>();
        final Queue<DatagramPacket> replies = new ArrayDeque<>();
        int closed;

        void add(InetAddress source, byte[] bytes) {
            replies.add(new DatagramPacket(bytes.clone(), bytes.length, source, 5876));
        }
        public void send(DatagramPacket packet) {
            check(packet.getPort() == 5876);
            sent.add(packet);
        }
        public DatagramPacket receive(int timeout) throws SocketTimeoutException {
            check(timeout > 0 && timeout <= 3001);
            if (replies.isEmpty()) throw new SocketTimeoutException();
            return replies.remove();
        }
        public void close() { closed++; }
    }

    private static byte[] discoveryFixture() {
        byte[] response = new byte[110];
        response[0] = 1;
        response[2] = 100;
        System.arraycopy(QuadProtocol.hex(ID), 0, response, 7, 16);
        System.arraycopy(QuadProtocol.hex(MAC), 0, response, 27, 6);
        response[34] = 1;
        response[36] = 9;
        response[39] = 31;
        response[40] = 7;
        response[41] = 1;
        response[42] = 2;
        response[46] = 3;
        response[47] = (byte)0xe8;
        response[51] = 5;
        response[52] = 0;
        response[53] = 1;
        response[55] = 6;
        return response;
    }

    private static byte[] telemetry(int selector) {
        byte[] reply = Arrays.copyOf(discoveryFixture(), selector == 2 ? 46 : 37);
        reply[0] = 12;
        reply[34] = (byte)selector;
        if (selector == 2) {
            reply[39] = 4;
            reply[40] = (byte)0xb0;
            reply[44] = 6;
            reply[45] = 64;
        } else {
            reply[35] = 32;
            reply[36] = 1;
        }
        return reply;
    }

    private static void check(boolean test) {
        assertions++;
        if (!test) throw new AssertionError("Failed check " + assertions);
    }

    public static void main(String[] args) throws IOException {
        unit = InetAddress.getByAddress(new byte[]{(byte)192, (byte)168, 3, 15});
        other = InetAddress.getByAddress(new byte[]{(byte)192, (byte)168, 3, 16});
        Fake socket = new Fake();
        QuadTransport transport = new QuadTransport(ID, () -> socket);
        check(socket.sent.isEmpty());
        byte[] fixture = discoveryFixture();
        for (int i = 0; i < 103; i++) {
            check(transport.decodeDiscovery(unit, Arrays.copyOf(fixture, i)) == null);
        }
        check(transport.decodeDiscovery(InetAddress.getByAddress(new byte[]{(byte)203, 0, 113, 1}), fixture) == null);
        check(transport.decodeDiscovery(unit, Arrays.copyOf(fixture, 201)) == null);
        for (int index : new int[]{0, 2, 7, 40, 42, 55}) {
            byte[] bad = fixture.clone();
            bad[index] = (byte)255;
            check(transport.decodeDiscovery(unit, bad) == null);
        }
        byte[] malformed = fixture.clone();
        Arrays.fill(malformed, 27, 33, (byte)-1);
        socket.add(other, malformed);
        socket.add(unit, fixture);
        socket.add(unit, fixture);
        List<QuadTransport.Device> list = transport.discover();
        check(list.size() == 1 && socket.sent.size() == 1 && socket.closed == 1);
        DatagramPacket request = socket.sent.get(0);
        check("255.255.255.255".equals(request.getAddress().getHostAddress()));
        check(request.getLength() == 50);
        check(Arrays.equals(Arrays.copyOf(request.getData(), 27), QuadProtocol.hex(
                "017762696e640123456789abcdef0123456789abcdef000000004a")));
        check(Arrays.equals(Arrays.copyOfRange(request.getData(), 27, 50), new byte[23]));
        QuadTransport.Device d = list.get(0);
        check(d.ip.equals(LOCAL) && d.mac.equals(MAC) && d.firmware.equals("1.0.9"));
        check(d.door == 1 && d.lightOn && d.fanCount == 2 && d.lightCount == 6);
        check(d.temperatureC == 31.7 && d.intakeRpm == 1000 && d.exhaustRpm == 1280);
        check(d.freshTemperature && d.freshFans);
        byte[] shortFans = telemetry(2);
        shortFans[27] = 9;
        socket.add(unit, shortFans);
        socket.add(other, telemetry(2));
        socket.add(unit, Arrays.copyOf(telemetry(2), 45));
        socket.add(unit, telemetry(2));
        socket.add(unit, telemetry(3));
        QuadTransport.Device status = transport.refresh(d);
        check(status.freshFans && status.freshTemperature);
        check(status.temperatureC == 32.1 && status.intakeRpm == 1200 && status.exhaustRpm == 1600);
        check(socket.sent.size() == 3 && socket.closed == 2 && socket.replies.isEmpty());
        for (int i = 1; i <= 2; i++) {
            DatagramPacket p = socket.sent.get(i);
            byte[] data = p.getData();
            check(p.getAddress().equals(unit) && data.length == 50);
            check(data[0] == 12 && data[2] == 100 && data[33] == 74 && data[37] == i + 1);
            check(Arrays.equals(Arrays.copyOfRange(data, 7, 33), Arrays.copyOfRange(fixture, 7, 33)));
        }
        check(!Arrays.equals(Arrays.copyOfRange(socket.sent.get(1).getData(), 3, 7),
                Arrays.copyOfRange(socket.sent.get(2).getData(), 3, 7)));
        socket.add(unit, telemetry(2));
        QuadTransport.Device partial = transport.refresh(d);
        check(partial.freshFans && !partial.freshTemperature && partial.temperatureC == d.temperatureC);
        check(partial.intakeRpm == 1200 && partial.exhaustRpm == 1600 && socket.closed == 3);
        try {
            transport.refresh(d);
            throw new AssertionError("Expected a timeout with no readings");
        } catch (SocketTimeoutException expected) { check(socket.closed == 4); }
        byte[] command = QuadProtocol.control(ID, MAC, 1000, QuadProtocol.light(true, 0, 0x112233, 80, 50));
        int before = socket.sent.size();
        transport.send(status, command);
        check(socket.sent.size() == before + 1 && socket.closed == 5);
        check(socket.sent.get(before).getAddress().equals(unit));
        check(Arrays.equals(socket.sent.get(before).getData(), command));
        for (int index : new int[]{0, 1, 2, 7, 27, 33, 34}) {
            byte[] bad = command.clone();
            bad[index] = (byte)-1;
            try {
                transport.send(d, bad);
                throw new AssertionError("Accepted an invalid command");
            } catch (IllegalArgumentException expected) { check(socket.sent.size() == before + 1); }
        }
        try {
            new QuadTransport("1123456789abcdef0123456789abcdef", () -> socket).refresh(d);
            throw new AssertionError("Accepted a device from a different installation");
        } catch (IllegalArgumentException expected) { check(socket.sent.size() == before + 1); }
        check(transport.discover().isEmpty() && socket.closed == 6);
        System.out.println("QuadTransport OK, " + assertions + " offline checks");
    }
}
