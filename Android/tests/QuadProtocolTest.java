package fr.quadstellar.local;

import java.util.Arrays;
import java.util.Locale;

/** Vecteurs fixes établis d'après les affectations d'octets de la V1.3. Aucun réseau. */
public final class QuadProtocolTest {
    private static final String ID = "00112233445566778899aabbccddeeff";
    private static final String MAC = "02ABCDEF0123";
    private static final long TIME = 0x7f12345678aL;
    private static final String HEAD = "02 00 64 78 56 34 12 " + ID + " 00000000 02abcdef0123 ";
    private static int checks;

    private static void expect(String hex, byte[] actual) {
        StringBuilder text = new StringBuilder();
        for (byte b : actual) text.append(String.format(Locale.ROOT, "%02x", b & 255));
        if (!hex.replace(" ", "").equalsIgnoreCase(text.toString())) {
            throw new AssertionError("Attendu " + hex + ", reçu " + text);
        }
        checks++;
    }

    private static void reject(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Entrée invalide acceptée");
    }

    public static void main(String[] args) {
        expect(HEAD, QuadProtocol.header(2, ID, MAC, TIME));
        expect("0c 00 64 ff ff ff ff " + ID + " 00000000 02abcdef0123",
                QuadProtocol.header(12, ID, MAC, 0xfffffffffL));
        expect("02 00 64 00 00 00 00 " + ID + " 00000000 02abcdef0123",
                QuadProtocol.header(2, ID, MAC, 0x1000000000L));
        byte[] global = QuadProtocol.light(true, 1, 0xfff98307, 50, 25);
        // 249, 131 et 7 à 50 % donnent 124, 65 et 3 par troncature.
        expect(HEAD + "0f 01 01 01 ff ff 2e 01 00 7c 41 03 32 64 19",
                QuadProtocol.control(ID, MAC, TIME, global));
        expect("0f 01 00 00 ff ff 01 00 00 ff 00 00 64 64 32",
                QuadProtocol.lightPower(false, 0, 0xff0000, 100, 50));
        expect("0f 01 01 00 ff ff 01 01 00 00 00 05 02 64 00",
                QuadProtocol.lightPower(true, 0, 0x0000ff, 2, 0));
        expect("0f 01 01 14 00 00 00 00 00 00 00 00 00 00 00",
                QuadProtocol.light(true, 20, 0x123456, 75, 50));
        int[] colors = {0xff0000, 0xff00, 0xff, 0xffffff, 0, 0x012345};
        expect(HEAD + "41 01 01 13 06 "
                        + "00 2e 01 00 ff 00 00 64 64 32 "
                        + "01 2e 01 00 00 ff 00 64 64 32 "
                        + "02 2e 01 00 00 00 ff 64 64 32 "
                        + "03 2e 01 00 ff ff ff 64 64 32 "
                        + "04 2e 01 00 00 00 00 64 64 32 "
                        + "05 2e 01 00 01 23 45 64 64 32",
                QuadProtocol.control(ID, MAC, TIME, QuadProtocol.zones(true, 19, colors, 100, 50)));
        expect("08 02 01 00 01 00 64 00", QuadProtocol.fan(0, 0, 100));
        expect("08 02 01 00 01 01 64 00", QuadProtocol.fan(0, 1, 100));
        expect("08 02 01 01 01 02 41 00", QuadProtocol.fan(1, 2, 65));
        expect(HEAD + "08 02 01 01 03 03 4b 00",
                QuadProtocol.control(ID, MAC, TIME, QuadProtocol.fan(1, 3, 75)));
        expect(HEAD + "08 03 01 01 00 00 00 00",
                QuadProtocol.control(QuadProtocol.hex(ID), QuadProtocol.hex(MAC), TIME, QuadProtocol.vents(true)));
        expect(HEAD + "08 03 01 00 00 00 00 00",
                QuadProtocol.control(Arrays.copyOf(QuadProtocol.hex(ID), 20), QuadProtocol.hex(MAC),
                        TIME, QuadProtocol.vents(false)));
        reject(() -> QuadProtocol.hex(null));
        reject(() -> QuadProtocol.hex(""));
        reject(() -> QuadProtocol.hex("123"));
        reject(() -> QuadProtocol.hex("zz"));
        reject(() -> QuadProtocol.hex("00:1"));
        reject(() -> QuadProtocol.header(12, ID, "ffffffffffff", TIME));
        reject(() -> QuadProtocol.header(12, ID, "000000000000", TIME));
        reject(() -> QuadProtocol.header(12, "0b", MAC, TIME));
        reject(() -> QuadProtocol.header(12, ID, "01", TIME));
        reject(() -> QuadProtocol.header(42, ID, MAC, TIME));
        reject(() -> QuadProtocol.control(ID, MAC, TIME, null));
        reject(() -> QuadProtocol.control(ID, MAC, TIME, new byte[] {8, 2, 1}));
        reject(() -> QuadProtocol.light(true, 19, 0, 70, 50));
        reject(() -> QuadProtocol.light(true, 1, 0, 1, 50));
        reject(() -> QuadProtocol.light(true, 1, 0, 2, 101));
        reject(() -> QuadProtocol.lightPower(true, 20, 0, 100, 10));
        reject(() -> QuadProtocol.zones(true, 22, colors, 50, 50));
        reject(() -> QuadProtocol.zones(true, 0, new int[5], 50, 50));
        reject(() -> QuadProtocol.fan(2, 1, 100));
        reject(() -> QuadProtocol.fan(1, 4, 100));
        reject(() -> QuadProtocol.fan(0, 3, 101));
        reject(() -> QuadProtocol.fan(0, 3, -1));
        System.out.println("QuadProtocol OK (" + checks + " contrôles hors ligne)");
    }
}
