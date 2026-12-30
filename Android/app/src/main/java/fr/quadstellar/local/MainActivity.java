package fr.quadstellar.local;

import android.app.AlertDialog;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.Arrays;

public final class MainActivity extends LocalActivity {
    private static final String[] TABS={"Éclairage","Ventilation","Volets","Suivi"};
    private static final String[] FANS={"Performance","Normal","Silencieux","Vitesse fixe"};
    private static final String[] GROUPS={"Admission","Extraction"};
    private static final String[] ZONES={"Haut","Droite","Bas","Gauche","Contour du logo","Centre du logo"};
    private static final int[] DEFAULTS={0xff61e5cf,0xff649dff,0xffac7cff,0xffff729e,0xffffa453,0xfff6f7ff};
    private static final String[] EFFECTS={"Fixe","Respiration","Flash","Respiration alternée","Flash alterné",
        "Respiration circulaire","Flash circulaire","Horloge","Sept couleurs","Néon","Horloge multicolore","Flux multicolore","Carte mère"};
    private static final int[] MODES={0,1,6,4,9,5,10,18,3,16,21,22,20};
    private int tab, zone, group, threshold;
    private int ensemble=0, byZone=0, studio=100;
    private boolean open=true, alarm;
    private final int[] fanMode={1,1}, speed={100,100};
    private LightProfiles.Scene scene;
    private RelayRemote remote;
    private TextView pc;
    private TextView indicator, temp, intake, exhaust, event, action, alarmBar, caption;
    private LinearLayout root, content, nav;
    private Viewfinder finder;
    private Chassis chassis;
    private LinearLayout readings,hero;
    private int stageHeight, smallSide;
    private boolean expanded, mixing;

