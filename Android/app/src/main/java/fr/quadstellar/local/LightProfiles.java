package fr.quadstellar.local;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.function.Consumer;

/** Local lighting profiles. Only the main screen can apply a scene. */
public final class LightProfiles {
    public static final class Scene {
        public boolean on = true, zones = false;
        public int mode = 0, rgb = 0xff61e5cf, brightness = 80, speed = 50;
        public int[] colors = {
                0xff61e5cf, 0xff47bbff, 0xff8583ff, 0xffed83cd, 0xffff9965, 0xffffd477
        };

        Scene copy() {
            Scene result = new Scene();
            result.on = on;
            result.zones = zones;
            result.mode = mode;
            result.rgb = rgb | 0xff000000;
            result.brightness = brightness;
            result.speed = speed;
            result.colors = colors.clone();
            for (int i = 0; i < result.colors.length; i++) result.colors[i] |= 0xff000000;
            return result;
        }

        // Only numbers go on the wire. The user's profile name is a separate storage key.
        String encode() {
            StringBuilder s = new StringBuilder();
            s.append(on ? 1 : 0).append(',').append(zones ? 1 : 0).append(',')
                    .append(mode).append(',').append(rgb).append(',').append(brightness)
                    .append(',').append(speed);
            for (int c : colors) s.append(',').append(c);
            return s.toString();
        }

        static Scene decode(String value) {
            if (value == null) return null;
            String[] fields = value.split(",", -1);
            if (fields.length != 12) return null;
            int[] n = new int[12];
            try {
                for (int i = 0; i < n.length; i++) n[i] = Integer.parseInt(fields[i]);
            } catch (NumberFormatException invalid) {
                return null;
            }
            if ((n[0] & ~1) != 0 || (n[1] & ~1) != 0 || n[4] < 2 || n[4] > 100
                    || n[5] < 0 || n[5] > 100) return null;
            Scene scene = new Scene();
            scene.on = n[0] == 1;
            scene.zones = n[1] == 1;
            scene.mode = n[2];
            scene.rgb = n[3] | 0xff000000;
            scene.brightness = n[4];
            scene.speed = n[5];
            for (int i = 0; i < 6; i++) scene.colors[i] = n[i + 6] | 0xff000000;
            if (effectName(scene.mode, scene.zones) == null) return null;
            return scene;
        }

        /** Shared by the effect picker and the saved profile list. */
        static String effectName(int mode, boolean zones) {
            switch (mode) {
                case 0: return L.s("Solid", "Fixe");
                case 1: return L.s("Breathing", "Respiration");
                case 4: return L.s("Alternating breathing", "Respiration alternée");
                case 5: return L.s("Circular breathing", "Respiration circulaire");
                case 6: return "Flash";
                case 9: return L.s("Alternating flash", "Flash alterné");
                case 10: return L.s("Circular flash", "Flash circulaire");
                case 18: return L.s("Clock", "Horloge");
                case 19: return zones ? L.s("Clock 2", "Horloge 2") : null;
                case 3: return zones ? null : L.s("Seven colors", "Sept couleurs");
                case 16: return zones ? null : L.s("Neon", "Néon");
                case 20: return zones ? null : L.s("Motherboard", "Carte mère");
                case 21: return zones ? null : L.s("Multicolor clock", "Horloge multicolore");
                case 22: return zones ? null : L.s("Multicolor flow", "Flux multicolore");
                default: return zones ? null : LiveEffects.name(mode);
            }
        }

        private String summary() {
            if (mode == 20) return effectName(mode, zones);
            if (!on) return L.s("Lights off", "Éclairage éteint");
            String group = zones ? "6 zones · " : LiveEffects.valid(mode) ? "Studio · " : "";
            return group + effectName(mode, zones) + " · " + brightness + L.s("%", " %");
        }
    }

    private static final int BG = 0xff0b1119, PANEL = 0xff141f2c, MINT = 0xff61e5cf;
    private static final int TEXT = 0xfff4f8fc, MUTED = 0xffb5c3d0, RED = 0xffffa69f;
    private final Activity activity;
    private final Scene snapshot;
    private final Consumer<Scene> onSelected;
    private final SharedPreferences preferences;
    private final LinearLayout content;
    private final AlertDialog dialog;

    public static void show(Activity activity, Scene current, Consumer<Scene> onSelected) {
        LightProfiles library = new LightProfiles(activity, current, onSelected);
        library.refresh();
        library.open(library.dialog, BG);
    }

