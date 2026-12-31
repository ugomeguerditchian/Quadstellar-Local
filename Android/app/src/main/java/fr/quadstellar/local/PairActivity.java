package fr.quadstellar.local;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.espressif.iot.esptouch.EsptouchTask;
import com.espressif.iot.esptouch.IEsptouchResult;
import com.espressif.iot.esptouch.util.TouchNetUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Optional setup for the original ESP8266/ESP32 controller, initiated by its owner. */
public final class PairActivity extends Activity {
    private static final int BG = 0xff0b1119, PANEL = 0xff141f2c, LINE = 0xff2b3c4e;
    private static final int TEXT = 0xfff4f8fc, MUTED = 0xffb5c3d0, MINT = 0xff61e5cf, AMBER = 0xffffce8a;
    private static final String LOCATION = Manifest.permission.ACCESS_FINE_LOCATION;
    private static final int ASK_WIFI = 14;

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView networkName, networkHint, status;
    private Button inspect, configure, submit;
    private LinearLayout credentials;
    private EditText password;
    private ProgressBar progress;
    private boolean requestDenied;
    private AccessPoint selected;
    private Attempt active;

    private static final class AccessPoint {
        final Network network;
        final String ssid, bssid;
        AccessPoint(Network network, String ssid, String bssid) {
            this.network = network;
            this.ssid = ssid;
            this.bssid = bssid;
        }
        boolean matches(AccessPoint other) {
            return other != null && network.equals(other.network)
                    && ssid.equals(other.ssid) && bssid.equalsIgnoreCase(other.bssid);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        if (stroke != 0) bg.setStroke(dp(1), stroke);
        return bg;
    }

    private <T extends View> T add(LinearLayout parent, T view, int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(margin);
        parent.addView(view, lp);
        return view;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(18), dp(18), dp(18));
        panel.setBackground(shape(PANEL, 20, LINE));
        return add(parent, panel, 16);
    }

    private TextView label(LinearLayout parent, String copy, int size, int color, int top) {
        TextView t = new TextView(this);
        t.setText(copy);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setTypeface(Typeface.create(color == MUTED ? "sans-serif" : "sans-serif-medium", 0));
        t.setLineSpacing(0, 1.1f);
        if (size == 12) t.setLetterSpacing(0.1f);
        return add(parent, t, top);
    }

