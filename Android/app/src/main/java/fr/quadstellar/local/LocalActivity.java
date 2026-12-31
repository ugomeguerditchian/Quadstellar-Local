package fr.quadstellar.local;

import android.app.AlertDialog;
import android.content.*;
import android.net.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.io.IOException;

/** All operations use one queue bound to the Wi-Fi network selected by Android. */
abstract class LocalActivity extends Controls {
    private static final int PAIR=14;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    final List<TemperatureGraph.Point> history=new ArrayList<>();
    SharedPreferences prefs;
    QuadTransport.Device device;
    private String id;
    private Network network;
    private QuadTransport link;
    private boolean foreground, busy, pendingPair;
    boolean stale;
    private int generation;
    private long checkedAt;
    volatile LiveSequence live;
    String lastEvent="";
    abstract void status();
    abstract void redraw();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs=getSharedPreferences("local",MODE_PRIVATE);
        id=prefs.getString("installation",null);
        if(id==null) {
            id=UUID.randomUUID().toString().replace("-","");
            prefs.edit().putString("installation",id).apply();
        }
    }

    String installation() { return id; }
    boolean onCurrentWifi() {
        return device!=null && !stale && network!=null && network.equals(activeWifi());
    }

    Network activeWifi() {
        ConnectivityManager manager=getSystemService(ConnectivityManager.class);
        Network current=manager.getActiveNetwork();
        if(current==null) return null;
        NetworkCapabilities caps=manager.getNetworkCapabilities(current);
        if(caps==null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return null;
        return current;
    }

    private void choose(QuadTransport.Device target, Network wifi, QuadTransport session) {
        if(!wifi.equals(activeWifi())) { say(L.s("The network changed. Search again.", "Le réseau a changé. Relance la recherche.")); return; }
        generation++;
        network=wifi;
        link=session;
        history.clear();
        lastEvent=L.s("Case found on Wi-Fi.", "Boîtier trouvé sur le Wi-Fi.");
        accept(target);
        redraw();
        schedule(10000);
    }

    private void accept(QuadTransport.Device response) {
        device=response; stale=false; checkedAt=SystemClock.elapsedRealtime();
        if(response.freshTemperature) {
            history.add(new TemperatureGraph.Point(System.currentTimeMillis(),response.temperatureC));
            if(history.size()>360) history.remove(0);
        }
        status();
    }

    private void drop(String reason) {
        cancelDirect();
        generation++; link=null; device=null; network=null; busy=false; stale=false;
        ui.removeCallbacks(tick); history.clear(); lastEvent=reason; redraw();
    }

    private void schedule(long delay) {
        ui.removeCallbacks(tick);
        if(foreground && device!=null) ui.postDelayed(tick,delay);
    }

    private final Runnable tick=()->refresh(false);

    void refresh(boolean user) {
        if(device==null || !foreground) return;
        if(!network.equals(activeWifi())) { drop(L.s("The Wi-Fi network changed. Reconnect your case.",
                "Wi-Fi modifié. Reconnecte le boîtier.")); return; }
        if(busy) { if(user) say(L.s("Reading sensors…", "Lecture en cours…")); return; }
        busy=true;
        int ticket=generation;
        QuadTransport.Device target=device; QuadTransport session=link;
        io.execute(()->{
            try {
                QuadTransport.Device now=session.refresh(target);
                ui.post(()->{
                    if(ticket!=generation || isFinishing() || isDestroyed()) return;
                    busy=false;
                    if(stale || user) lastEvent=L.s("Readings updated.", "Mesures actualisées.");
                    accept(now);
                    schedule(10000);
                });
            } catch(IOException | RuntimeException e) {
                ui.post(()->{
                    if(ticket!=generation || isFinishing() || isDestroyed()) return;
                    busy=false; stale=true;
                    boolean wasLive=live!=null;
                    cancelDirect();
                    lastEvent=L.s("No response. Check the case’s Wi-Fi connection.",
                            "Pas de réponse. Vérifie le Wi-Fi du boîtier.");
                    if(wasLive) redraw(); else status();
                    schedule(10000);
                });
            }
        });
    }

    private final Runnable frameTick=()->pump(false);

    void startDirect(LightProfiles.Scene scene, double phase) {
        if(live!=null || device==null || !foreground) return;
        if(!network.equals(activeWifi())) { drop(L.s("The Wi-Fi network changed. Reconnect your case.",
                "Wi-Fi modifié. Reconnecte le boîtier.")); return; }
        if(busy) { say(L.s("Reading sensors. Try again in a moment.",
                "Lecture en cours. Réessaie dans un instant.")); return; }
        long now=SystemClock.elapsedRealtime();
        if(stale || now-checkedAt>30000) { refresh(true); say(L.s("Refresh the readings, then start live mode again.",
                "Actualise les mesures, puis relance le direct.")); return; }
        if(device.lightCount!=6) { alert(L.s("Live mode unavailable", "Direct indisponible"),L.s("This mode requires six lighting zones.", "Ce mode nécessite six zones d’éclairage.")); return; }
        live=new LiveSequence(scene,phase,now);
        lastEvent="";
        redraw();
        pump(true);
    }

    private void cancelDirect() {
        live=null;
        ui.removeCallbacks(frameTick);
    }

    void stopDirect(String message) {
        if(live==null) return;
        cancelDirect();
        lastEvent=message;
        redraw();
    }

    // Only one frame can be in flight. Temperature readings have priority.
    // Skip missed phases to avoid sending bursts of frames.
    private void pump(boolean first) {
        final LiveSequence run=live;
        if(run==null || !foreground || device==null) return;
        if(!network.equals(activeWifi())) { drop(L.s("Live mode stopped. The Wi-Fi network changed.",
                "Direct arrêté. Le réseau Wi-Fi a changé.")); return; }
        long now=SystemClock.elapsedRealtime();
        if(stale || now-checkedAt>30000) {
            stopDirect(L.s("Live mode stopped. Check the connection to your case.",
                    "Direct arrêté. Vérifie la connexion au boîtier."));
            refresh(false);
            return;
        }
        if(!run.reserve(now,busy)) { ui.postDelayed(frameTick,50); return; }
        QuadTransport.Device target=device;
        QuadTransport session=link;
        Network wifi=network;
        io.execute(()->{
            try {
                if(live!=run) return;
                if(!wifi.equals(activeWifi())) throw new IOException();
                if(first) {
                    session.send(target,QuadProtocol.control(id,target.mac,System.currentTimeMillis(),run.power()));
                    Thread.sleep(100);
                }
                if(live!=run) return;
                if(first && !wifi.equals(activeWifi())) throw new IOException();
                double phase=run.phaseAt(SystemClock.elapsedRealtime());
                byte[] command=QuadProtocol.control(id,target.mac,System.currentTimeMillis(),run.frame(phase));
                if(live!=run) return;
                session.send(target,command);
                ui.post(()->{
                    if(live!=run) return;
                    run.complete(SystemClock.elapsedRealtime(),phase);
                    ui.postDelayed(frameTick,LiveSequence.INTERVAL_MS);
                });
            } catch(InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch(IOException | RuntimeException e) {
                ui.post(()->{
                    if(live!=run) return;
                    stopDirect(L.s("Live mode interrupted. Check your Wi-Fi connection.",
                            "Direct interrompu. Vérifie le Wi-Fi."));
                    refresh(false);
                });
            }
        });
    }

    void connection() {
        if(busy) { say(L.s("Communicating over Wi-Fi…", "Échange Wi-Fi en cours…")); return; }
        LinearLayout l=stack(); pad(l,22,10);
        if(device!=null) {
            add(l,text(L.s("IP address   ", "Adresse IP   ")+device.ip+L.s("\nController   ", "\nContrôleur   ")+device.mac+L.s("\nFirmware   ", "\nMicrologiciel   ")+device.firmware,15,INK,true),0);
            add(l,btn(L.s("Refresh readings", "Actualiser les mesures"),BG,MINT,()->{}),14).setTag("refresh");
            add(l,btn(L.s("Disconnect app", "Déconnecter l’application"),INK,LINE,()->{}),8).setTag("leave");
            add(l,text(L.s("This ends the local session and keeps your pairing.",
                    "Cette action ferme la session locale et conserve l’association."),14,SUB,false),12);
        } else {
            add(l,text(L.s("Connect to the same Wi-Fi network as your Quadstellar, then find your case. The search can pair an available case with this phone.",
                    "Sur le même réseau Wi-Fi, commence par rechercher ton Quadstellar. La recherche peut associer un boîtier disponible à ce téléphone."),15,INK,false),2);
            add(l,text(L.s("The original controller supports a single pairing. Keep the original app installed and avoid resetting your case during this test.",
                    "L’ancien contrôleur accepte une seule association. Garde l’application d’origine et évite de réinitialiser le boîtier pour ce test."),14,WARN,false),14);
            add(l,btn(L.s("Find my case", "Rechercher le boîtier"),BG,MINT,()->{}),18).setTag("search");
            add(l,btn(L.s("Set up Wi-Fi", "Configurer le Wi-Fi"),INK,LINE,()->{}),8).setTag("pair");
            add(l,text(L.s("Initial setup requires a 2.4 GHz network.",
                    "Configuration initiale uniquement sur un réseau 2,4 GHz."),13,SUB,false),12);
        }
        ScrollView scroll=new ScrollView(this); scroll.addView(l);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(device==null?L.s("Local connection", "Connexion locale"):L.s("My Quadstellar", "Mon Quadstellar"))
                .setView(scroll).setNegativeButton(L.s("Close", "Fermer"),null).create();
        for(int i=0;i<l.getChildCount();i++) {
            View v=l.getChildAt(i);
            if(v.getTag()==null) continue;
            v.setOnClickListener(clicked->{
                dialog.dismiss();
                switch(clicked.getTag().toString()) {
                    case "search": discover(); break;
                    case "pair": startActivityForResult(new Intent(this,PairActivity.class),PAIR); break;
                    case "leave": drop(L.s("Session closed.", "Session fermée.")); break;
                    case "refresh": refresh(true); break;
                }
            });
        }
        dialog.show();
    }

    private void discover() {
        if(busy || !foreground) return;
        final Network wifi=activeWifi();
        if(wifi==null) {
            alert(L.s("Wi-Fi unavailable", "Wi-Fi indisponible"),L.s("Connect your phone to the same Wi-Fi network as the case. Discovery requires a direct Wi-Fi connection with no VPN or mobile data.",
                    "Connecte ton téléphone au même Wi-Fi que le boîtier. La recherche utilise une connexion Wi-Fi directe, sans VPN ni données mobiles."));
            return;
        }
        final QuadTransport client=new QuadTransport(id,wifi::bindSocket);
        busy=true;
        final int ticket=++generation;
        lastEvent=L.s("Searching the Wi-Fi network…", "Recherche en cours sur le réseau Wi-Fi…"); status();
        io.execute(()->{
            try {
                List<QuadTransport.Device> list=client.discover();
                ui.post(()->{
                    if(ticket!=generation || isFinishing() || isDestroyed()) return;
                    busy=false;
                    lastEvent=""; status();
                    if(!foreground) return;
                    if(list.isEmpty()) {
                        alert(L.s("No case found", "Aucun boîtier trouvé"),L.s("Check that the controller has power, is connected to 2.4 GHz Wi-Fi and can reach other devices. If paired with the old app, it may ignore the search. Avoid resetting it for this test.",
                                "Vérifie que le contrôleur est alimenté et connecté au réseau 2,4 GHz, sans isolation entre appareils. S’il est déjà associé à l’ancienne appli, il peut ignorer cette recherche. Évite de le réinitialiser pour ce test."));
                    } else if(list.size()==1) choose(list.get(0),wifi,client);
                    else {
                        String[] labels=new String[list.size()];
                        for(int i=0;i<labels.length;i++) labels[i]=list.get(i).ip+"  ·  "+list.get(i).mac;
                        new AlertDialog.Builder(this).setTitle(L.s("Choose a case", "Choisir un boîtier")).setItems(labels,(d,w)->choose(list.get(w),wifi,client)).show();
                    }
                });
            } catch(IOException|RuntimeException e) {
                ui.post(()->{
                    if(ticket!=generation || isFinishing() || isDestroyed()) return;
                    busy=false; lastEvent=L.s("Search failed. Check your local network.",
                            "Recherche impossible. Vérifie le réseau local."); status();
                });
            }
        });
    }

    void send(byte[]... payloads) {
        if(device==null) { connection(); return; }
        if(!foreground || busy) { say(L.s("Communication in progress. Try again shortly.",
                "Échange en cours. Réessaie dans un instant.")); return; }
        if(!network.equals(activeWifi())) { drop(L.s("The Wi-Fi network changed. Search again.", "Le Wi-Fi a changé. Relance la recherche.")); return; }
        if(stale || SystemClock.elapsedRealtime()-checkedAt>30000) {
            say(L.s("Checking the case before sending. Try again shortly.",
                    "Vérification du boîtier avant envoi. Réessaie ensuite.")); refresh(true); return;
        }
        QuadTransport.Device target=device;
        QuadTransport session=link;
        final String install=id;
        busy=true;
        int ticket=generation;
        io.execute(()->{
            boolean ok;
            try {
                for(int i=0;i<payloads.length;i++) {
                    if(i>0) Thread.sleep(100);
                    session.send(target,QuadProtocol.control(install,target.mac,System.currentTimeMillis(),payloads[i]));
                }
                ok=true;
            } catch(InterruptedException interrupted) {
                Thread.currentThread().interrupt(); return;
            }
            catch(IOException|RuntimeException e) { ok=false; }
            final boolean sent=ok;
            ui.post(()->{
                if(ticket!=generation || isFinishing() || isDestroyed()) return;
                busy=false;
                lastEvent=sent?L.s("Command sent. Check the result on your case.",
                        "Commande envoyée. Vérifie le résultat sur le boîtier."):L.s("Couldn’t send the command. Check your Wi-Fi connection.",
                        "Échec de l’envoi. Vérifie le Wi-Fi.");

                status(); schedule(1800);
            });
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        pendingPair=request==PAIR && result==RESULT_OK;
    }
    @Override protected void onResume() {
        super.onResume(); foreground=true;
        if(pendingPair) {
            pendingPair=false;
            confirm(L.s("Wi-Fi response received", "Réponse Wi-Fi reçue"),L.s("Find your Quadstellar now to confirm its identity and pair it with this app.",
                    "Recherche maintenant le Quadstellar pour confirmer son identité et l’associer à cette application."),L.s("Search", "Rechercher"),this::discover);
        } else if(device!=null) {
            if(!network.equals(activeWifi())) drop(L.s("The network changed.", "Le réseau a changé."));
            else schedule(100);
        }
    }
    @Override protected void onPause() {
        foreground=false; ui.removeCallbacks(tick);
        stopDirect(L.s("Live mode stopped when you left the app.", "Direct arrêté en quittant l’application."));
        super.onPause();
    }
    @Override protected void onDestroy() {
        cancelDirect();
        generation++; ui.removeCallbacksAndMessages(null); io.shutdownNow(); super.onDestroy();
    }
}