    private LightProfiles(Activity a, Scene current, Consumer<Scene> selected) {
        activity = a;
        snapshot = current.copy();
        onSelected = selected;
        preferences = a.getSharedPreferences("light_profiles_v1", Activity.MODE_PRIVATE);
        ScrollView scroll = new ScrollView(a);
        content = column(18, 18);
        scroll.addView(content);
        dialog = new AlertDialog.Builder(a).setView(scroll).setNegativeButton(L.s("Close", "Fermer"), null).create();
    }

    private static Scene preset(int mode, int rgb, int brightness, int speed) {
        Scene scene = new Scene();
        scene.mode = mode;
        scene.rgb = rgb;
        scene.brightness = brightness;
        scene.speed = speed;
        return scene;
    }

    private void palette(String name, int mode, int speed, int brightness, int... colors) {
        Scene s = preset(mode,colors[0],brightness,speed);
        s.zones = true;
        s.colors = colors;
        row(name,s,false);
    }

    private void refresh() {
        content.removeAllViews();
        content.addView(label(L.s("My profiles", "Mes profils"), 23, TEXT, true));
        TextView hint = label(L.s("Load a profile to preview it, then use the main button to apply it.",
                "Charge un profil pour le prévisualiser. Utilise ensuite le bouton principal pour l’envoyer."),
                14, MUTED, false);
        hint.setPadding(0, dp(6), 0, dp(14));
        content.addView(hint);
        TextView save = label(L.s("Save current settings", "Enregistrer le réglage actuel"), 15, BG, true);
        save.setGravity(Gravity.CENTER);
        save.setMinHeight(dp(48));
        save.setPadding(dp(8), dp(6), dp(8), dp(6));
        save.setBackground(ripple(MINT));
        save.setOnClickListener(v -> askName());
        content.addView(save);

        Map<String, ?> stored = preferences.getAll();
        ArrayList<String> names = new ArrayList<>(stored.keySet());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        if (!names.isEmpty()) section(L.s("On this phone", "Sur ce téléphone"));
        for (String name : names) {
            Object value = stored.get(name);
            row(name, value instanceof String ? Scene.decode((String) value) : null, true);
        }
        section(L.s("Presets", "Préréglages"));
        row(L.s("Polar Mint", "Menthe polaire"), preset(0, MINT, 80, 50), false);
        row(L.s("Ember", "Braise"), preset(1, 0xffff713b, 55, 22), false);
        Scene aurora = preset(5, 0xff51efba, 85, 38);
        aurora.zones = true;
        aurora.colors = new int[] {0xff51efba, 0xff37d9f9, 0xff508fff,
                0xff9967fa, 0xffdd85ff, 0xff63c2fa};
        row(L.s("Dawn", "Aurore"), aurora, false);
        row(L.s("Midnight", "Minuit"), preset(0, 0xff658bff, 18, 50), false);
        section(L.s("Runs on the case · no phone needed", "Sur le boîtier · sans téléphone après envoi"));
        palette(L.s("Eclipse", "Éclipse"), 19, 33, 75, 0xff8534ff,0xffff5d23,0xff3817b6,0xffff9722,0xffff4726,0xffffdfa1);
        palette(L.s("Lagoon", "Lagon"), 5, 28, 72, 0xff41ffca,0xff00c8ee,0xff1d47cd,0xff19baff,0xff1077df,0xffbbffed);
        palette(L.s("Dusk", "Crépuscule"), 4, 20, 80, 0xff641edd,0xffff762c,0xffb028fa,0xffff375f,0xffef3070,0xffffd063);
        palette("Glacier", 18, 46, 86, 0xffc6fcff,0xff3989fc,0xff03dbf3,0xff5d54f3,0xff3f69b4,0xffeffcff);
    }