    private Button action(LinearLayout parent, String text, boolean primary, int top) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(primary ? BG : MINT);
        b.setTextSize(15);
        b.setTypeface(Typeface.create("sans-serif-medium", 0));
        b.setMinHeight(dp(48));
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x33000000), shape(primary ? MINT : BG, 13, primary ? 0 : LINE), null));
        return add(parent, b, top);
    }

    @Override protected void onCreate(Bundle state) {
        L.setLanguage(getSharedPreferences("local", MODE_PRIVATE).getString("ui.language", "system"));
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(21), dp(12), dp(21), dp(28));
        scroll.addView(body, -1, -2);
        setContentView(scroll);
        TextView back = label(body, L.s("‹   Back", "‹   Retour"), 16, MINT, 0);
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setMinHeight(dp(48));
        back.setFocusable(true);
        back.setOnClickListener(v -> finish());
        label(body, L.s("Set up Wi-Fi", "Configurer le Wi-Fi"), 28, TEXT, 10);
        label(body, L.s("Already connected? Go back and search for your case. Otherwise, put the controller in pairing mode and connect your phone to 2.4 GHz Wi-Fi.",
                "Le boîtier est déjà connecté ? Reviens à la recherche. Sinon, mets le contrôleur en mode d’appairage et connecte le téléphone au Wi-Fi 2,4 GHz."), 15, MUTED, 8);
        LinearLayout wifi = card(body);
        label(wifi, L.s("PHONE NETWORK", "RÉSEAU DU TÉLÉPHONE"), 12, MINT, 0);
        networkName = label(wifi, "", 20, TEXT, 8);
        networkName.setTextDirection(View.TEXT_DIRECTION_LTR);
        networkHint = label(wifi, "", 14, MUTED, 5);
        inspect = action(wifi, L.s("Check Wi-Fi", "Vérifier le Wi-Fi"), false, 14);
        inspect.setOnClickListener(v -> checkWifi());
        configure = action(wifi, L.s("Wi-Fi settings", "Réglages Wi-Fi"), false, 8);
        configure.setOnClickListener(v -> openSettings(false));
        credentials = card(body);
        label(credentials, L.s("WI-FI PASSWORD", "MOT DE PASSE WI-FI"), 12, MINT, 0);
        password = new EditText(this);
        password.setSingleLine(true);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        password.setSaveEnabled(false);
        password.setHint(L.s("Network password", "Mot de passe du réseau"));
        password.setHintTextColor(MUTED);
        password.setTextColor(TEXT);
        password.setTextSize(16);
        password.setMinHeight(dp(52));
        password.setBackground(shape(BG, 12, LINE));
        password.setPadding(dp(12), dp(10), dp(12), dp(10));
        add(credentials, password, 12);
        label(credentials, L.s("ESPTouch v1 broadcasts your password without encryption. Nearby devices could read it. Use a dedicated, trusted network if possible. This app does not save your password.",
                "ESPTouch v1 diffuse le mot de passe sans chiffrement. Des appareils à proximité pourraient le lire. Utilise de préférence un réseau dédié et de confiance. L’appli ne garde pas le mot de passe."), 14, AMBER, 14);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(MINT));
        progress.setVisibility(View.GONE);
        add(credentials, progress, 10);
        submit = action(credentials, L.s("Pair my case", "Associer le boîtier"), true, 16);
        submit.setOnClickListener(v -> {
            if (active == null) confirm();
            else cancel(L.s("Pairing interrupted.", "Appairage interrompu."));
        });
        status = label(body, "", 15, MINT, 12);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        label(body, L.s("For Quadstellar controllers with an Espressif ESP8266 or ESP32 module.",
                "Pour les contrôleurs Quadstellar équipés d’un module Espressif ESP8266 ou ESP32."), 13, MUTED, 12);
    }

    private void openSettings(boolean app) {
        try {
            startActivity(app ? new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())) : new Intent(Settings.ACTION_WIFI_SETTINGS));
        } catch (RuntimeException unavailable) {
            status.setText(L.s("Open Android settings to check permissions and Wi-Fi.",
                    "Ouvre les paramètres Android pour vérifier les autorisations et le Wi-Fi."));
        }
    }

    private boolean allowed() {
        return checkSelfPermission(LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void checkWifi() {
        if (allowed()) {
            renderNetwork();
        } else if (requestDenied && !shouldShowRequestPermissionRationale(LOCATION)) {
            openSettings(true);
        } else {
            requestPermissions(new String[] { Manifest.permission.ACCESS_COARSE_LOCATION, LOCATION }, ASK_WIFI);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] grants) {
        super.onRequestPermissionsResult(code, names, grants);
        if (code != ASK_WIFI) return;
        requestDenied = !allowed();
        renderNetwork();
    }

    // WifiInfo is also used by ESPTouch v1. Reject missing or redacted data.
    @SuppressWarnings("deprecation")
    private AccessPoint currentWifi() {
        try {
            if (!allowed()) return null;
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            Network network = cm.getActiveNetwork();
            if (network == null) return null;
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) return null;
            WifiManager manager = getApplicationContext().getSystemService(WifiManager.class);
            WifiInfo info = manager == null ? null : manager.getConnectionInfo();
            if (info == null || info.getIpAddress() == 0 || info.getFrequency() < 2400
                    || info.getFrequency() > 2500) return null;
            String bssid = info.getBSSID();
            if (bssid == null || !bssid.matches("(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}")
                    || bssid.equals("02:00:00:00:00:00") || bssid.equals("00:00:00:00:00:00")) return null;
            String quoted = info.getSSID();
            if (quoted == null || quoted.length() < 3 || !quoted.startsWith("\"") || !quoted.endsWith("\"")) return null;
            String ssid = quoted.substring(1, quoted.length() - 1);
            if (ssid.getBytes(StandardCharsets.UTF_8).length > 32) return null;
            return new AccessPoint(network, ssid, bssid);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private void renderNetwork() {
        AccessPoint actual = currentWifi();
        if (selected == null || !selected.matches(actual)) password.getText().clear();
        selected = actual;
        boolean ready = actual != null;
        if (ready) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        credentials.setVisibility(ready ? View.VISIBLE : View.GONE);
        configure.setVisibility(!ready && allowed() ? View.VISIBLE : View.GONE);
        inspect.setVisibility(ready ? View.GONE : View.VISIBLE);
        inspect.setText(allowed() ? L.s("Refresh", "Actualiser") : requestDenied && !shouldShowRequestPermissionRationale(LOCATION)
                ? L.s("Android permissions", "Autorisations Android") : L.s("Allow Wi-Fi access", "Autoriser la lecture du Wi-Fi"));
        if (ready) {
            networkName.setText(actual.ssid);
            networkHint.setText(L.s("2.4 GHz Wi-Fi", "Wi-Fi 2,4 GHz"));
        } else if (!allowed()) {
            networkName.setText(L.s("Wi-Fi access", "Accès au Wi-Fi"));
            networkHint.setText(L.s("Android requires precise location access to read the network name and ID. This app does not track your location. You can grant access just this once.",
                    "Android demande la localisation précise pour lire le nom et l’identifiant du réseau. L’appli ne relève pas ta position. Tu peux autoriser cet accès uniquement cette fois."));
        } else {
            networkName.setText(L.s("Network unavailable", "Réseau non disponible"));
            networkHint.setText(L.s("Check 2.4 GHz Wi-Fi, your IPv4 address and Android location settings. Pairing requires a direct Wi-Fi connection without a VPN.",
                    "Vérifie le Wi-Fi 2,4 GHz, l’adresse IPv4 et la localisation Android. L’appairage nécessite une connexion Wi-Fi directe, sans VPN."));
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (active == null) renderNetwork();
    }

    private void confirm() {
        final AccessPoint ap = selected;
        if (ap == null || !ap.matches(currentWifi())) {
            renderNetwork();
            status.setText(L.s("The network changed. Check your connection.",
                    "Le réseau a changé. Vérifie la connexion."));
            return;
        }
        if (password.length() == 0) {
            password.setError(L.s("Enter the Wi-Fi password.", "Saisis le mot de passe Wi-Fi."));
            password.requestFocus();
            return;
        }
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(password.getWindowToken(), 0);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(L.s("Allow local broadcast?", "Autoriser la diffusion locale ?"))
                .setMessage(L.s("Your Wi-Fi password will be broadcast without encryption for up to 45 seconds. Continue only if you control this network and the case is ready.",
                        "Le mot de passe du Wi-Fi sera diffusé sans chiffrement pendant 45 secondes au maximum. Ne continue que si tu maîtrises ce réseau et que le boîtier est prêt."))
                .setNegativeButton(L.s("Cancel", "Annuler"), null)
                .setPositiveButton(L.s("Broadcast", "Diffuser"), (dialog, which) -> begin(ap))
                .show();
    }

    private void begin(AccessPoint ap) {
        if (active != null || !ap.matches(currentWifi())) {
            renderNetwork();
            status.setText(L.s("The network changed. Pairing canceled.", "Réseau modifié. Appairage annulé."));
            return;
        }
        ByteBuffer utf8 = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password.getText()));
        byte[] key = new byte[utf8.remaining()];
        utf8.get(key);
        if (utf8.hasArray()) Arrays.fill(utf8.array(), (byte) 0);
        password.getText().clear();
        if (key.length < 8 || key.length > 63) {
            Arrays.fill(key, (byte) 0);
            password.setError(L.s("Use a Wi-Fi password between 8 and 63 bytes long.",
                    "Utilise un mot de passe Wi-Fi de 8 à 63 octets."));
            return;
        }
        Attempt attempt = new Attempt(ap, key);
        active = attempt;
        busy(true);
        status.setText(L.s("Pairing… Keep the app open for one minute.",
                "Appairage en cours… Garde l’application ouverte pendant une minute."));
        new Thread(attempt, "Quadstellar-Pair").start();
        main.postDelayed(monitor, 1000L);
    }

    private final Runnable monitor = new Runnable() {
        @Override public void run() {
            if (active == null) return;
            if (!active.ap.matches(currentWifi())) cancel(L.s("The Wi-Fi connection changed. Pairing canceled.",
                    "Connexion Wi-Fi modifiée. Appairage annulé."));
            else main.postDelayed(this, 1000L);
        }
    };

    private void busy(boolean running) {
        if (running) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        password.setEnabled(!running);
        progress.setVisibility(running ? View.VISIBLE : View.GONE);
        submit.setText(running ? L.s("Cancel pairing", "Annuler l’appairage") : L.s("Pair my case", "Associer le boîtier"));
    }

    private void cancel(String reason) {
        Attempt last = active;
        if (last == null) return;
        active = null;
        last.stop();
        main.removeCallbacks(monitor);
        busy(false);
        renderNetwork();
        status.setText(reason);
    }

    private void complete(Attempt attempt, boolean ok) {
        if (active != attempt || isFinishing() || isDestroyed()) return;
        active = null;
        main.removeCallbacks(monitor);
        busy(false);
        if (ok && attempt.ap.matches(currentWifi())) {
            setResult(RESULT_OK);
            finish();
        } else {
            renderNetwork();
            status.setText(L.s("No confirmation received. Try searching for the case before starting pairing again.",
                    "Aucune confirmation. Essaie la recherche du boîtier avant de recommencer l’appairage."));
        }
    }

    @Override protected void onStop() {
        cancel(L.s("Pairing stopped when you left this screen.",
                "Appairage interrompu en quittant l’écran."));
        password.getText().clear();
        super.onStop();
    }

    private final class Attempt implements Runnable {
        final AccessPoint ap;
        final byte[] key;
        volatile EsptouchTask task;
        volatile boolean cancelled;

        Attempt(AccessPoint ap, byte[] key) {
            this.ap = ap;
            this.key = key;
        }

        void stop() {
            cancelled = true;
            EsptouchTask current = task;
            if (current != null) current.interrupt();
        }

        @Override public void run() {
            boolean success = false;
            try {
                if (!cancelled && ap.matches(currentWifi())) {
                    EsptouchTask operation = new EsptouchTask(ap.ssid.getBytes(StandardCharsets.UTF_8),
                            TouchNetUtil.parseBssid2bytes(ap.bssid), key, getApplicationContext());
                    task = operation;
                    operation.bindNetwork(ap.network);
                    if (!cancelled) {
                        operation.setPackageBroadcast(true);
                        IEsptouchResult response = operation.executeForResult();
                        success = response != null && response.isSuc() && !response.isCancelled();
                    }
                }
            } catch (IOException | RuntimeException ignored) {
                // Never log network details or setup data.
            } finally {
                if (task != null) task.interrupt();
                task = null;
                Arrays.fill(key, (byte) 0);
                boolean result = success && !cancelled;
                main.post(() -> complete(this, result));
            }
        }
    }
}
