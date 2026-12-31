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

/** Desktop relay UI. One user-initiated exchange at a time, no background listener. */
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
        dialog=new AlertDialog.Builder(host).setView(scroll).setNegativeButton(L.s("Close", "Fermer"),null).create();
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
        label(body,L.s("Desktop relay", "Relais PC"),23,INK,0);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText(busy==null?L.s("Close", "Fermer"):L.s("Hide", "Masquer"));
        if(busy==Action.PAIR) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(busy!=null) {
            if(busy==Action.PAIR) {
                label(body,L.s("Check the code on your PC", "Vérifie le code sur le PC"),17,INK,17);
                TextView code=label(body,check,32,MINT,14);
                code.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
                code.setLetterSpacing(0.13f);
                code.setGravity(Gravity.CENTER);
                code.setBackground(host.shape(TINT,14));
                host.pad(code,4,16);
                label(body,L.s("Approve the request on your PC within 45 seconds only if all six digits match. Otherwise, decline it.",
                        "Accepte la demande sous 45 secondes seulement si les six chiffres correspondent. Sinon, refuse-la sur le PC."),15,SUB,14);
            } else label(body,busy==Action.STOP||busy==Action.LOCAL?
                    L.s("Stopping the animation on your PC…", "Arrêt de l’animation sur le PC…"):L.s("Contacting your PC…", "Échange avec le PC…"),15,SUB,14);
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
        if(host.live!=null) return L.s("Stop live playback on your phone before pairing your PC.",
                "Arrête le direct sur le téléphone avant d’associer le PC.");
        if(host.activeWifi()==null) return L.s("Connect your phone to the same local network as your PC over Wi-Fi, with the VPN off.",
                "Connecte le téléphone au même réseau local que le PC, en Wi-Fi sans VPN.");
        if(host.device==null) return L.s("Connect your phone to your Quadstellar first to select the case to share.",
                "Connecte d’abord le Quadstellar au téléphone pour identifier le boîtier à partager.");
        if(!host.onCurrentWifi()) return L.s("Refresh your case connection before pairing the PC.",
                "Actualise la connexion au boîtier avant de l’associer au PC.");
        if(host.device.lightCount!=6) return L.s("The relay requires a case with six lighting zones.",
                "Le relais nécessite un boîtier avec six zones d’éclairage.");
        if(!RelayClient.validIp(host.device.ip)) return L.s("The case needs a private IPv4 address.",
                "Le boîtier doit avoir une adresse IPv4 privée.");
        return null;
    }

    private void pairing() {
        label(body,L.s("Your PC can keep animations running after you close this app. Keep the desktop relay running.",
                "Le PC peut continuer les animations quand tu fermes l’application. Garde le relais ouvert sur le PC."),15,SUB,10);
        String issue=prerequisite();
        if(issue!=null) {
            label(body,issue,15,WARN,16);
            if(host.live==null && host.activeWifi()!=null)
                button(host.device==null?L.s("Connect my case", "Connecter le boîtier"):L.s("Check my case", "Vérifier le boîtier"),true,()->{
                    dialog.dismiss(); host.connection();
                });
            else button(L.s("Check again", "Vérifier à nouveau"),false,this::render);
            return;
        }
        label(body,L.s("Enter the address and code shown on your PC.",
                "Recopie l’adresse et le code affichés sur le PC."),15,INK,16);
        EditText ip=field(L.s("PC IPv4 address", "Adresse IPv4 du PC"),"192.168.1.20",candidate,false);
        EditText code=field(L.s("PC code · 20 characters", "Code du PC · 20 caractères"),"ABCD 1234 E5F6 7890 ABCD","",true);
        label(body,L.s("Your PC receives the app’s local ID, the case’s addresses, firmware version and number of fan groups. Once you approve, the PC can control the case. Your Wi-Fi password stays private.",
                "Le PC reçoit l’identifiant local de l’application, les adresses du boîtier, la version du micrologiciel et le nombre de groupes de ventilateurs. Après validation, il peut piloter le boîtier. Le mot de passe Wi-Fi reste privé."),14,SUB,14);
        button(L.s("Request pairing", "Demander l’association"),true,()->{
            String addr=ip.getText().toString().trim();
            String pin=RelayClient.normalizePin(code.getText().toString());
            if(!checkIp(ip,addr)) return;
            if(!pin.matches("[A-F0-9]{20}")) {
                code.setError(L.s("Enter the five groups of four characters, using 0–9 and A–F.",
                        "Recopie les cinq groupes de quatre caractères, de 0 à 9 et de A à F."));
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
        box.setError(L.s("Enter your PC’s private IPv4 address. It must differ from the case address.",
                "Saisis l’IPv4 privée du PC, différente de celle du boîtier."));
        box.requestFocus(); return false;
    }

    private void changeIp() {
        label(body,L.s("The app will save the new address after verifying that the full certificate matches your paired PC.",
                "La nouvelle adresse ne sera enregistrée qu’après vérification du certificat complet du même PC."),15,SUB,12);
        EditText box=field(L.s("PC IPv4 address", "Adresse IPv4 du PC"),"192.168.1.20",candidate,false);
        button(L.s("Verify and save", "Vérifier et enregistrer"),true,()->{
            String addr=box.getText().toString().trim();
            if(!checkIp(box,addr)) return;
            candidate=addr;
            send(Action.MOVE,addr,stored(PIN),null);
        });
        button(L.s("Cancel", "Annuler"),false,()->{ editing=false; message=""; render(); });
    }

    private void settings() {
        boolean pc=enabled();
        LinearLayout info=host.panel(body,14);
        label(info,pc?L.s("Your PC controls the lights", "Éclairage piloté par le PC"):L.s("Your phone controls the lights", "Éclairage piloté par le téléphone"),16,INK,0);
        label(info,"PC   "+stored(IP)+L.s("\nCase   ", "\nBoîtier   ")+stored(MAC),14,SUB,8);
        if(offerLocal && pc) {
            label(body,L.s("Your PC hasn’t confirmed that playback stopped. Stop the animation on your PC to avoid conflicting commands.",
                    "L’arrêt n’est pas confirmé. Le PC pourrait continuer à envoyer des couleurs. Coupe l’animation sur le PC pour éviter un conflit."),14,WARN,12);
            button(L.s("Switch to phone anyway", "Revenir au téléphone quand même"),false,()->local(false));
        }
        button(L.s("Check PC status", "Vérifier l’état du PC"),true,()->request(Action.STATUS));
        button(L.s("Stop PC animation", "Arrêter l’animation du PC"),false,()->request(Action.STOP));
        button(pc?L.s("Switch to phone", "Revenir au téléphone"):L.s("Enable desktop relay", "Activer le relais PC"),false,
                ()->request(pc?Action.LOCAL:Action.ENABLE));
        label(body,pc?L.s("Switching back to your phone asks the PC to stop playback first. You can still adjust fans and vents from your phone.",
                "Revenir au téléphone demande d’abord au PC d’arrêter son animation. Tu peux toujours régler les ventilateurs et les volets depuis ton téléphone.")
                :L.s("Enabling the relay checks the connection and keeps the current PC scene playing.",
                        "L’activation vérifie la connexion et conserve la scène actuelle du PC."),14,SUB,13);
        host.chooser(body,L.s("PC address", "Adresse du PC"),L.s("Edit", "Modifier"),()->{
            editing=true; candidate=stored(IP); message=""; render();
        });
        host.rule(body);
        host.add(body,host.btn(L.s("Forget this PC", "Oublier ce PC"),WARN,BG,()->host.confirm(L.s("Forget this PC?", "Oublier ce PC ?"),
                L.s("This removes pairing data from your phone. The relay may keep running. Stop playback and unpair the phone on your PC too.",
                        "Les données d’association seront effacées sur ce téléphone. Le relais peut continuer à fonctionner. Arrête l’animation et dissocie aussi le téléphone dans l’application du PC."),
                L.s("Forget", "Oublier"),this::forget)),4);
    }

    private void forget() {
        if(busy!=null || !alive()) return;
        host.prefs.edit().remove(PIN).remove(IP).remove(TOKEN).remove(MAC).remove(USE).apply();
        offerLocal=false; candidate=""; editing=false;
        update(L.s("PC removed from this phone. Remember to unpair the phone on your PC too.",
                "PC oublié sur ce téléphone. Dissocie aussi le téléphone sur le PC."),false,true);
    }

    private void local(boolean stopped) {
        host.prefs.edit().putBoolean(USE,false).apply();
        offerLocal=false;
        update(stopped?L.s("Relay stopped. Your phone controls the lights.",
                "Relais arrêté. Éclairage piloté par le téléphone.")
                :L.s("Phone control restored. Check that the PC has stopped sending commands.",
                        "Téléphone réactivé. Vérifie que le PC a cessé ses envois."),!stopped,true);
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
        if(busy!=null) { host.say(L.s("Already contacting your PC.", "Échange avec le PC déjà en cours.")); return; }
        boolean pair=action==Action.PAIR;
        if(pair && paired()) return;
        if(!pair && (!paired() || !pin.matches("[A-F0-9]{64}"))) return;
        QuadTransport.Device current=host.device;
        if(action==Action.ENABLE || action==Action.APPLY || pair) {
            if(host.live!=null) { host.say(L.s("Stop live playback on your phone first.", "Arrête d’abord le direct du téléphone.")); return; }
            if(!pair && current!=null && !current.mac.equalsIgnoreCase(stored(MAC))) {
                update(L.s("This PC is paired with another case. Check which controller is selected.",
                        "Ce PC est associé à un autre boîtier. Vérifie le contrôleur sélectionné."),true,false);
                return;
            }
        }
        Network wifi=host.activeWifi();
        if(wifi==null) { fail(action,L.s("Join your PC’s local network over Wi-Fi with the VPN off.",
                "Connecte-toi au Wi-Fi du PC, sans VPN.")); return; }
        String token=pair?newToken():stored(TOKEN);
        String mac=pair?current.mac:stored(MAC);
        JSONObject data=new JSONObject();
        try {
            data.put("v",1).put("op",action.op).put("token",token).put("lang", L.fr()?"fr":"en");
            if(pair) {
                check=String.format(Locale.ROOT,"%06d",random.nextInt(1_000_000));
                data.put("id",host.installation()).put("mac",mac).put("ip",current.ip).put("check",check)
                        .put("fans",current.fanCount).put("firmware",current.firmware);
            } else if(action==Action.APPLY) {
                data.put("scene",scene);
                if(current!=null && host.onCurrentWifi() && RelayClient.validIp(current.ip))
                    data.put("mac",mac).put("ip",current.ip);
            }
        } catch(JSONException invalid) { fail(action,L.s("Invalid relay command.", "Commande du relais invalide.")); return; }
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
                String bounded=text.length()>200?text.substring(0,200)+"…":text;
                String reply=!L.fr() && !r.has("lang") ? legacyReply(bounded) : bounded;
                host.runOnUiThread(()->{
                    if(!alive()) return;
                    if(!ok || (playing && (action==Action.STOP||action==Action.LOCAL))) {
                        fail(action,!ok && !reply.isEmpty()?reply:L.s("The PC didn’t confirm the command.", "Le PC n’a pas confirmé la commande."));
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
                            update(activate?L.s("PC paired. New lighting commands will go through the relay.",
                                    "PC associé. Les prochains éclairages passeront par le relais.")
                                    :L.s("PC paired. Select the paired case and stop live playback on the phone before enabling the relay.",
                                            "PC associé. Active le relais quand le téléphone aura fini le direct sur le bon boîtier."),
                                    !activate,true);
                            break;
                        case MOVE:
                            host.prefs.edit().putString(IP,ip).apply();
                            editing=false; update(L.s("Address verified and saved.", "Adresse vérifiée et enregistrée."),false,false); break;
                        case ENABLE:
                            if(host.live!=null || (host.device!=null && !host.device.mac.equalsIgnoreCase(mac))) {
                                update(L.s("Local playback is active or the case has changed. The relay is still paused.",
                                        "Contrôle local en cours ou boîtier modifié. Relais laissé en pause."),true,false);
                                break;
                            }
                            host.prefs.edit().putBoolean(USE,true).apply();
                            update(L.s("Desktop relay enabled.", "Relais PC activé."),false,true); break;
                        case LOCAL: local(true); break;
                        case STATUS:
                            update((playing?L.s("Animation playing.", "Animation en cours."):L.s("No animation playing.", "Aucune animation en cours."))+" "+reply,false,false);
                            break;
                        default: update(reply.isEmpty()?L.s("PC accepted the command.", "Commande acceptée par le PC."):reply,false,false);
                    }
                });
            } catch(RelayClient.PinException mismatch) {
                postFailure(action,pair?L.s("Incorrect code or expired certificate. Check the code on your PC.",
                        "Code incorrect ou certificat expiré. Vérifie le code du PC.")
                        :L.s("Couldn’t verify the PC’s identity. Check the address and certificate on your PC.",
                                "Identité du PC non vérifiée. Vérifie l’adresse et le certificat sur le PC."));
            } catch(SocketTimeoutException timeout) {
                postFailure(action,pair?L.s("Request timed out. Check pairing on your PC before trying again.",
                        "Demande expirée. Vérifie l’association sur le PC avant de réessayer.")
                        :L.s("No response from your PC. Check its status before trying again.",
                                "Pas de réponse du PC. Vérifie son état avant de réessayer."));
            } catch(IOException | RuntimeException unavailable) {
                postFailure(action,L.s("PC unreachable or invalid response. Check the address and the desktop relay.",
                        "PC inaccessible ou réponse invalide. Vérifie l’adresse et le relais PC."));
            }
        });
    }

    // The 0.4.0 relay ignores lang and returns French status messages.
    private static String legacyReply(String text) {
        switch(text) {
            case "Recherche du réseau associé…": return "Looking for the paired network…";
            case "Réseau associé indisponible. Reconnexion automatique.": return "Paired network unavailable. Reconnecting automatically.";
            case "Téléphone associé. Vérification du boîtier…": return "Phone paired. Checking the case…";
            case "Connexion indisponible. Vérifie le réseau et le port TCP 45876.": return "Connection unavailable. Check your network and TCP port 45876.";
            case "Demande non reconnue.": return "Unrecognized request.";
            case "Le PC est occupé. Réessaie.": return "The PC is busy. Try again.";
            case "Relais hors ligne.": return "Relay offline.";
            case "Ouvre l’association dans l’application Windows.": return "Open the pairing screen in the Windows app.";
            case "Le PC et le boîtier doivent être sur le même sous-réseau local.": return "The PC and case must be on the same local subnet.";
            case "Demande expirée ou refusée sur le PC.": return "Request expired or declined on the PC.";
            case "Vérification du boîtier avant association…": return "Checking the case before pairing…";
            case "Boîtier sans réponse. Vérifie le réseau. Ne réinitialise pas le boîtier.": return "Case not responding. Check the network. Do not reset the case.";
            case "Téléphone associé. Le boîtier a répondu au PC.": return "Phone paired. The case responded to the PC.";
            case "Téléphone non associé. Vérifie la liaison dans Windows.": return "Phone not paired. Check pairing in Windows.";
            case "Effet inconnu ou incompatible.": return "Unknown or unsupported effect.";
            case "Le boîtier ne correspond pas au relais.": return "This case does not match the paired case.";
            case "Le PC n’a pas pu appliquer la commande. Vérifie la connexion au boîtier.": return "The PC could not apply the command. Check the connection to the case.";
            case "Impossible d’enregistrer la dissociation sur ce PC.": return "Could not save the pairing change on this PC.";
            case "Animation arrêtée sur le PC. Les dernières couleurs restent en place.": return "PC animation stopped. The last colors remain in place.";
            case "Le boîtier ne répond pas au PC. Vérifie son adresse depuis le téléphone.": return "The case is not responding to the PC. Check its address on your phone.";
            case "Effet transmis au boîtier.": return "Effect sent to the case.";
            case "Extinction transmise au boîtier.": return "Lights-off command sent to the case.";
            case "Boîtier hors ligne. Nouvel essai dans 10 s.": return "Case offline. Trying again in 10 seconds.";
            case "Boîtier connecté au PC.": return "Case connected to the PC.";
            default:
                String suffix=" en cours sur le PC.";
                if(text.endsWith(suffix)) {
                    String[] oldNames={"Boréale","Magma","Comète","Synthwave","Marée","Supernova",
                            "Prisme","Solstice","Duel","Nébuleuse","Réacteur","Perséides"};
                    for(int i=0;i<oldNames.length;i++)
                        if(text.equals(oldNames[i]+suffix)) return LiveEffects.name(100+i)+" is playing on the PC.";
                }
                return text;
        }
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