    private void row(String name, Scene scene, boolean editable) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(shape(PANEL));
        LinearLayout entry = column(13, 11);
        entry.addView(label(name, 16, TEXT, true));
        entry.addView(label(scene == null ? L.s("Couldn’t read this profile", "Profil illisible") : scene.summary(), 13, MUTED, false));
        row.addView(entry, new LinearLayout.LayoutParams(0, -2, 1));
        if (scene != null) {
            if (scene.on && scene.mode != 20) {
                LinearLayout strip = new LinearLayout(activity);
                int[] colors = scene.zones ? scene.colors : LiveEffects.valid(scene.mode) ?
                        LiveSequence.colors(scene,0) : new int[] {scene.rgb};
                for (int c : colors) {
                    View swatch = new View(activity);
                    swatch.setBackground(shape(c));
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(6), 1);
                    p.setMarginEnd(dp(2));
                    strip.addView(swatch, p);
                }
                strip.setPadding(0, dp(7), 0, 0);
                entry.addView(strip);
            }
            entry.setBackground(ripple(PANEL));
            entry.setFocusable(true);
            entry.setContentDescription(L.s("Load ", "Charger ") + name + ", " + scene.summary());
            entry.setOnClickListener(v -> {
                dialog.dismiss();
                onSelected.accept(scene.copy());
                toast(L.s("Profile loaded in the preview.", "Profil chargé dans l’aperçu."));
            });
        }
        if (editable) {
            ImageButton delete = new ImageButton(activity);
            delete.setImageResource(android.R.drawable.ic_menu_delete);
            delete.setColorFilter(MUTED);
            delete.setBackground(ripple(PANEL));
            delete.setContentDescription(L.s("Delete ", "Supprimer ") + name);
            delete.setOnClickListener(v -> confirm(name, true, null));
            row.addView(delete, dp(48), dp(48));
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(8);
        content.addView(row, p);
    }

    private void askName() {
        LinearLayout fields = column(20, 8);
        EditText name = new EditText(activity);
        name.setHint(L.s("Profile name", "Nom du profil"));
        name.setFilters(new InputFilter[] {new InputFilter.LengthFilter(36)});
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setSingleLine(true);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        fields.addView(name);
        fields.addView(label(snapshot.summary(), 14, MUTED, false));
        AlertDialog editor = new AlertDialog.Builder(activity).setTitle(L.s("Save a profile", "Enregistrer un profil"))
                .setView(fields).setPositiveButton(L.s("Save", "Enregistrer"), null)
                .setNegativeButton(L.s("Cancel", "Annuler"), null).create();
        editor.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        open(editor, PANEL);
        name.requestFocus();
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String key = name.getText().toString().trim();
            if (key.isEmpty()) {
                name.setError(L.s("Enter a profile name", "Donne un nom au profil"));
                return;
            }
            for (String existing : preferences.getAll().keySet()) {
                if (existing.equalsIgnoreCase(key)) {
                    confirm(existing, false, editor);
                    return;
                }
            }
            save(key, editor);
        });
        name.setOnEditorActionListener((v, action, event) ->
                action == EditorInfo.IME_ACTION_DONE && editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
    }

    private void confirm(String name, boolean deleting, AlertDialog editor) {
        String verb = deleting ? L.s("Delete", "Supprimer") : L.s("Replace", "Remplacer");
        AlertDialog confirmation = new AlertDialog.Builder(activity)
                .setTitle(verb + L.s(" “", " « ") + name + L.s("”?", " » ?"))
                .setMessage(deleting ? L.s("This will delete the profile from this phone.", "Le profil sera supprimé de ce téléphone.")
                        : L.s("The current settings will replace the saved profile.", "Le réglage actuel remplacera le profil enregistré."))
                .setNegativeButton(L.s("Cancel", "Annuler"), null)
                .setPositiveButton(verb, (d, which) -> {
                    if (deleting) {
                        preferences.edit().remove(name).apply();
                        refresh();
                        toast(L.s("Profile deleted", "Profil supprimé"));
                    } else {
                        save(name, editor);
                    }
                }).create();
        open(confirmation, PANEL);
        confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(RED);
    }

    private void save(String name, AlertDialog editor) {
        preferences.edit().putString(name, snapshot.encode()).apply();
        editor.dismiss();
        refresh();
        toast(L.s("Profile saved on this phone", "Profil enregistré sur ce téléphone"));
    }

    private void open(AlertDialog d, int color) {
        d.getWindow().setBackgroundDrawable(shape(color));
        d.show();
        d.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(MINT);
        if (d.getButton(AlertDialog.BUTTON_POSITIVE) != null)
            d.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(MINT);
    }

    private void section(String title) {
        TextView text = label(title, 14, MINT, true);
        text.setPadding(0, dp(18), 0, 0);
        content.addView(text);
    }

    private LinearLayout column(int horizontal, int vertical) {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(horizontal), dp(vertical), dp(horizontal), dp(vertical));
        return column;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(12));
        return shape;
    }

    private RippleDrawable ripple(int color) {
        return new RippleDrawable(ColorStateList.valueOf(0x3374a9cb), shape(color), null);
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show();
    }
}
