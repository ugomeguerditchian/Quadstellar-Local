package fr.quadstellar.local;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Local codec for the original Wi-Fi Quadstellar. Performs no I/O. */
public final class QuadProtocol {
    private QuadProtocol() {}

    public static byte[] hex(String s) {
        if (s == null || s.isEmpty() || (s.length() & 1) != 0 || !s.matches("[0-9a-fA-F]+")) {
            throw new IllegalArgumentException("Invalid hexadecimal string");
        }
        byte[] bytes = new byte[s.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            int hi = Character.digit(s.charAt(2 * i), 16);
            int lo = Character.digit(s.charAt(2 * i + 1), 16);
            bytes[i] = (byte) ((hi << 4) | lo);
        }
        return bytes;
    }

    /** 33-byte header with the paired installation ID. */
    public static byte[] header(int type, String id, String mac, long millis) {
        if (id == null || id.length() != 32 || mac == null || mac.length() != 12) {
            throw new IllegalArgumentException("Invalid ID or MAC address length");
        }
        return header(type, hex(id), hex(mac), millis);
    }

    private static byte[] header(int type, byte[] id, byte[] mac, long millis) {
        if (type != 2 && type != 12) throw new IllegalArgumentException("Unknown message type");
        if (id == null || (id.length != 16 && id.length != 20) || mac == null || mac.length != 6) {
            throw new IllegalArgumentException("Invalid ID or MAC address");
        }
        if (id.length == 20 && (id[16] | id[17] | id[18] | id[19]) != 0) {
            throw new IllegalArgumentException("Invalid ID padding");
        }
        boolean empty = true;
        boolean broadcast = true;
        for (byte b : mac) {
            empty &= b == 0;
            broadcast &= b == (byte) 0xff;
        }
        if (empty || broadcast) throw new IllegalArgumentException("Select a single case");
        // The counter advances in 16 ms steps. Write its low 32 bits in little-endian order.
        return ByteBuffer.allocate(33).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) type).put((byte) 0).put((byte) 100)
                .putInt((int) (millis >>> 4)).put(id, 0, 16).putInt(0).put(mac).array();
    }

    /** Build a command for a single case without trailing padding. */
    public static byte[] control(String id, String mac, long millis, byte[] payload) {
        return pack(header(2, id, mac, millis), payload);
    }

    public static byte[] control(byte[] id, byte[] mac, long millis, byte[] payload) {
        return pack(header(2, id, mac, millis), payload);
    }

    private static byte[] pack(byte[] head, byte[] payload) {
        if (payload == null || payload.length < 2 || payload[0] != payload.length
                || !(payload[1] == 1 && (payload.length == 15 || payload.length == 65)
                || (payload[1] == 2 || payload[1] == 3) && payload.length == 8)) {
            throw new IllegalArgumentException("Invalid case command");
        }
        return ByteBuffer.allocate(head.length + payload.length).put(head).put(payload).array();
    }

    /** Global lighting. Ignore the optional alpha component. */
    public static byte[] light(boolean enabled, int mode, int rgb, int brightness, int speed) {
        return lighting(enabled, mode, new int[] {rgb}, brightness, speed, 0x2e);
    }

    /** Power switch only. V1.3 has no switch for motherboard mode. */
    public static byte[] lightPower(boolean enabled, int mode, int rgb, int brightness, int speed) {
        return lighting(enabled, mode, new int[] {rgb}, brightness, speed, 1);
    }

    /** The six zones follow the controller's logical order (0 through 5). */
    public static byte[] zones(boolean enabled, int mode, int[] colors, int brightness, int speed) {
        if (colors == null || colors.length != 6) {
            throw new IllegalArgumentException("Six colors required");
        }
        return lighting(enabled, mode, colors, brightness, speed, 0x2e);
    }

    private static byte[] lighting(boolean enabled, int mode, int[] colors,
                                   int brightness, int speed, int mask) {
        boolean global = colors.length == 1;
        byte on = (byte) (enabled ? 1 : 0);
        if (global && mode == 20 && mask == 0x2e) {
            return new byte[] {15, 1, on, 20, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        }
        boolean common = mode == 0 || mode == 1 || mode == 6 || mode == 4 || mode == 9
                || mode == 5 || mode == 10 || mode == 18;
        boolean special = global ? mode == 3 || mode == 16 || mode == 21 || mode == 22 : mode == 19;
        if (!common && !special) throw new IllegalArgumentException("Unsupported lighting mode");
        check(brightness, 2, 100, "Brightness");
        check(speed, 0, 100, "Effect speed");
        int size = 5 + colors.length * 10;
        ByteBuffer b = ByteBuffer.allocate(size);
        b.put((byte) size).put((byte) 1).put(on).put((byte) mode).put((byte) (global ? -1 : 6));
        for (int i = 0; i < colors.length; i++) {
            b.put((byte) (global ? -1 : i)).put((byte) mask).put(on).put((byte) 0);
            // Send dimmed RGB values followed by the brightness percentage.
            for (int shift = 16; shift >= 0; shift -= 8) {
                int component = (colors[i] >>> shift) & 255;
                b.put((byte) (component * brightness / 100));
            }
            b.put((byte) brightness).put((byte) 100).put((byte) speed);
        }
        return b.array();
    }

    /** Channels 0 intake, 1 exhaust. Modes 0 performance, 1 normal, 2 quiet, 3 fixed. */
    public static byte[] fan(int channel, int mode, int percent) {
        check(channel, 0, 1, "Fan channel");
        check(mode, 0, 3, "Fan mode");
        check(percent, 0, 100, "Fan target");
        // Automatic modes retain the previous percentage without applying it.
        return new byte[] {8, 2, 1, (byte) channel, (byte) (mode == 3 ? 3 : 1),
                (byte) mode, (byte) percent, 0};
    }

    public static byte[] vents(boolean open) {
        return new byte[] {8, 3, 1, (byte) (open ? 1 : 0), 0, 0, 0, 0};
    }

    private static void check(int value, int min, int max, String field) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(field + " out of range (" + min + " to " + max + ")");
        }
    }
}
