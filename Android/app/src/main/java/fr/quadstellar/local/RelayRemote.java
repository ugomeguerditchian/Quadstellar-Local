package fr.quadstellar.local;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Network;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static fr.quadstellar.local.Controls.*;

/** Interface du relais Windows. Un seul échange explicite à la fois, sans écoute en arrière-plan. */
final class RelayRemote {
    private static final String IP="pc.ip", PIN="pc.sha256", TOKEN="pc.token", MAC="pc.mac", USE="pc.use";
    private enum Action {
        PAIR("pair"), APPLY("apply"), STATUS("status"), MOVE("status"), ENABLE("status"),
        STOP("stop"), LOCAL("stop");
        final String op;
        Action(String op) { this.op=op; }
    }

    private final MainActivity host;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final SecureRandom random=new SecureRandom();
    private AlertDialog dialog;
    private LinearLayout body;
    private ScrollView scroll;
    private Action busy;
    private boolean destroyed, editing, warning, offerLocal;
    private String check="", message="", candidate="";

    RelayRemote(MainActivity host) { this.host=host; }

    private String stored(String key) { return host.prefs.getString(key,""); }

    boolean paired() {
        return RelayClient.validIp(stored(IP)) && stored(PIN).matches("[A-F0-9]{64}")
                && stored(TOKEN).matches("[A-F0-9]{64}") && stored(MAC).matches("(?i)[a-f0-9]{12}");
    }

    boolean enabled() { return host.prefs.getBoolean(USE,false) && paired(); }

    void destroy() {
        destroyed=true;
        if(dialog!=null) dialog.dismiss();
        worker.shutdownNow();
    }

    private boolean alive() { return !destroyed && !host.isDestroyed() && !host.isFinishing(); }

    void open() {
        if(!alive() || dialog!=null) return;
        editing=false;
        candidate="";
        scroll=new ScrollView(host);
        body=host.stack();
        if(android.os.Build.VERSION.SDK_INT>=29)
            body.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        host.pad(body,19,17);
        scroll.addView(body,FULL,AUTO);
        dialog=new AlertDialog.Builder(host).setView(scroll).setNegativeButton("Fermer",null).create();
        dialog.setOnDismissListener(d->{ dialog=null; body=null; scroll=null; });
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(host.shape(BG,22));
        // The content is populated after show(). Android initially sees no text editor.
        dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        render();
    }

    private TextView label(LinearLayout on,String text,int size,int color,int margin) {
        return host.add(on,host.text(text,size,color,color==INK||color==MINT),margin);
    }

    private void button(String text,boolean primary,Runnable event) {
        host.add(body,host.btn(text,primary?BG:INK,primary?MINT:LINE,event),10);
    }

