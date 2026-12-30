package fr.quadstellar.local;

import java.io.Closeable;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Échanges locaux avec le contrôleur Quadstellar de première génération.
 * Les appels sont bloquants, à effectuer sur un fil de travail.
 * Aucune tâche permanente, aucune émission à la construction.
 */
public final class QuadTransport {
    private static final int PORT = 5876;
    private static final int FANS = 2;
    private static final int TEMPERATURE = 3;
    private static final int MAX_PACKET = 200;
    private final String id;
    private final byte[] installation;
    private final PortFactory ports;

    /** Sur Android, passer le réseau Wi-Fi avec network::bindSocket. */
    public interface Binder {
        void bind(DatagramSocket socket) throws IOException;
    }

    public QuadTransport(String id) { this(id, socket -> {}); }

    public QuadTransport(String id, Binder binder) {
        this(id, () -> new UdpPort(binder));
    }

    QuadTransport(String id, PortFactory ports) {
        if (id == null || !id.matches("[0-9a-fA-F]{32}") ||
                id.matches("0{32}|[fF]{32}")) {
            throw new IllegalArgumentException("Identifiant d’installation incorrect");
        }
        this.id = id.toLowerCase(Locale.ROOT);
        this.installation = QuadProtocol.hex(this.id);
        this.ports = ports;
    }

    /** Instantané d'un contrôleur ayant répondu à cette installation. */
    public static final class Device {
        public final String mac, ip, firmware;
        public final int fanCount, lightCount, door;
        public final boolean lightOn;
        public final double temperatureC;
        public final int intakeRpm, exhaustRpm;
        public final boolean freshTemperature, freshFans;
        private final InetAddress address;
        private final String installationId;

        private Device(String id, InetAddress address, byte[] reply) {
            this.installationId = id;
            this.address = address;
            ip = address.getHostAddress();
            mac = macOf(reply);
            firmware = u8(reply[34]) + "." + u8(reply[35]) + "." + u8(reply[36]);
            temperatureC = temperature(reply, 39);
            door = u8(reply[41]);
            fanCount = u8(reply[42]);
            intakeRpm = rpm(reply, 46);
            exhaustRpm = fanCount == 2 ? rpm(reply, 51) : -1;
            lightOn = reply[53] != 0;
            lightCount = u8(reply[55]);
            freshTemperature = freshFans = true;
        }

        private Device(Device old, byte[] fans, byte[] temp) {
            installationId = old.installationId;
            address = old.address;
            ip = old.ip;
            mac = old.mac;
            firmware = old.firmware;
            door = old.door;
            fanCount = old.fanCount;
            lightCount = old.lightCount;
            lightOn = old.lightOn;
            freshTemperature = temp != null;
            freshFans = fans != null;
            temperatureC = freshTemperature ? temperature(temp, 35) : old.temperatureC;
            intakeRpm = freshFans ? rpm(fans, 39) : old.intakeRpm;
            exhaustRpm = freshFans && fanCount == 2 ? rpm(fans, 44) : old.exhaustRpm;
        }
    }

    /**
     * Une diffusion du message de découverte/association de la V1.3.
     * Appeler uniquement à la demande de l'utilisateur, sur son réseau Wi-Fi.
     */
    public List<Device> discover() throws IOException {
        byte[] request = new byte[50];
        byte[] prefix = {1, 'w', 'b', 'i', 'n', 'd'};
        System.arraycopy(prefix, 0, request, 0, prefix.length);
        System.arraycopy(installation, 0, request, prefix.length, installation.length);
        request[26] = 74;
        Map<String, Device> found = new LinkedHashMap<>();
        try (Port socket = ports.open()) {
            transmit(socket, InetAddress.getByAddress(new byte[]{-1,-1,-1,-1}), request);
            long until = deadline(3000);
            DatagramPacket packet;
            while ((packet = receive(socket, until)) != null) {
                Device device = decodeDiscovery(packet.getAddress(), packet.getData());
                if (device != null) found.put(device.mac, device);
            }
        }
        return new ArrayList<>(found.values());
    }

    /** Les deux demandes de mesure sont adressées au seul boîtier sélectionné. */
    public Device refresh(Device device) throws IOException {
        requireOwner(device);
        try (Port socket = ports.open()) {
            long now = System.currentTimeMillis();
            byte[] fans = query(socket, device, FANS, now);
            // Le compteur temporel du protocole avance par pas de 16 ms.
            byte[] temp = query(socket, device, TEMPERATURE, Math.max(System.currentTimeMillis(), now + 16));
            if (temp == null && fans == null) {
                throw new SocketTimeoutException("Le boîtier ne répond pas");
            }
            return new Device(device, fans, temp);
        }
    }

