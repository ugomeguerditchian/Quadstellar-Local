package fr.quadstellar.local;

import android.net.Network;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/** Un seul échange, sans DNS ni redirection. L'identité du PC est son certificat. */
final class RelayClient {
    private static final int PORT = 45876, LIMIT = 4096;
    private RelayClient() {}

    static final class Result {
        final String fingerprint;
        final JSONObject response;
        private Result(String fingerprint, JSONObject response) {
            this.fingerprint = fingerprint;
            this.response = response;
        }
    }

    static final class PinException extends IOException {
        PinException() { super("Le certificat du PC ne correspond pas au code attendu ou a expiré."); }
    }

    static String normalizePin(String input) {
        if (input == null) return "";
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c != '-' && !Character.isSpaceChar(c) && !Character.isWhitespace(c))
                text.append(Character.toUpperCase(c));
        }
        return text.toString();
    }

    static boolean validIp(String ip) { return address(ip) != null; }

    private static byte[] address(String ip) {
        if (ip == null || ip.length() > 15) return null;
        String[] parts = ip.split("\\.", -1);
        if (parts.length != 4) return null;
        byte[] raw = new byte[4];
        for (int i = 0; i < raw.length; i++) {
            if (!parts[i].matches("0|[1-9][0-9]{0,2}")) return null;
            int n = Integer.parseInt(parts[i]);
            if (n > 255) return null;
            raw[i] = (byte) n;
        }
        int a = raw[0] & 255, b = raw[1] & 255;
        boolean local = a == 10 || (a == 172 && b >= 16 && b <= 31) || (a == 192 && b == 168);
        return local ? raw : null;
    }

    static String hex(byte[] bytes) {
        final String digits = "0123456789ABCDEF";
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) text.append(digits.charAt((b & 255) >>> 4)).append(digits.charAt(b & 15));
        return text.toString();
    }

    static final class PinnedTrust implements X509TrustManager {
        private final String expected;
        private volatile boolean rejected;
        private volatile String verified;

        PinnedTrust(String pin) throws PinException {
            expected = normalizePin(pin);
            if (!expected.matches("[0-9A-F]{20}|[0-9A-F]{64}")) throw new PinException();
        }

        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        @Override public void checkClientTrusted(X509Certificate[] chain, String authType)
                throws CertificateException { throw new CertificateException(); }

        @Override public void checkServerTrusted(X509Certificate[] chain, String authType)
                throws CertificateException {
            verified = null;
            try {
                if (chain == null || chain.length != 1 || chain[0] == null) throw new CertificateException();
                X509Certificate cert = chain[0];
                String fingerprint = hex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
                if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                        fingerprint.substring(0, expected.length()).getBytes(StandardCharsets.US_ASCII)))
                    throw new CertificateException();
                cert.checkValidity();
                if (!cert.getIssuerX500Principal().equals(cert.getSubjectX500Principal()))
                    throw new CertificateException();
                cert.verify(cert.getPublicKey());
                verified = fingerprint;
            } catch (GeneralSecurityException | RuntimeException failure) {
                rejected = true;
                throw new CertificateException("Identité du PC non vérifiée.");
            }
        }

        String fingerprint() throws PinException {
            if (rejected || verified == null) throw new PinException();
            return verified;
        }
    }

    static Result exchange(Network network, String ip, String pin, JSONObject request, int timeoutMs)
            throws IOException {
        byte[] destination = address(ip);
        if (destination == null) throw new IOException("Adresse IPv4 privée requise.");
        if (timeoutMs < 1 || timeoutMs > 65000) throw new IOException("Délai invalide.");
        PinnedTrust trust = new PinnedTrust(pin);
        String json = request == null ? null : request.toString();
        if (json == null || json.indexOf('\n') >= 0 || json.indexOf('\r') >= 0)
            throw new IOException("Message invalide.");
        byte[] message = (json + "\n").getBytes(StandardCharsets.UTF_8);
        if (message.length > LIMIT + 1) throw new IOException("Message trop long.");

        // A fresh context requires certificate validation for each connection.
        SSLContext context;
        try {
            context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{trust}, null);
        } catch (GeneralSecurityException failure) {
            throw new IOException("TLS indisponible.");
        }
        try (Socket tcp = new Socket(Proxy.NO_PROXY)) {
            if (network != null) network.bindSocket(tcp);
            tcp.connect(new InetSocketAddress(InetAddress.getByAddress(destination), PORT), 4000);
            tcp.setSoTimeout(4000);
            try (SSLSocket tls = (SSLSocket) context.getSocketFactory().createSocket(tcp, ip, PORT, true)) {
                ArrayList<String> versions = new ArrayList<>();
                for (String p : tls.getSupportedProtocols())
                    if ("TLSv1.2".equals(p) || "TLSv1.3".equals(p)) versions.add(p);
                if (versions.isEmpty()) throw new IOException("TLS 1.2 ou 1.3 requis.");
                tls.setEnabledProtocols(versions.toArray(new String[0]));
                tls.setSoTimeout(4000);
                try {
                    tls.startHandshake();
                } catch (IOException failure) {
                    if (trust.rejected) throw new PinException();
                    throw failure;
                }
                String fingerprint = trust.fingerprint();
                OutputStream out = tls.getOutputStream();
                out.write(message);
                out.flush();
                String response = readLine(tls, timeoutMs);
                try {
                    JSONTokener parser = new JSONTokener(response);
                    Object object = parser.nextValue();
                    if (!(object instanceof JSONObject) || parser.nextClean() != 0)
                        throw new JSONException("Réponse invalide.");
                    return new Result(fingerprint, (JSONObject) object);
                } catch (JSONException failure) {
                    throw new IOException("Réponse du PC invalide.");
                }
            }
        }
    }

    static String readLine(Socket socket, int timeoutMs) throws IOException {
        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        InputStream input = socket.getInputStream();
        byte[] data = new byte[LIMIT + 1];
        int used = 0;
        while (used < data.length) {
            long left = deadline - System.nanoTime();
            if (left <= 0) throw new SocketTimeoutException();
            socket.setSoTimeout((int) ((left + 999_999L) / 1_000_000L));
            int count = input.read(data, used, data.length - used);
            if (count < 0) throw new EOFException("Réponse incomplète.");
            for (int i = used; i < used + count; i++) {
                if (data[i] == 0) throw new IOException("Réponse invalide.");
                if (data[i] == '\n') return StandardCharsets.UTF_8.newDecoder()
                        .decode(ByteBuffer.wrap(data, 0, i)).toString();
            }
            used += count;
        }
        throw new IOException("Réponse du PC trop longue.");
    }
}