    private EditText field(String title,String hint,String value,boolean hex) {
        label(body,title,14,SUB,15);
        EditText box=new EditText(host);
        box.setSingleLine(true);
        box.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                |(hex?InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS:InputType.TYPE_TEXT_VARIATION_URI));
        box.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
        box.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI
                |(hex||editing?EditorInfo.IME_ACTION_DONE:EditorInfo.IME_ACTION_NEXT));
        box.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        box.setSaveEnabled(false);
        box.setContentDescription(title);
        box.setHint(hint);
        box.setHintTextColor(SUB);
        box.setTextColor(INK);
        box.setTypeface(Typeface.MONOSPACE);
        box.setTextSize(hex?14:16);
        box.setBackground(host.shape(PANEL,12));
        box.setMinHeight(host.dp(49));
        host.pad(box,12,10);
        box.setText(value);
        box.setSelection(value.length());
        return host.add(body,box,6);
    }

    private void render() {
        if(dialog==null || !alive()) return;
        host.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(body.getWindowToken(),0);
        body.removeAllViews();
        scroll.scrollTo(0,0);
        label(body,"Relais Windows",23,INK,0);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText(busy==null?"Fermer":"Masquer");
        if(busy==Action.PAIR) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(busy!=null) {
            if(busy==Action.PAIR) {
                label(body,"Vérifie le code sur le PC",17,INK,17);
                TextView code=label(body,check,32,MINT,14);
                code.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
                code.setLetterSpacing(0.13f);
                code.setGravity(Gravity.CENTER);
                code.setBackground(host.shape(TINT,14));
                host.pad(code,4,16);
                label(body,"Accepte la demande sous 45 secondes seulement si les six chiffres correspondent. Sinon, refuse-la sur le PC.",15,SUB,14);
            } else label(body,busy==Action.STOP||busy==Action.LOCAL?
                    "Arrêt de l’animation sur le PC…":"Échange avec le PC…",15,SUB,14);
            ProgressBar bar=new ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(true);
            bar.setIndeterminateTintList(ColorStateList.valueOf(MINT));
            host.add(body,bar,18);
            return;
        }
        if(!message.isEmpty()) {
            TextView detail=label(body,message,14,warning?WARN:MINT,12);
            detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }
        if(!paired()) pairing();
        else if(editing) changeIp();
        else settings();
    }

    private String prerequisite() {
        if(host.live!=null) return "Arrête le direct sur le téléphone avant d’associer le PC.";
        if(host.activeWifi()==null) return "Connecte le téléphone au même réseau local que le PC, en Wi-Fi sans VPN.";
        if(host.device==null) return "Connecte d’abord le Quadstellar au téléphone pour identifier le boîtier à partager.";
        if(!host.onCurrentWifi()) return "Actualise la connexion au boîtier avant de l’associer au PC.";
        if(host.device.lightCount!=6) return "Le relais nécessite un boîtier avec six zones d’éclairage.";
        if(!RelayClient.validIp(host.device.ip)) return "Le boîtier doit avoir une adresse IPv4 privée.";
        return null;
    }

    private void pairing() {
        label(body,"Le PC peut continuer les animations quand tu fermes l’application. Garde le relais ouvert sous Windows.",15,SUB,10);
        String issue=prerequisite();
        if(issue!=null) {
            label(body,issue,15,WARN,16);
            if(host.live==null && host.activeWifi()!=null)
                button(host.device==null?"Connecter le boîtier":"Vérifier le boîtier",true,()->{
                    dialog.dismiss(); host.connection();
                });
            else button("Vérifier à nouveau",false,this::render);
            return;
        }
        label(body,"Recopie l’adresse et le code affichés par le relais Windows.",15,INK,16);
        EditText ip=field("Adresse IPv4 du PC","192.168.1.20",candidate,false);
        EditText code=field("Code du PC · 20 caractères","ABCD 1234 E5F6 7890 ABCD","",true);
        label(body,"La demande partage avec ce PC l’identifiant local de l’application et les adresses du boîtier. Après validation, il pourra piloter les LED. Le mot de passe Wi-Fi reste privé.",14,SUB,14);
        button("Demander l’association",true,()->{
            String addr=ip.getText().toString().trim();
            String pin=RelayClient.normalizePin(code.getText().toString());
            if(!checkIp(ip,addr)) return;
            if(!pin.matches("[A-F0-9]{20}")) {
                code.setError("Recopie les cinq groupes de quatre caractères, de 0 à 9 et de A à F.");
                code.requestFocus(); return;
            }
            String error=prerequisite();
            if(error!=null) { host.say(error); render(); return; }
            candidate=addr;
            code.getText().clear();
            send(Action.PAIR,addr,pin,null);
        });
    }

    private boolean checkIp(EditText box,String value) {
        if(RelayClient.validIp(value) && (host.device==null || !value.equals(host.device.ip))) return true;
        box.setError("Saisis l’IPv4 privée du PC, différente de celle du boîtier.");
        box.requestFocus(); return false;
    }

    private void changeIp() {
        label(body,"La nouvelle adresse ne sera enregistrée qu’après vérification du certificat complet du même PC.",15,SUB,12);
        EditText box=field("Adresse IPv4 du PC","192.168.1.20",candidate,false);
        button("Vérifier et enregistrer",true,()->{
            String addr=box.getText().toString().trim();
            if(!checkIp(box,addr)) return;
            candidate=addr;
            send(Action.MOVE,addr,stored(PIN),null);
        });
        button("Annuler",false,()->{ editing=false; message=""; render(); });
    }

    private void settings() {
        boolean pc=enabled();
        LinearLayout info=host.panel(body,14);
        label(info,pc?"Éclairage piloté par le PC":"Éclairage piloté par le téléphone",16,INK,0);
        label(info,"PC   "+stored(IP)+"\nBoîtier   "+stored(MAC),14,SUB,8);
        if(offerLocal && pc) {
            label(body,"L’arrêt n’est pas confirmé. Le PC pourrait continuer à envoyer des couleurs. Coupe l’animation sous Windows pour éviter un conflit.",14,WARN,12);
            button("Revenir au téléphone quand même",false,()->local(false));
        }
        button("Vérifier l’état du PC",true,()->request(Action.STATUS));
        button("Arrêter l’animation du PC",false,()->request(Action.STOP));
        button(pc?"Revenir au téléphone":"Activer le relais PC",false,
                ()->request(pc?Action.LOCAL:Action.ENABLE));
        label(body,pc?"Revenir au téléphone demande d’abord au PC d’arrêter son animation. Les ventilateurs et les volets restent sous le contrôle du téléphone."
                :"L’activation vérifie la connexion et conserve la scène actuelle du PC.",14,SUB,13);
        host.chooser(body,"Adresse du PC","Modifier",()->{
            editing=true; candidate=stored(IP); message=""; render();
        });
        host.rule(body);
        host.add(body,host.btn("Oublier ce PC",WARN,BG,()->host.confirm("Oublier ce PC ?",
                "Les données d’association seront effacées sur ce téléphone. Le relais peut continuer à fonctionner. Arrête l’animation et dissocie aussi le téléphone dans l’application Windows.",
                "Oublier",this::forget)),4);
    }

    private void forget() {
        if(busy!=null || !alive()) return;
        host.prefs.edit().remove(PIN).remove(IP).remove(TOKEN).remove(MAC).remove(USE).apply();
        offerLocal=false; candidate=""; editing=false;
        update("PC oublié sur ce téléphone. Dissocie-le aussi sous Windows.",false,true);
    }

    private void local(boolean stopped) {
        host.prefs.edit().putBoolean(USE,false).apply();
        offerLocal=false;
        update(stopped?"Relais arrêté. Éclairage piloté par le téléphone."
                :"Téléphone réactivé. Vérifie que le PC a cessé ses envois.",!stopped,true);
    }

    private void request(Action action) {
        if(paired()) send(action,stored(IP),stored(PIN),null);
    }

    void apply(LightProfiles.Scene scene) {
        if(!enabled() || scene==null || !alive()) return;
        send(Action.APPLY,stored(IP),stored(PIN),scene.encode());
    }

    private String newToken() {
        byte[] bytes=new byte[32];
        random.nextBytes(bytes);
        String value=RelayClient.hex(bytes);
        Arrays.fill(bytes,(byte)0);
        return value;
    }

    private void send(Action action,String ip,String pin,String scene) {
        if(!alive()) return;
        if(busy!=null) { host.say("Échange avec le PC déjà en cours."); return; }
        boolean pair=action==Action.PAIR;
        if(pair && paired()) return;
        if(!pair && (!paired() || !pin.matches("[A-F0-9]{64}"))) return;
        QuadTransport.Device current=host.device;
        if(action==Action.ENABLE || action==Action.APPLY || pair) {
            if(host.live!=null) { host.say("Arrête d’abord le direct du téléphone."); return; }
            if(!pair && current!=null && !current.mac.equalsIgnoreCase(stored(MAC))) {
                update("Ce PC est associé à un autre boîtier. Vérifie le contrôleur sélectionné.",true,false);
                return;
            }
        }
        Network wifi=host.activeWifi();
        if(wifi==null) { fail(action,"Connecte-toi au Wi-Fi du PC, sans VPN."); return; }
        String token=pair?newToken():stored(TOKEN);
        String mac=pair?current.mac:stored(MAC);
        JSONObject data=new JSONObject();
        try {
            data.put("v",1).put("op",action.op).put("token",token);
            if(pair) {
                check=String.format(Locale.ROOT,"%06d",random.nextInt(1_000_000));
                data.put("id",host.installation()).put("mac",mac).put("ip",current.ip).put("check",check);
            } else if(action==Action.APPLY) {
                data.put("scene",scene);
                if(current!=null && host.onCurrentWifi() && RelayClient.validIp(current.ip))
                    data.put("mac",mac).put("ip",current.ip);
            }
        } catch(JSONException invalid) { fail(action,"Commande du relais invalide."); return; }
        busy=action;
        render();
        worker.execute(()->{
            try {
                RelayClient.Result result=RelayClient.exchange(wifi,ip,pin,data,pair?60000:9000);
                JSONObject r=result.response;
                if(!(r.opt("ok") instanceof Boolean) || !(r.opt("playing") instanceof Boolean)
                        || !(r.opt("text") instanceof String)) throw new IOException();
                boolean ok=r.optBoolean("ok"), playing=r.optBoolean("playing");
                String text=r.optString("text").replaceAll("[\\p{Cntrl}]+"," ").trim();
                String reply=text.length()>200?text.substring(0,200)+"…":text;
                host.runOnUiThread(()->{
                    if(!alive()) return;
                    if(!ok || (playing && (action==Action.STOP||action==Action.LOCAL))) {
                        fail(action,!ok && !reply.isEmpty()?reply:"Le PC n’a pas confirmé la commande.");
                        return;
                    }
                    busy=null; check=""; offerLocal=false;
                    switch(action) {
                        case PAIR:
                            // The user can hide the dialog and start a local animation while waiting.
                            boolean activate=host.live==null && (host.device==null ||
                                    mac.equalsIgnoreCase(host.device.mac));
                            host.prefs.edit().putString(IP,ip).putString(PIN,result.fingerprint)
                                    .putString(TOKEN,token).putString(MAC,mac).putBoolean(USE,activate).apply();
                            update(activate?"PC associé. Les prochains éclairages passeront par le relais."
                                    :"PC associé. Active le relais quand le téléphone aura fini le direct sur le bon boîtier.",
                                    !activate,true);
                            break;
                        case MOVE:
                            host.prefs.edit().putString(IP,ip).apply();
                            editing=false; update("Adresse vérifiée et enregistrée.",false,false); break;
                        case ENABLE:
                            if(host.live!=null || (host.device!=null && !host.device.mac.equalsIgnoreCase(mac))) {
                                update("Contrôle local en cours ou boîtier modifié. Relais laissé en pause.",true,false);
                                break;
                            }
                            host.prefs.edit().putBoolean(USE,true).apply();
                            update("Relais Windows activé.",false,true); break;
                        case LOCAL: local(true); break;
                        case STATUS:
                            update((playing?"Animation en cours.":"Aucune animation en cours.")+" "+reply,false,false);
                            break;
                        default: update(reply.isEmpty()?"Commande acceptée par le PC.":reply,false,false);
                    }
                });
            } catch(RelayClient.PinException mismatch) {
                postFailure(action,pair?"Code incorrect ou certificat expiré. Vérifie le code du PC."
                        :"Identité du PC non vérifiée. Vérifie l’adresse et le certificat sous Windows.");
            } catch(SocketTimeoutException timeout) {
                postFailure(action,pair?"Demande expirée. Vérifie l’association sous Windows avant de réessayer."
                        :"Pas de réponse du PC. Vérifie son état avant de réessayer.");
            } catch(IOException | RuntimeException unavailable) {
                postFailure(action,"PC inaccessible ou réponse invalide. Vérifie l’adresse et le relais Windows.");
            }
        });
    }

    private void postFailure(Action action,String reason) {
        host.runOnUiThread(()->{ if(alive()) fail(action,reason); });
    }

    private void fail(Action action,String reason) {
        busy=null;
        check="";
        offerLocal=action==Action.LOCAL;
        update(reason,true,false);
    }

    private void update(String text,boolean error,boolean redraw) {
        message=text.trim(); warning=error;
        host.lastEvent=message;
        if(redraw) host.redraw(); else host.status();
        if(dialog==null) host.say(message);
        else render();
    }
}
