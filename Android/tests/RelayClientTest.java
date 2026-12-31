package fr.quadstellar.local;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Base64;

/** Offline tests with a public test certificate. Its private key is excluded. */
public final class RelayClientTest {
    private static final String DER =
            "MIIBKzCB0aADAgECAgkA9vN8q723xrgwCgYIKoZIzj0EAwIwGjEYMBYGA1UEAxMPTG9jYWwgdW5pdCB0ZXN0"+
            "MCAXDTIwMDEwMTAwMDAwMFoYDzIxMjAwMTAxMDAwMDAwWjAaMRgwFgYDVQQDEw9Mb2NhbCB1bml0IHRlc3Qw"+
            "WTATBgcqhkjOPQIBBggqhkjOPQMBBwNCAATFfK4R23QjzsNXverdInyUuAnbjX8U9UhYzU42ntRaXJd+uxkY"+
            "5hnTUYcaqeSRWZA31LN3y3YBCeL6Y7AMRTD6MAoGCCqGSM49BAMCA0kAMEYCIQCbKXX9G+Hd4HUvR7ZX+DW"+
            "sihhSfgaEbSVaHnHFNo6rLgIhAPk6HVkOogyqtZWN+P0Wak3nqA7PGZgYi5BX0K5J9MZ7";
    private static final String SHA = "59932CF350D07E9816AEDFAC28C3FB2E0240A6FA2644B08E7CDA853F221977FD";

    private static String line(byte[] bytes) throws IOException {
        try (Socket mock = new Socket() {
            public InputStream getInputStream() {
                return new ByteArrayInputStream(bytes) {
                    public int read(byte[] b, int off, int len) { return super.read(b, off, Math.min(len, 7)); }
                };
            }
            public void setSoTimeout(int ms) { assert ms > 0 && ms <= 4000; }
        }) {
            return RelayClient.readLine(mock, 4000);
        }
    }

    public static void main(String[] args) throws Exception {
        for (String good : new String[]{"10.0.0.1", "172.16.0.7", "172.31.255.254", "192.168.9.9"})
            assert RelayClient.validIp(good);
        for (String bad : new String[]{null, "", "localhost", "::1", "127.0.0.1", "192.168.01.1",
                "10.1", "10.1.1.256", "172.15.0.1", "172.32.0.1", "192.169.0.1", "10.0.0.1 ", "10.0.0.1."})
            assert !RelayClient.validIp(bad);
        X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(Base64.getDecoder().decode(DER)));
        for (String pin : new String[]{"5993 2cf3 50D0-7E98 16AE", SHA}) {
            RelayClient.PinnedTrust trust = new RelayClient.PinnedTrust(pin);
            trust.checkServerTrusted(new X509Certificate[]{cert}, "EC");
            assert SHA.equals(trust.fingerprint());
        }
        for (String pin : new String[]{SHA.substring(0,63)+"A", "A"+SHA.substring(1,20)}) {
            try {
                new RelayClient.PinnedTrust(pin).checkServerTrusted(new X509Certificate[]{cert}, "EC");
                throw new AssertionError();
            } catch (CertificateException expected) { }
        }
        for (String pin : new String[]{"", SHA.substring(0,19), SHA.substring(0,21), SHA+"0", "Z"+SHA.substring(1)}) {
            try { new RelayClient.PinnedTrust(pin); throw new AssertionError(); }
            catch (RelayClient.PinException expected) { }
        }
        for (String message : new String[]{"Pair my PC", "Relier mon PC", "Téléphone associé"})
            assert line((message+"\n").getBytes(StandardCharsets.UTF_8)).equals(message);
        byte[] full = new byte[4097];
        Arrays.fill(full, (byte)'x');
        full[4096] = 10;
        assert line(full).length() == 4096;
        full[4096] = 'x';
        for (byte[] bad : new byte[][]{full, {'x'}, {(byte)0xc3, 10}, {0, 10}}) {
            try { line(bad); throw new AssertionError(); } catch (IOException expected) { }
        }
        System.out.println("RelayClient OK");
    }
}