    private ScrollView scroll;
    private TemperatureGraph graph;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        remote=new RelayRemote(this);
        threshold=prefs.getInt("threshold",45);
        alarm=prefs.getBoolean("alarm",false);
        scene=LightProfiles.Scene.decode(prefs.getString("draft",null));
        if(scene==null) scene=new LightProfiles.Scene();
        build();
        if(state==null) UpdateCheck.check(this,false);
    }

    @Override protected void onDestroy() {
        if(remote!=null) remote.destroy();
        super.onDestroy();
    }

    private void pcMenu() {
        LinearLayout l=stack(); pad(l,19,10);
        add(l,text(remote.enabled()?"Windows pilote l’éclairage. Les ventilateurs et les volets restent accessibles en Wi-Fi direct.":"Le PC peut continuer les effets du Studio même si tu éteins le téléphone.",15,INK,false),2);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Quadstellar Local  ·  0.4.0").setView(l).setNegativeButton("Fermer",null).create();
        add(l,btn(remote.paired()?"Gérer le relais Windows":"Relier mon PC",BG,MINT,()->{d.dismiss();remote.open();}),16);
        add(l,text("Mises à jour sur GitHub",15,SUB,true),22);
        Switch auto=toggle(UpdateCheck.enabled(this),"Vérifier automatiquement");
        auto.setText("Vérification quotidienne  "); auto.setTextColor(INK);
        auto.setOnCheckedChangeListener((v,on)->UpdateCheck.setEnabled(this,on)); add(l,auto,3);
        add(l,btn("Vérifier maintenant",INK,LINE,()->{d.dismiss();UpdateCheck.check(this,true);}),5);
        d.show();
    }

    @Override protected void onPause() {
        prefs.edit().putString("draft",scene.encode()).putInt("threshold",threshold).putBoolean("alarm",alarm).apply();
        super.onPause();
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        build();
    }

    private void build() {
        LinearLayout outer=stack(); outer.setFitsSystemWindows(true); outer.setBackgroundColor(BG);
        outer.setGravity(Gravity.CENTER_HORIZONTAL);
        root=stack();
        int max=Math.min(Math.max(280,getResources().getConfiguration().screenWidthDp),600);
        outer.addView(root,Math.min(dp(max),getResources().getDisplayMetrics().widthPixels),FULL);
        int gutter=max<360?13:19;
        pad(root,gutter,0);
        scroll=new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER); scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll,new LinearLayout.LayoutParams(FULL,0,1));
        LinearLayout body=stack();
        int screenH=getResources().getConfiguration().screenHeightDp;
        boolean pinned=screenH>=560 && getResources().getConfiguration().fontScale<=1.35f;
        LinearLayout below=stack();
        if(pinned) {
            root.addView(body,0,new LinearLayout.LayoutParams(FULL,AUTO));
            scroll.addView(below,FULL,AUTO);
        } else {
            scroll.addView(body,FULL,AUTO);
            below=body;
        }
        LinearLayout title=add(body,row(),12);
        TextView brand=text("Quadstellar",max<365?21:26,INK,true); brand.setLetterSpacing(-.04f);
        brand.setSingleLine(true); brand.setAutoSizeTextTypeUniformWithConfiguration(14,max<365?21:26,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        part(title,brand,1,0);
        pc=btn("PC",MINT,TINT,this::pcMenu); pc.setTextSize(13); pc.setMinHeight(dp(44)); pad(pc,9,5);
        pc.setContentDescription("Relais Windows et mises à jour"); part(title,pc,0,3);
        indicator=btn("",SUB,PANEL,this::connection); indicator.setTextSize(13); indicator.setMinHeight(dp(44)); part(title,indicator,0,5);
        hero=add(body,row(),4);
        float startYaw=chassis==null?OrbitCamera.DEFAULT_YAW:chassis.yaw();
        float startPitch=chassis==null?OrbitCamera.DEFAULT_PITCH:chassis.pitch();
        boolean paused=chassis!=null && chassis.paused;
        double phase=chassis==null?0:chassis.phase;
        finder=new Viewfinder(this,false,this::enlarge);
        chassis=finder.model;
        chassis.phase=phase;
        chassis.setPlaying(!expanded);
        chassis.position(startYaw,startPitch);
        finder.pause(paused);
        chassis.orbitVertical=pinned;
        stageHeight=dp(Math.min(Math.min(343,Math.round((max-2*gutter)*.81f)),Math.max(165,Math.round(screenH*.322f))));
        smallSide=dp(Math.min(220,Math.round((max-2*gutter)*(max<360?.50f:.545f))));
        hero.addView(finder,FULL,stageHeight);
        readings=stack();
        part(hero,readings,1,14);
        temp=reading(readings,"Température",0,23);
        intake=reading(readings,"Admission",12,18);
        exhaust=reading(readings,"Extraction",12,18);
        caption=add(body,text("",12,SUB,false),3);
        caption.setGravity(Gravity.CENTER);
        chassis.notifyPose=this::captionForRgb;
        nav=add(body,row(),8);
        content=add(below,stack(),0);
        pad(content,0,2);
        alarmBar=add(root,text("",14,WARN,true),0);
        alarmBar.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
        alarmBar.setGravity(Gravity.CENTER); pad(alarmBar,3,5);
        event=add(root,text("",13,SUB,false),3);
        event.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        event.setGravity(Gravity.CENTER); pad(event,0,5);
        action=add(root,btn("",BG,MINT,this::apply),4); action.setTextSize(16); action.setMinHeight(dp(53));
        root.setPadding(dp(gutter),0,dp(gutter),dp(13));
        redraw(); setContentView(outer);
    }

    private void enlarge() {
        if(expanded) return;
        expanded=true;
        Chassis origin=chassis;
        finder.openFull(scene,()->{
            expanded=false;
            if(origin!=chassis) {
                chassis.phase=origin.phase;
                finder.pause(origin.paused);
                chassis.position(origin.yaw(),origin.pitch());
                chassis.setPlaying(true);
            }
        });
    }

    private void captionForRgb() {
        if(tab!=0) return;
        String note=scene.mode==20?"Couleurs gérées par la carte mère":
                scene.zones && scene.on && Math.abs(chassis.yaw())<=62 && chassis.pitch()<=46 ?
                "Touche une zone ou glisse pour tourner":"Glisse pour faire pivoter le boîtier";
        if(!note.contentEquals(caption.getText())) caption.setText(note);
    }

    private void updateLayout() {
        boolean rgb=tab==0;
        readings.setVisibility(rgb?View.GONE:View.VISIBLE);
        LinearLayout.LayoutParams size=(LinearLayout.LayoutParams)finder.getLayoutParams();
        size.width=rgb?FULL:smallSide;
        size.height=rgb?stageHeight:smallSide;
        finder.setLayoutParams(size);
        chassis.onZone=rgb && scene.on && scene.zones ? hit->{
            zone=hit;
            redraw();
            scroll.smoothScrollTo(0,0);
        } : null;
        finder.refresh(scene,!rgb);
    }

    private void selectZone(int i) {
        zone=i;
        if(i>=4) chassis.aim(0,0);
        else if(Math.abs(chassis.yaw())>66) chassis.aim(-32,13);
    }

    private TextView reading(LinearLayout parent,String name,int margin,int size) {
        add(parent,text(name,13,SUB,false),margin);
        return add(parent,text("",size,INK,true),1);
    }

    private String degrees(double value) {return String.format(Locale.FRANCE,"%.1f °C",value);}
    private String rpm(int v) {return (v<0?"—":Integer.toString(v))+" tr/min";}

    @Override void status() {
        if(chassis==null) return;
        chassis.update(scene);
        boolean online=device!=null;
        boolean fanOk=online && !stale && device.freshFans;
        boolean tempOk=online && !stale && device.freshTemperature;
        indicator.setText(online?(stale?"●   Sans réponse":"●   Connecté"):"○   Hors ligne");
        indicator.setTextColor(online?(stale?WARN:MINT):SUB);
        indicator.setContentDescription(indicator.getText()+", options de connexion");
        temp.setText(tempOk?degrees(device.temperatureC):"— °C");
        intake.setText(rpm(fanOk?device.intakeRpm:-1));
        exhaust.setText(rpm(fanOk?device.exhaustRpm:-1));
        boolean high=alarm && tempOk && device.temperatureC>=threshold;
        alarmBar.setVisibility(high?View.VISIBLE:View.GONE);
        alarmBar.setText(high?"Seuil atteint   ·   "+degrees(device.temperatureC)+"   /   "+threshold+" °C":"");
        temp.setTextColor(high?WARN:INK);
        if(tab==0) captionForRgb();
        else caption.setText(online?("Aperçu des réglages   ·   "+device.ip):"Aperçu des réglages   ·   Boîtier déconnecté");
        event.setText(lastEvent);
        event.setVisibility(lastEvent.isEmpty()?View.GONE:View.VISIBLE);
        pc.setText(remote.enabled()?"● PC":"PC");
        boolean relay=tab==0 && remote.enabled();
        action.setText(relay?(scene.on?"Appliquer via le PC":"Éteindre via le PC"):!online?"Connecter mon boîtier":stale?"Vérifier la connexion":
                new String[]{live!=null?"Arrêter le direct":!scene.on?"Éteindre les LED":LiveEffects.valid(scene.mode)?"Démarrer le direct":"Appliquer l’éclairage","Appliquer la ventilation",open?"Ouvrir les volets":"Fermer les volets","Actualiser les mesures"}[tab]);
        action.setBackgroundTintList(ColorStateList.valueOf(live!=null?0xffffa69f:MINT));
        if(graph!=null) graph.invalidate();
    }

    @Override void redraw() {
        nav.removeAllViews(); content.removeAllViews();
        graph=null; updateLayout();
        for(int i=0;i<TABS.length;i++) {
            final int t=i;
            TextView label=btn(TABS[i],i==tab?MINT:SUB,i==tab?TINT:BG,()->{
                tab=t;
                if(t!=0 && live!=null) stopDirect("Direct arrêté en quittant l’éclairage.");
                else redraw();
                scroll.scrollTo(0,0);
            });
            label.setMinHeight(dp(45)); label.setTextSize(getResources().getConfiguration().screenWidthDp<370?13:14);
            label.setSelected(i==tab); pad(label,1,7);
            part(nav,label,new float[]{1.14f,1.22f,.84f,.7f}[i],0);
        }
        switch(tab) {
            case 0: lighting(); break;
            case 1: fans(); break;
            case 2: doors(); break;
            case 3: monitor(); break;
        }
        status();
    }

    private void options(String title,String[] names,int selected,IntConsumer change) {
        new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(names,selected,(d,w)->{
            d.dismiss(); change.accept(w); redraw();
        }).setNegativeButton("Annuler",null).show();
    }

    private int color() {return scene.zones?scene.colors[zone]:scene.rgb;}
    private void color(int c) {
        mixing=false;
        if(scene.zones) scene.colors[zone]=c; else scene.rgb=c;
        redraw();
    }
    private Switch toggle(boolean on,String desc) {
        Switch sw=new Switch(this); sw.setChecked(on); sw.setContentDescription(desc); sw.setMinHeight(dp(46));
        int[][] states={{android.R.attr.state_checked},{}};
        sw.setThumbTintList(new ColorStateList(states,new int[]{MINT,SUB}));
        sw.setTrackTintList(new ColorStateList(states,new int[]{0xff26736d,0xff3d5066}));
        return sw;
    }

    private void rememberMode() {
        if(LiveEffects.valid(scene.mode)) studio=scene.mode;
        else if(scene.zones) byZone=scene.mode;
        else ensemble=scene.mode;
    }

    private void changeGroup(int choice) {
        rememberMode();
        scene.mode=choice==2?studio:choice==1?byZone:ensemble;
        scene.zones=choice==1;
        mixing=false;
        if(!scene.zones && Math.abs(chassis.yaw())>66) chassis.aim(-32,13);
        if(scene.zones) selectZone(zone);
        if(choice==2) finder.pause(false);
        redraw();
    }

    private int[] colorsForStrip(int mode) {
        int[] gradient=new int[17];
        for(int i=0;i<gradient.length;i++) gradient[i]=LiveEffects.color(mode,scene.rgb,0,i/16.);
        return gradient;
    }

    private Runnable studioGrid(LinearLayout pane) {
        GradientDrawable[] swatches=new GradientDrawable[LiveEffects.count()];
        // Les nuanciers échantillonnent chaque animation sur un cycle complet.
        for(int r=0;r<LiveEffects.count()/2;r++) {
            LinearLayout pair=add(pane,row(),r==0?12:7);
            for(int col=0;col<2;col++) {
                final int m=100+2*r+col;
                boolean selected=scene.mode==m;
                LinearLayout tile=stack(); pad(tile,11,8);
                touch(tile,selected?TINT:BG,12,()->{
                    scene.mode=m; mixing=false; finder.pause(false); redraw();
                });
                tile.setSelected(selected);
                tile.setContentDescription(LiveEffects.name(m)+". "+LiveEffects.description(m));
                TextView title=add(tile,text(LiveEffects.name(m),15,selected?MINT:INK,true),0);
                if(selected) title.setText(LiveEffects.name(m)+"  ✓");
                GradientDrawable paint=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,colorsForStrip(m));
                swatches[m-100]=paint;
                paint.setCornerRadius(dp(5));
                View stripe=add(tile,new View(this),6); stripe.setBackground(paint);
                stripe.getLayoutParams().height=dp(6);
                part(pair,tile,1,col==0?0:8);
            }
        }
        add(pane,text(LiveEffects.description(scene.mode),14,INK,false),11);
        return ()->{
            for(int i=0;i<swatches.length;i++) if(LiveEffects.tintable(100+i))
                swatches[i].setColors(colorsForStrip(100+i));
        };
    }

    private void freeze() {
        if(!LiveEffects.valid(scene.mode)) return;
        rememberMode();
        scene.colors=LiveSequence.colors(scene,chassis.phase);
        scene.zones=true;
        scene.mode=0; mixing=false; zone=0;
        redraw(); scroll.scrollTo(0,0);
        say("Six couleurs copiées dans « Par zone ». Aucun envoi.");
    }

    private void lighting() {
        LinearLayout pane=panel(content,12);
        boolean isStudio=LiveEffects.valid(scene.mode);
        if(live!=null) {
            add(pane,text("●   "+LiveEffects.name(scene.mode)+" en direct",19,MINT,true),2);
            add(pane,text("Luminosité "+scene.brightness+" %    ·    Vitesse "+scene.speed+" %",15,INK,true),12);
            add(pane,text("Le téléphone anime les six zones. Garde cet onglet ouvert. La pause de l’aperçu ne suspend pas les envois.",15,SUB,false),12);
            add(pane,text("À l’arrêt, les dernières couleurs devraient rester affichées.",14,SUB,false),10);
            return;
        }
        LinearLayout h=add(pane,row(),0);
        part(h,text("Éclairage RVB",18,INK,true),1,0);
        TextView profiles=btn("Mes profils",MINT,PANEL,()->LightProfiles.show(this,scene,loaded->{
            rememberMode(); scene=loaded; finder.pause(false); mixing=false; selectZone(0); redraw(); scroll.scrollTo(0,0);
        }));
        profiles.setTextSize(14); pad(profiles,5,5);
        part(h,profiles,0,3);
        Switch sw=toggle(scene.on,"Allumer les LED à l’application des réglages");
        sw.setOnCheckedChangeListener((v,on)->{scene.on=on; if(!on && scene.mode==20) scene.mode=0; redraw();});
        part(h,sw,0,9);
        if(!scene.on) {
            add(pane,text("Les LED s’éteindront après l’envoi de la commande. Réactive l’interrupteur pour préparer une couleur.",15,SUB,false),12);
            return;
        }
        segment(pane,new String[]{"Ensemble","Par zone","Studio"},isStudio?2:scene.zones?1:0,this::changeGroup);
        final Runnable retint=isStudio?studioGrid(pane):null;
        String[] names=Arrays.copyOf(EFFECTS,scene.zones?9:EFFECTS.length+LiveEffects.count());
        int[] codes=Arrays.copyOf(MODES,names.length);
        if(!scene.zones) for(int j=0;j<LiveEffects.count();j++) {
            names[EFFECTS.length+j]="Studio · "+LiveEffects.name(100+j);
            codes[EFFECTS.length+j]=100+j;
        }
        if(scene.zones){names[8]="Horloge 2"; codes[8]=19;}
        int modeIndex=0;
        for(int i=0;i<codes.length;i++) if(codes[i]==scene.mode) modeIndex=i;
        final int index=modeIndex;
        if(scene.zones) {
            chooser(pane,"Zone",ZONES[zone],()->options("Zone d’éclairage",ZONES,zone,this::selectZone));
            rule(pane);
        }
        boolean editable=isStudio?LiveEffects.tintable(scene.mode):modeIndex<8 || scene.zones;
        if(editable) {
            LinearLayout palette=add(pane,row(),5);
            boolean custom=true;
            for(int c:DEFAULTS) {
                if(c==color()) custom=false;
                part(palette,new Swatch(c,c==color(),()->color(c)),1,0);
            }
            part(palette,new Swatch(0,custom||mixing,()->{mixing=!mixing;redraw();}),1,0);
            if(mixing) {
                TextView sample=btn(hex(color()),INK,LINE,()->{mixing=false;redraw();});
                sample.setContentDescription("Fermer le mélangeur RVB");
                add(pane,sample,4);
                int[] rgb={Color.red(color()),Color.green(color()),Color.blue(color())};
                Runnable change=()->{
                    int val=Color.rgb(rgb[0],rgb[1],rgb[2]);
                    if(scene.zones) scene.colors[zone]=val; else scene.rgb=val;
                    if(retint!=null) retint.run();
                    sample.setText(hex(val)+"     ×");
                    sample.setTextColor(Color.luminance(val)>.32f?BG:Color.WHITE);
                    sample.setBackground(shape(val,11)); chassis.update(scene);
                    for(int k=0;k<palette.getChildCount();k++) {
                        Swatch child=(Swatch)palette.getChildAt(k);
                        child.setSelected(child.color==0||child.color==val); child.invalidate();
                    }
                };
                change.run();
                String[] channels={"Rouge","Vert","Bleu"};
                int[] tints={0xffff7875,0xff69e5ae,0xff6ba5ff};
                for(int k=0;k<3;k++) {
                    final int ch=k;
                    slider(pane,channels[k],0,255,rgb[k],"",tints[k],v->{rgb[ch]=v;change.run();});
                }
            }
            rule(pane);
        }
        if(!isStudio) chooser(pane,"Effet",names[index],()->options("Effet lumineux",names,index,i->{rememberMode(); scene.mode=codes[i]; finder.pause(false); scroll.scrollTo(0,0);}));
        if(scene.mode==20) {
            add(pane,text("Utilise ce mode uniquement si le câble de synchronisation de la carte mère est branché.",14,WARN,false),4);
            return;
        }
        rule(pane);
        slider(pane,"Luminosité",2,100,scene.brightness," %",MINT,i->{scene.brightness=i; chassis.update(scene);});
        if(scene.mode!=0) slider(pane,"Vitesse de l’effet",0,100,scene.speed," %",MINT,i->{scene.speed=i; chassis.update(scene);});
        if(isStudio) {
            add(pane,btn("Figer ces couleurs dans « Par zone »",MINT,TINT,this::freeze),5);
            add(pane,text(remote.enabled()?"Après l’envoi, le PC anime les LED tant qu’il reste allumé et éveillé. Pour arrêter, applique un autre effet ou ouvre le menu PC.":"En direct, reste sur cet onglet. Pour éteindre l’écran, relie le PC avec le bouton PC en haut.",14,SUB,false),10);
        }
    }

    private void fans() {
        LinearLayout p=panel(content,12);
        add(p,text("Ventilateurs",19,INK,true),3);
        segment(p,GROUPS,group,i->{group=i;redraw();});
        chooser(p,"Profil",FANS[fanMode[group]],()->options("Profil de ventilation",FANS,fanMode[group],i->fanMode[group]=i));
        rule(p);
        if(fanMode[group]==3) slider(p,"Puissance fixe",30,100,speed[group]," %",MINT,i->speed[group]=i);
        add(p,text(new String[]{"Privilégie le débit d’air.","Utilise le profil normal du contrôleur.",
            "Réduit le bruit de ventilation.","La vitesse fixe remplace la régulation automatique de ce groupe."}[fanMode[group]],15,INK,false),14);
        add(p,text("Seul le groupe choisi recevra la commande. Vérifie les tours par minute et la température après chaque changement.",14,SUB,false),10);
    }

    private void doors() {
        LinearLayout p=panel(content,12);
        add(p,text("Volets motorisés",19,INK,true),3);
        segment(p,new String[]{"Ouvrir","Fermer"},open?0:1,i->{open=i==0;redraw();});
        add(p,text("La commande agit sur les quatre volets de façade. Vérifie que rien ne gêne leur mouvement.",15,INK,false),18);
        add(p,text("Après la fermeture, surveille le débit d’air et la température du boîtier.",14,SUB,false),12);
        if(device!=null) add(p,text("Position lors de la connexion   ·   "+(device.door==1?"ouverts":device.door==0?"fermés":"inconnue"),13,SUB,false),18);
    }

    private void monitor() {
        LinearLayout p=panel(content,12);
        add(p,text("Température du boîtier",18,INK,true),3);
        graph=new TemperatureGraph(this,history);
        p.addView(graph,FULL,dp(148));
        rule(p);
        LinearLayout h=add(p,row(),7);
        part(h,text("Alerte visuelle",16,INK,true),1,0);
        Switch sw=toggle(alarm,"Alerte de température");
        sw.setOnCheckedChangeListener((v,checked)->{alarm=checked; redraw();});
        part(h,sw,0,0);
        if(alarm) slider(p,"Seuil d’alerte",20,85,threshold," °C",MINT,i->{threshold=i;status();});
        add(p,text("Mesures toutes les 10 secondes environ, tant que l’appli est au premier plan. La courbe conserve les 360 dernières mesures de cette session.",14,SUB,false),6);
        if(!history.isEmpty()) add(p,btn("Effacer la courbe",SUB,LINE,()->{
            confirm("Effacer les mesures ?","La surveillance continuera avec de nouvelles mesures.","Effacer",()->{history.clear();redraw();});
        }),12);
    }

    private void apply() {
        if(live!=null) { stopDirect("Direct arrêté. L’aperçu continue sur le téléphone."); return; }
        if(tab==0 && remote.enabled()) {
            if(scene.on && scene.mode==20) confirm("Passer à la carte mère ?","Vérifie le câble de synchronisation avant d’appliquer cet effet.","Activer",()->remote.apply(scene.copy()));
            else remote.apply(scene.copy());
            return;
        }
        if(device==null) { connection(); return; }
        if(stale || tab==3) { refresh(true); return; }
        if(tab==0) {
            if(scene.on && (scene.zones || LiveEffects.valid(scene.mode)) && device.lightCount!=6) {
                alert("Zones indisponibles","Le contrôleur ne signale pas six zones. Utilise le réglage d’ensemble."); return;
            }
            int c=color();
            if(scene.on && LiveEffects.valid(scene.mode)) {
                confirm("Lancer "+LiveEffects.name(scene.mode)+" ?",
                    "Le téléphone enverra jusqu’à quatre couleurs par seconde à chaque zone. Ce mode est expérimental. Commence par un essai court.\n\nFermer l’application ou quitter l’onglet Éclairage arrête les envois. Les dernières couleurs devraient rester affichées.",
                    "Démarrer",()->{
                        finder.pause(false);
                        scroll.scrollTo(0,0);
                        startDirect(scene,chassis.phase);
                    });
            } else if(scene.mode==20) {
                confirm("Passer à la carte mère ?","Le câble de synchronisation doit être branché. Choisis ensuite un autre effet pour reprendre le contrôle.","Activer",
                    ()->send(QuadProtocol.light(true,20,c,scene.brightness,scene.speed)));
            } else if(!scene.on) {
                send(QuadProtocol.lightPower(false,scene.zones || LiveEffects.valid(scene.mode)?0:scene.mode,c,scene.brightness,scene.speed));
            } else {
                byte[] settings=scene.zones?QuadProtocol.zones(true,scene.mode,scene.colors,scene.brightness,scene.speed)
                        :QuadProtocol.light(true,scene.mode,c,scene.brightness,scene.speed);
                send(QuadProtocol.lightPower(true,scene.mode==19?0:scene.mode,c,scene.brightness,scene.speed),settings);
            }
        } else if(tab==1) {
            if(group>=device.fanCount) {alert("Groupe indisponible","Ce groupe n’a pas été détecté.");return;}
            int profile=fanMode[group];
            byte[] data=QuadProtocol.fan(group,profile,speed[group]);
            String setting=FANS[profile]+(profile==3?" à "+speed[group]+" %":"");
            confirm("Modifier la ventilation ?",GROUPS[group]+"   ·   "+setting+"\n\nSurveille la température du boîtier après ce changement.","Appliquer",()->send(data));
        } else {
            byte[] data=QuadProtocol.vents(open);
            confirm(open?"Ouvrir les volets ?":"Fermer les volets ?","Assure-toi que les quatre volets peuvent bouger librement. Garde les doigts à distance.",open?"Ouvrir":"Fermer",()->send(data));
        }
    }
}