    /** Envoi unique. Le retour confirme l'envoi au système, pas l'exécution matérielle. */
    public void send(Device device, byte[] command) throws IOException {
        requireOwner(device);
        if (command == null || command.length < 35 || command.length > MAX_PACKET ||
                command[0] != 2 || command[1] != 0 || command[2] != 100 ||
                !forInstallation(command) || !device.mac.equals(macOf(command)) ||
                u8(command[33]) != command.length - 33 ||
                command[34] < 1 || command[34] > 3) {
            throw new IllegalArgumentException("Commande incompatible avec ce boîtier");
        }
        try (Port socket = ports.open()) {
            transmit(socket, device.address, command);
        }
    }

    private void requireOwner(Device device) {
        if (device == null || !id.equals(device.installationId)) {
            throw new IllegalArgumentException("Rechercher le boîtier avec cette installation");
        }
    }

    private byte[] query(Port socket, Device device, int subject, long time) throws IOException {
        byte[] request = Arrays.copyOf(QuadProtocol.header(12, id, device.mac, time), 50);
        request[33] = 74;
        request[37] = (byte)subject;
        transmit(socket, device.address, request);
        long until = deadline(1000);
        DatagramPacket packet;
        while ((packet = receive(socket, until)) != null) {
            byte[] data = packet.getData();
            if (!device.address.equals(packet.getAddress()) || data.length < 37 ||
                    data[0] != 12 || data[2] != 100 || data[34] != subject ||
                    !device.mac.equals(macOf(data))) continue;
            if (subject == FANS && data.length >= (device.fanCount == 2 ? 46 : 41)) return data;
            if (subject == TEMPERATURE && u8(data[36]) < 10) return data;
        }
        return null;
    }

    Device decodeDiscovery(InetAddress source, byte[] data) {
        if (!(source instanceof Inet4Address) ||
                !(source.isSiteLocalAddress() || source.isLinkLocalAddress()) ||
                data == null || data.length < 56 || data.length > MAX_PACKET ||
                data[0] != 1 || data[2] != 100 || !forInstallation(data)) return null;
        int fans = u8(data[42]), lights = u8(data[55]);
        // Deux groupes PWM et six zones au maximum sur le contrôleur d'origine.
        if (fans < 1 || fans > 2 || lights < 1 || lights > 6 ||
                data.length < 58 + (lights - 1) * 9 || u8(data[40]) > 9) return null;
        String mac = macOf(data);
        if (mac.equals("000000000000") || mac.equals("FFFFFFFFFFFF")) return null;
        return new Device(id, source, data);
    }

    private boolean forInstallation(byte[] data) {
        for (int i = 0; i < installation.length; i++) {
            if (data[7+i] != installation[i]) return false;
        }
        return true;
    }

    private static String macOf(byte[] data) {
        String digits = "0123456789ABCDEF";
        StringBuilder mac = new StringBuilder(12);
        for (int i = 27; i < 33; i++) {
            mac.append(digits.charAt(u8(data[i]) >>> 4)).append(digits.charAt(data[i] & 15));
        }
        return mac.toString();
    }

    private static int u8(byte b) { return b & 0xff; }
    private static int rpm(byte[] data, int pos) { return (u8(data[pos]) << 8) | u8(data[pos+1]); }
    private static double temperature(byte[] data, int pos) { return data[pos] + data[pos+1] / 10.0; }

    private static long deadline(int ms) {
        return System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms);
    }

    private static void checkInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Échange annulé");
    }

    private static void transmit(Port port, InetAddress address, byte[] message) throws IOException {
        checkInterrupted();
        port.send(new DatagramPacket(message, message.length, address, PORT));
    }

    private static DatagramPacket receive(Port port, long until) throws IOException {
        checkInterrupted();
        long remaining = until - System.nanoTime();
        if (remaining <= 0) return null;
        try {
            return port.receive(1 + (int)TimeUnit.NANOSECONDS.toMillis(remaining));
        } catch (SocketTimeoutException timeout) {
            return null;
        }
    }

    // L'interface permet de tester les échanges complets sans ouvrir de socket.
    interface PortFactory { Port open() throws IOException; }
    interface Port extends Closeable {
        void send(DatagramPacket packet) throws IOException;
        DatagramPacket receive(int timeoutMs) throws IOException;
    }

    private static final class UdpPort implements Port {
        private final DatagramSocket socket;
        UdpPort(Binder binder) throws IOException {
            socket = new DatagramSocket();
            try {
                binder.bind(socket);
                socket.setBroadcast(true);
            } catch (IOException | RuntimeException e) {
                socket.close();
                throw e;
            }
        }

        public void send(DatagramPacket packet) throws IOException { socket.send(packet); }

        public DatagramPacket receive(int timeoutMs) throws IOException {
            socket.setSoTimeout(timeoutMs);
            byte[] data = new byte[MAX_PACKET + 1];
            DatagramPacket packet = new DatagramPacket(data, data.length);
            socket.receive(packet);
            packet.setData(Arrays.copyOf(data, packet.getLength()));
            return packet;
        }

        public void close() { socket.close(); }
    }
}
