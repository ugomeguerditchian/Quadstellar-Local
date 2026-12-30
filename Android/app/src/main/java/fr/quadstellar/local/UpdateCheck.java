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

/** Vérifie les publications publiques. Seul le navigateur peut récupérer l'APK. */
final class UpdateCheck {
    private static final String REPO = "ugomeguerditchian/Quadstellar-Local";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final long DAY = 24 * 60 * 60 * 1000L;
    private static final int MAX_BYTES = 256 * 1024;
    private static final String NUMBER = "(?:0|[1-9][0-9]*)";
    private static final Pattern VERSION = Pattern.compile(NUMBER + "\\." + NUMBER + "\\." + NUMBER);

    // Ces deux indicateurs ne sont lus et modifiés que sur le fil de l'interface.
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

    /** Appeler au lancement à froid ou en réponse à une action explicite. */
    static void check(Controls host, boolean manual) {
        if (host.isFinishing() || host.isDestroyed() || (!manual && !enabled(host))) return;
        if (running) {
            if (manual) {
                manualRequested = true;
                host.say("Vérification en cours…");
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
        if (manual) host.say("Recherche sur GitHub…");
        new Thread(() -> {
            Result result = fetch(host.getApplicationContext());
            host.runOnUiThread(() -> {
                running = false;
                boolean requested = manualRequested;
                manualRequested = false;
                if (host.isFinishing() || host.isDestroyed()) return;
                if (!requested && (!enabled(host) || !host.hasWindowFocus())) return;
                if (result.version != null) {
                    host.confirm("Version " + result.version + " disponible",
                            "Ouvrir le téléchargement de " + assetName(result.version)
                                    + " sur GitHub dans le navigateur ?\n\n"
                                    + "À toi de lancer l’installation après le téléchargement. "
                                    + "Android vérifiera la signature de la mise à jour.",
                            "Ouvrir", () -> open(host, result.version));
                } else if (requested) {
                    host.alert("Mises à jour", result.message);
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
                return status("Le numéro de version de cette installation est inconnu.");
            }
            http = (HttpsURLConnection) new URL(LATEST).openConnection();
            http.setConnectTimeout(4000);
            http.setReadTimeout(4000);
            http.setUseCaches(false);
            http.setInstanceFollowRedirects(false);
            http.setRequestProperty("User-Agent", "Quadstellar-Local");
            http.setRequestProperty("Accept", "application/vnd.github+json");
            int code = http.getResponseCode();
            if (code == 404) return status("Aucune version publique trouvée sur GitHub.");
            if (code == 403 || code == 429) return status("GitHub limite les requêtes. Réessaie plus tard.");
            if (code != 200) return status("GitHub est indisponible pour le moment. Réessaie plus tard.");
            try (InputStream stream = http.getInputStream()) {
                return inspect(installed, new JSONObject(read(stream)));
            }
        } catch (PackageManager.NameNotFoundException e) {
            return status("La version installée est introuvable.");
        } catch (JSONException e) {
            return status("La réponse de GitHub est incomplète ou illisible.");
        } catch (IOException | RuntimeException e) {
            return status("Impossible de vérifier les mises à jour. Vérifie ta connexion Internet.");
        } finally {
            if (http != null) http.disconnect();
        }
    }

    private static String read(InputStream stream) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while ((n = stream.read(buffer)) != -1) {
            if (data.size() + n > MAX_BYTES) throw new IOException("Réponse trop longue");
            data.write(buffer, 0, n);
        }
        return new String(data.toByteArray(), StandardCharsets.UTF_8);
    }

    private static Result inspect(String installed, JSONObject release) throws JSONException {
        String tag = release.getString("tag_name");
        if (release.optBoolean("draft", true) || release.optBoolean("prerelease", true)
                || !tag.startsWith("v") || !VERSION.matcher(tag.substring(1)).matches()) {
            return status("Aucune version stable compatible trouvée sur GitHub.");
        }
        String candidate = tag.substring(1);
        if (compare(candidate, installed) <= 0) {
            return status("Ta version " + installed + " est à jour.");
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
        return status("La version " + candidate + " est publiée, mais son APK n’est pas encore disponible.");
    }

    /** Ordre numérique des trois composantes, sans conversion en nombre flottant. */
    static int compare(String a, String b) {
        if (!VERSION.matcher(a).matches() || !VERSION.matcher(b).matches()) {
            throw new IllegalArgumentException("Version attendue au format X.Y.Z");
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

    // L'URL ouverte est reconstruite localement, jamais fournie directement par le JSON.
    private static String download(String version) {
        return "https://github.com/" + REPO + "/releases/download/v" + version + "/" + assetName(version);
    }

    private static void open(Controls host, String version) {
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(download(version)));
        view.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            host.startActivity(view);
        } catch (ActivityNotFoundException | SecurityException e) {
            host.alert("Navigateur indisponible", "Impossible d’ouvrir GitHub depuis cet appareil.");
        }
    }
}
