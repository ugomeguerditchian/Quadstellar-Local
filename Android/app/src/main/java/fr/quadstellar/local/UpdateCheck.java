package fr.quadstellar.local;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/** Check public releases. Only the browser downloads APKs. */
final class UpdateCheck {
    private static final String REPO = "ugomeguerditchian/Quadstellar-Local";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final long DAY = 24 * 60 * 60 * 1000L;
    private static final int MAX_BYTES = 256 * 1024;
    private static final String NUMBER = "(?:0|[1-9][0-9]*)";
    private static final Pattern VERSION = Pattern.compile(NUMBER + "\\." + NUMBER + "\\." + NUMBER);

    // Read and update these flags on the UI thread only.
    private static boolean running, manualRequested;

    private UpdateCheck() {}

    private static SharedPreferences settings(Controls host) {
        return host.getSharedPreferences("github_updates", Context.MODE_PRIVATE);
    }

    static boolean enabled(Controls host) {
        return settings(host).getBoolean("enabled", true);
    }

    static void setEnabled(Controls host, boolean enabled) {
        settings(host).edit().putBoolean("enabled", enabled).apply();
    }

    /** Call on a cold start or when the user requests a check. */
    static void check(Controls host, boolean manual) {
        if (host.isFinishing() || host.isDestroyed() || (!manual && !enabled(host))) return;
        if (running) {
            if (manual) {
                manualRequested = true;
                host.say(L.s("Checking for updates…", "Vérification en cours…"));
            }
            return;
        }
        SharedPreferences prefs = settings(host);
        long now = System.currentTimeMillis();
        long previous = prefs.getLong("last_attempt", 0);
        if (!manual && previous > 0 && now >= previous && now - previous < DAY) return;
        prefs.edit().putLong("last_attempt", now).apply();
        running = true;
        manualRequested = manual;
        if (manual) host.say(L.s("Checking GitHub…", "Recherche sur GitHub…"));
        new Thread(() -> {
            Result result = fetch(host.getApplicationContext());
            host.runOnUiThread(() -> {
                running = false;
                boolean requested = manualRequested;
                manualRequested = false;
                if (host.isFinishing() || host.isDestroyed()) return;
                if (!requested && (!enabled(host) || !host.hasWindowFocus())) return;
                if (result.version != null) {
                    host.confirm("Version " + result.version + L.s(" available", " disponible"),
                            L.s("Open the download for ", "Ouvrir le téléchargement de ") + assetName(result.version)
                                    + L.s(" on GitHub in your browser?\n\n", " sur GitHub dans le navigateur ?\n\n")
                                    + L.s("Start the installation once the download finishes. ",
                                            "À toi de lancer l’installation après le téléchargement. ")
                                    + L.s("Android will verify the update signature.",
                                            "Android vérifiera la signature de la mise à jour."),
                            L.s("Open", "Ouvrir"), () -> open(host, result.version));
                } else if (requested) {
                    host.alert(L.s("Updates", "Mises à jour"), result.message);
                }
            });
        }, "github-release-check").start();
    }

    private static final class Result {
        final String version, message;

        Result(String available, String message) {
            this.version = available;
            this.message = message;
        }
    }

    private static Result status(String message) {
        return new Result(null, message);
    }

    private static Result fetch(Context context) {
        HttpsURLConnection http = null;
        try {
            String installed = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
            if (installed == null || !VERSION.matcher(installed).matches()) {
                return status(L.s("This installation’s version number is unknown.",
                        "Le numéro de version de cette installation est inconnu."));
            }
            http = (HttpsURLConnection) new URL(LATEST).openConnection();
            http.setConnectTimeout(4000);
            http.setReadTimeout(4000);
            http.setUseCaches(false);
            http.setInstanceFollowRedirects(false);
            http.setRequestProperty("User-Agent", "Quadstellar-Local");
            http.setRequestProperty("Accept", "application/vnd.github+json");
            int code = http.getResponseCode();
            if (code == 404) return status(L.s("No public release found on GitHub.", "Aucune version publique trouvée sur GitHub."));
            if (code == 403 || code == 429) return status(L.s("GitHub has limited requests. Try again later.",
                    "GitHub limite les requêtes. Réessaie plus tard."));
            if (code != 200) return status(L.s("GitHub is unavailable. Try again later.",
                    "GitHub est indisponible pour le moment. Réessaie plus tard."));
            try (InputStream stream = http.getInputStream()) {
                return inspect(installed, new JSONObject(read(stream)));
            }
        } catch (PackageManager.NameNotFoundException e) {
            return status(L.s("Couldn’t find the installed version.", "La version installée est introuvable."));
        } catch (JSONException e) {
            return status(L.s("The GitHub response is incomplete or unreadable.",
                    "La réponse de GitHub est incomplète ou illisible."));
        } catch (IOException | RuntimeException e) {
            return status(L.s("Couldn’t check for updates. Check your internet connection.",
                    "Impossible de vérifier les mises à jour. Vérifie ta connexion Internet."));
        } finally {
            if (http != null) http.disconnect();
        }
    }

    private static String read(InputStream stream) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while ((n = stream.read(buffer)) != -1) {
            if (data.size() + n > MAX_BYTES) throw new IOException("Response too long");
            data.write(buffer, 0, n);
        }
        return new String(data.toByteArray(), StandardCharsets.UTF_8);
    }

    private static Result inspect(String installed, JSONObject release) throws JSONException {
        String tag = release.getString("tag_name");
        if (release.optBoolean("draft", true) || release.optBoolean("prerelease", true)
                || !tag.startsWith("v") || !VERSION.matcher(tag.substring(1)).matches()) {
            return status(L.s("No compatible stable release found on GitHub.",
                    "Aucune version stable compatible trouvée sur GitHub."));
        }
        String candidate = tag.substring(1);
        if (compare(candidate, installed) <= 0) {
            return status(L.s("Version ", "Ta version ") + installed + L.s(" is up to date.", " est à jour."));
        }
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (assetName(candidate).equals(asset.optString("name"))
                    && "uploaded".equals(asset.optString("state"))
                    && download(candidate).equals(asset.optString("browser_download_url"))) {
                return new Result(candidate, null);
            }
        }
        return status(L.s("Version ", "La version ") + candidate + L.s(" is out, but its APK isn’t available yet.",
                " est publiée, mais son APK n’est pas encore disponible."));
    }

    /** Compare three numeric components without floating-point conversions. */
    static int compare(String a, String b) {
        if (!VERSION.matcher(a).matches() || !VERSION.matcher(b).matches()) {
            throw new IllegalArgumentException("Expected version format X.Y.Z");
        }
        String[] left = a.split("\\."), right = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int n = Integer.compare(left[i].length(), right[i].length());
            if (n != 0) return n;
            n = left[i].compareTo(right[i]);
            if (n != 0) return n;
        }
        return 0;
    }

    private static String assetName(String version) {
        return "Quadstellar-Local-" + version + ".apk";
    }

    // Build the URL locally instead of opening a link from the JSON response.
    private static String download(String version) {
        return "https://github.com/" + REPO + "/releases/download/v" + version + "/" + assetName(version);
    }

    private static void open(Controls host, String version) {
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(download(version)));
        view.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            host.startActivity(view);
        } catch (ActivityNotFoundException | SecurityException e) {
            host.alert(L.s("Browser unavailable", "Navigateur indisponible"), L.s("Couldn’t open GitHub on this device.",
                    "Impossible d’ouvrir GitHub depuis cet appareil."));
        }
    }
}
