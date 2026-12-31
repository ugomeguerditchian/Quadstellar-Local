package fr.quadstellar.local;

import android.app.AlertDialog;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;
import java.util.Arrays;

public final class MainActivity extends LocalActivity {
    private String[] tabs, fans, groups, zones;
    private static final String[] LANGUAGES={"system","en","fr"};
    private static final int[] DEFAULTS={0xff61e5cf,0xff649dff,0xffac7cff,0xffff729e,0xffffa453,0xfff6f7ff};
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
        add(l,text(remote.enabled()?L.s("Your PC controls the lights. You can still adjust fans and vents over Wi-Fi from your phone.","Le PC pilote l’éclairage. Tu peux toujours régler les ventilateurs et les volets depuis ton téléphone en Wi-Fi."):L.s("Your PC can keep Studio effects running even when your phone is off.","Le PC peut continuer les effets du Studio même si tu éteins le téléphone."),15,INK,false),2);
        ScrollView settings=new ScrollView(this);
        settings.addView(l,FULL,AUTO);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Quadstellar Local  ·  0.6.0").setView(settings).setNegativeButton(L.s("Close","Fermer"),null).create();
        add(l,btn(remote.paired()?L.s("Manage desktop relay","Gérer le relais PC"):L.s("Pair my PC","Relier mon PC"),BG,MINT,()->{d.dismiss();remote.open();}),16);
        rule(l);
        String[] names={L.s("System","Système"),"English","Français"};
        int selected=Arrays.asList(LANGUAGES).indexOf(L.language());
        chooser(l,L.s("Language","Langue"),names[selected],()->{
            d.dismiss();
            new AlertDialog.Builder(this).setTitle("Language · Langue")
                    .setSingleChoiceItems(names,selected,(dialog,i)->{
                        dialog.dismiss();
                        if(i==selected) return;
                        prefs.edit().putString("ui.language",LANGUAGES[i]).apply();
                        L.setLanguage(LANGUAGES[i]);
                        lastEvent="";
                        build();
                    }).setNegativeButton(L.s("Cancel","Annuler"),null).show();
        });
        rule(l);
        add(l,text(L.s("GitHub updates","Mises à jour sur GitHub"),15,SUB,true),14);
        Switch auto=toggle(UpdateCheck.enabled(this),L.s("Check automatically","Vérifier automatiquement"));
        auto.setText(L.s("Daily update check  ","Vérification quotidienne  ")); auto.setTextColor(INK);
        auto.setOnCheckedChangeListener((v,on)->UpdateCheck.setEnabled(this,on)); add(l,auto,3);
        add(l,btn(L.s("Check now","Vérifier maintenant"),INK,LINE,()->{d.dismiss();UpdateCheck.check(this,true);}),5);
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
        tabs=L.fr()?new String[]{"Éclairage","Ventilation","Volets","Suivi"}:new String[]{"Lighting","Fans","Vents","Monitor"};
        fans=L.fr()?new String[]{"Performance","Normal","Silencieux","Vitesse fixe"}:new String[]{"Performance","Normal","Quiet","Fixed speed"};
        groups=L.fr()?new String[]{"Admission","Extraction"}:new String[]{"Intake","Exhaust"};
        zones=L.fr()?new String[]{"Haut","Droite","Bas","Gauche","Contour du logo","Centre du logo"}:
                new String[]{"Top","Right","Bottom","Left","Logo outline","Logo center"};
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
        pc.setContentDescription(L.s("Desktop relay, language and updates","Relais PC, langue et mises à jour")); part(title,pc,0,3);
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
        temp=reading(readings,L.s("Temperature","Température"),0,23);
        intake=reading(readings,groups[0],12,18);
        exhaust=reading(readings,groups[1],12,18);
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
        String note=scene.mode==20?L.s("The motherboard controls the colors","Couleurs gérées par la carte mère"):
                scene.zones && scene.on && Math.abs(chassis.yaw())<=62 && chassis.pitch()<=46 ?
                L.s("Tap a zone or drag to rotate","Touche une zone ou glisse pour tourner"):L.s("Drag to rotate the case","Glisse pour faire pivoter le boîtier");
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

    private String degrees(double value) {return String.format(L.locale(),"%.1f °C",value);}
    private String rpm(int v) {return (v<0?"—":Integer.toString(v))+L.s(" RPM"," tr/min");}

    @Override void status() {
        if(chassis==null) return;
        chassis.update(scene);
        boolean online=device!=null;
        boolean fanOk=online && !stale && device.freshFans;
        boolean tempOk=online && !stale && device.freshTemperature;
        indicator.setText(online?(stale?L.s("●   No response","●   Sans réponse"):L.s("●   Connected","●   Connecté")):L.s("○   Offline","○   Hors ligne"));
        indicator.setTextColor(online?(stale?WARN:MINT):SUB);
        indicator.setContentDescription(indicator.getText()+L.s(", connection options",", options de connexion"));
        temp.setText(tempOk?degrees(device.temperatureC):"— °C");
        intake.setText(rpm(fanOk?device.intakeRpm:-1));
        exhaust.setText(rpm(fanOk?device.exhaustRpm:-1));
        boolean high=alarm && tempOk && device.temperatureC>=threshold;
        alarmBar.setVisibility(high?View.VISIBLE:View.GONE);
        alarmBar.setText(high?L.s("Threshold reached   ·   ","Seuil atteint   ·   ")+degrees(device.temperatureC)+"   /   "+threshold+" °C":"");
        temp.setTextColor(high?WARN:INK);
        if(tab==0) captionForRgb();
        else caption.setText(online?(L.s("Preview   ·   ","Aperçu des réglages   ·   ")+device.ip):L.s("Preview   ·   Case offline","Aperçu des réglages   ·   Boîtier déconnecté"));
        event.setText(lastEvent);
        event.setVisibility(lastEvent.isEmpty()?View.GONE:View.VISIBLE);
        pc.setText(remote.enabled()?"● PC":"PC");
        boolean relay=tab==0 && remote.enabled();
        action.setText(relay?(scene.on?L.s("Apply via PC","Appliquer via le PC"):L.s("Turn off via PC","Éteindre via le PC")):!online?L.s("Connect my case","Connecter mon boîtier"):stale?L.s("Check connection","Vérifier la connexion"):
                new String[]{live!=null?L.s("Stop live","Arrêter le direct"):!scene.on?L.s("Turn off LEDs","Éteindre les LED"):LiveEffects.valid(scene.mode)?L.s("Start live","Démarrer le direct"):L.s("Apply lighting","Appliquer l’éclairage"),L.s("Apply fan settings","Appliquer la ventilation"),open?L.s("Open vents","Ouvrir les volets"):L.s("Close vents","Fermer les volets"),L.s("Refresh readings","Actualiser les mesures")}[tab]);
        action.setBackgroundTintList(ColorStateList.valueOf(live!=null?0xffffa69f:MINT));
        if(graph!=null) graph.invalidate();
    }

    @Override void redraw() {
        nav.removeAllViews(); content.removeAllViews();
        graph=null; updateLayout();
        for(int i=0;i<tabs.length;i++) {
            final int t=i;
            TextView label=btn(tabs[i],i==tab?MINT:SUB,i==tab?TINT:BG,()->{
                tab=t;
                if(t!=0 && live!=null) stopDirect(L.s("Leaving Lighting stopped the live effect.","Direct arrêté en quittant l’éclairage."));
                else redraw();
                scroll.scrollTo(0,0);
            });
            label.setMinHeight(dp(45)); label.setTextSize(getResources().getConfiguration().screenWidthDp<370?13:14);
            label.setSelected(i==tab); pad(label,1,7);
            part(nav,label,(L.fr()?new float[]{1.14f,1.22f,.84f,.7f}:new float[]{1.2f,.82f,.9f,1.1f})[i],0);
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
        }).setNegativeButton(L.s("Cancel","Annuler"),null).show();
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
        // Each swatch samples one full cycle of the animation.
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
        say(L.s("Six colors copied to By zone. Nothing sent to the case.","Six couleurs copiées dans « Par zone ». Aucun envoi."));
    }

    private void lighting() {
        LinearLayout pane=panel(content,12);
        boolean isStudio=LiveEffects.valid(scene.mode);
        if(live!=null) {
            add(pane,text("●   "+LiveEffects.name(scene.mode)+L.s(" live"," en direct"),19,MINT,true),2);
            add(pane,text(L.s("Brightness ","Luminosité ")+scene.brightness+L.s("%    ·    Speed "," %    ·    Vitesse ")+scene.speed+L.s("%"," %"),15,INK,true),12);
            add(pane,text(L.s("Your phone is animating all six zones. Keep this tab open. Pausing the preview leaves the LEDs running.","Le téléphone anime les six zones. Garde cet onglet ouvert. La pause de l’aperçu ne suspend pas les envois."),15,SUB,false),12);
            add(pane,text(L.s("When you stop, the last colors should stay on.","À l’arrêt, les dernières couleurs devraient rester affichées."),14,SUB,false),10);
            return;
        }
        LinearLayout h=add(pane,row(),0);
        part(h,text(L.s("RGB lighting","Éclairage RVB"),18,INK,true),1,0);
        TextView profiles=btn(L.s("My profiles","Mes profils"),MINT,PANEL,()->LightProfiles.show(this,scene,loaded->{
            rememberMode(); scene=loaded; finder.pause(false); mixing=false; selectZone(0); redraw(); scroll.scrollTo(0,0);
        }));
        profiles.setTextSize(14); pad(profiles,5,5);
        part(h,profiles,0,3);
        Switch sw=toggle(scene.on,L.s("Turn on the LEDs when applying settings","Allumer les LED à l’application des réglages"));
        sw.setOnCheckedChangeListener((v,on)->{scene.on=on; if(!on && scene.mode==20) scene.mode=0; redraw();});
        part(h,sw,0,9);
        if(!scene.on) {
            add(pane,text(L.s("Apply to turn the LEDs off. Switch them back on here to choose a color.","Les LED s’éteindront après l’envoi de la commande. Réactive l’interrupteur pour préparer une couleur."),15,SUB,false),12);
            return;
        }
        segment(pane,new String[]{L.s("All zones","Ensemble"),L.s("By zone","Par zone"),"Studio"},isStudio?2:scene.zones?1:0,this::changeGroup);
        final Runnable retint=isStudio?studioGrid(pane):null;
        String[] names=new String[scene.zones?9:MODES.length+LiveEffects.count()];
        int[] codes=Arrays.copyOf(MODES,names.length);
        if(scene.zones) codes[8]=19;
        for(int i=0;i<codes.length;i++) {
            if(i>=MODES.length) codes[i]=100+i-MODES.length;
            names[i]=(i>=MODES.length?"Studio · ":"")+LightProfiles.Scene.effectName(codes[i],scene.zones);
        }
        int modeIndex=0;
        for(int i=0;i<codes.length;i++) if(codes[i]==scene.mode) modeIndex=i;
        final int index=modeIndex;
        if(scene.zones) {
            chooser(pane,"Zone",zones[zone],()->options(L.s("Lighting zone","Zone d’éclairage"),zones,zone,this::selectZone));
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
                sample.setContentDescription(L.s("Close RGB mixer","Fermer le mélangeur RVB"));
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
                String[] channels={L.s("Red","Rouge"),L.s("Green","Vert"),L.s("Blue","Bleu")};
                int[] tints={0xffff7875,0xff69e5ae,0xff6ba5ff};
                for(int k=0;k<3;k++) {
                    final int ch=k;
                    slider(pane,channels[k],0,255,rgb[k],"",tints[k],v->{rgb[ch]=v;change.run();});
                }
            }
            rule(pane);
        }
        if(!isStudio) chooser(pane,L.s("Effect","Effet"),names[index],()->options(L.s("Lighting effect","Effet lumineux"),names,index,i->{rememberMode(); scene.mode=codes[i]; finder.pause(false); scroll.scrollTo(0,0);}));
        if(scene.mode==20) {
            add(pane,text(L.s("Use this mode only if the motherboard sync cable is connected.","Utilise ce mode uniquement si le câble de synchronisation de la carte mère est branché."),14,WARN,false),4);
            return;
        }
        rule(pane);
        slider(pane,L.s("Brightness","Luminosité"),2,100,scene.brightness,L.s("%"," %"),MINT,i->{scene.brightness=i; chassis.update(scene);});
        if(scene.mode!=0) slider(pane,L.s("Effect speed","Vitesse de l’effet"),0,100,scene.speed,L.s("%"," %"),MINT,i->{scene.speed=i; chassis.update(scene);});
        if(isStudio) {
            add(pane,btn(L.s("Freeze colors","Figer ces couleurs dans « Par zone »"),MINT,TINT,this::freeze),5);
            add(pane,text(remote.enabled()?L.s("After you apply the effect, your PC keeps the LEDs running while it’s awake. To stop it, apply another effect or open the PC menu.","Après l’envoi, le PC anime les LED tant qu’il reste allumé et éveillé. Pour arrêter, applique un autre effet ou ouvre le menu PC."):L.s("Keep this tab open for live playback. To turn off your screen, use the PC button above to pair your computer.","En direct, reste sur cet onglet. Pour éteindre l’écran, relie le PC avec le bouton PC en haut."),14,SUB,false),10);
        }
    }

    private void fans() {
        LinearLayout p=panel(content,12);
        add(p,text(L.s("Fans","Ventilateurs"),19,INK,true),3);
        segment(p,groups,group,i->{group=i;redraw();});
        chooser(p,L.s("Profile","Profil"),fans[fanMode[group]],()->options(L.s("Fan profile","Profil de ventilation"),fans,fanMode[group],i->fanMode[group]=i));
        rule(p);
        if(fanMode[group]==3) slider(p,L.s("Fixed speed","Puissance fixe"),30,100,speed[group],L.s("%"," %"),MINT,i->speed[group]=i);
        add(p,text(new String[]{L.s("Maximizes airflow.","Privilégie le débit d’air."),L.s("Uses the controller’s normal fan profile.","Utilise le profil normal du contrôleur."),
            L.s("Reduces fan noise.","Réduit le bruit de ventilation."),L.s("Fixed speed overrides automatic control for this group.","La vitesse fixe remplace la régulation automatique de ce groupe.")}[fanMode[group]],15,INK,false),14);
        add(p,text(L.s("Only the selected fan group will change. Check the RPM and temperature after every adjustment.","Seul le groupe choisi recevra la commande. Vérifie les tours par minute et la température après chaque changement."),14,SUB,false),10);
    }

    private void doors() {
        LinearLayout p=panel(content,12);
        add(p,text(L.s("Motorized vents","Volets motorisés"),19,INK,true),3);
        segment(p,new String[]{L.s("Open","Ouvrir"),L.s("Close","Fermer")},open?0:1,i->{open=i==0;redraw();});
        add(p,text(L.s("This moves all four front vents. Make sure nothing is in their way.","La commande agit sur les quatre volets de façade. Vérifie que rien ne gêne leur mouvement."),15,INK,false),18);
        add(p,text(L.s("Check airflow and case temperature after closing the vents.","Après la fermeture, surveille le débit d’air et la température du boîtier."),14,SUB,false),12);
        if(device!=null) add(p,text(L.s("Position at connection   ·   ","Position lors de la connexion   ·   ")+(device.door==1?L.s("open","ouverts"):device.door==0?L.s("closed","fermés"):L.s("unknown","inconnue")),13,SUB,false),18);
    }

    private void monitor() {
        LinearLayout p=panel(content,12);
        add(p,text(L.s("Case temperature","Température du boîtier"),18,INK,true),3);
        graph=new TemperatureGraph(this,history);
        p.addView(graph,FULL,dp(148));
        rule(p);
        LinearLayout h=add(p,row(),7);
        part(h,text(L.s("Visual alert","Alerte visuelle"),16,INK,true),1,0);
        Switch sw=toggle(alarm,L.s("Temperature alert","Alerte de température"));
        sw.setOnCheckedChangeListener((v,checked)->{alarm=checked; redraw();});
        part(h,sw,0,0);
        if(alarm) slider(p,L.s("Alert threshold","Seuil d’alerte"),20,85,threshold," °C",MINT,i->{threshold=i;status();});
        add(p,text(L.s("The app takes a reading about every 10 seconds while open. The chart shows the last 360 readings from this session.","Mesures toutes les 10 secondes environ, tant que l’appli est au premier plan. La courbe conserve les 360 dernières mesures de cette session."),14,SUB,false),6);
        if(!history.isEmpty()) add(p,btn(L.s("Clear chart","Effacer la courbe"),SUB,LINE,()->{
            confirm(L.s("Clear readings?","Effacer les mesures ?"),L.s("Monitoring will continue with new readings.","La surveillance continuera avec de nouvelles mesures."),L.s("Clear","Effacer"),()->{history.clear();redraw();});
        }),12);
    }

    private void apply() {
        if(live!=null) { stopDirect(L.s("Live effect stopped. The preview continues on your phone.","Direct arrêté. L’aperçu continue sur le téléphone.")); return; }
        if(tab==0 && remote.enabled()) {
            if(scene.on && scene.mode==20) confirm(L.s("Switch to motherboard control?","Passer à la carte mère ?"),L.s("Check the sync cable before applying this effect.","Vérifie le câble de synchronisation avant d’appliquer cet effet."),L.s("Enable","Activer"),()->remote.apply(scene.copy()));
            else remote.apply(scene.copy());
            return;
        }
        if(device==null) { connection(); return; }
        if(stale || tab==3) { refresh(true); return; }
        if(tab==0) {
            if(scene.on && (scene.zones || LiveEffects.valid(scene.mode)) && device.lightCount!=6) {
                alert(L.s("Zones unavailable","Zones indisponibles"),L.s("The controller did not report six zones. Use All zones.","Le contrôleur ne signale pas six zones. Utilise le réglage d’ensemble.")); return;
            }
            int c=color();
            if(scene.on && LiveEffects.valid(scene.mode)) {
                confirm(L.s("Start ","Lancer ")+LiveEffects.name(scene.mode)+L.s("?"," ?"),
                    L.s("Your phone will send up to four colors per second to each zone. This mode is experimental. Try it briefly first.\n\nClosing the app or leaving Lighting stops playback. The last colors should stay on.","Le téléphone enverra jusqu’à quatre couleurs par seconde à chaque zone. Ce mode est expérimental. Commence par un essai court.\n\nFermer l’application ou quitter l’onglet Éclairage arrête les envois. Les dernières couleurs devraient rester affichées."),
                    L.s("Start","Démarrer"),()->{
                        finder.pause(false);
                        scroll.scrollTo(0,0);
                        startDirect(scene,chassis.phase);
                    });
            } else if(scene.mode==20) {
                confirm(L.s("Switch to motherboard control?","Passer à la carte mère ?"),L.s("Connect the sync cable first. Choose another effect to take back control.","Le câble de synchronisation doit être branché. Choisis ensuite un autre effet pour reprendre le contrôle."),L.s("Enable","Activer"),
                    ()->send(QuadProtocol.light(true,20,c,scene.brightness,scene.speed)));
            } else if(!scene.on) {
                send(QuadProtocol.lightPower(false,scene.zones || LiveEffects.valid(scene.mode)?0:scene.mode,c,scene.brightness,scene.speed));
            } else {
                byte[] settings=scene.zones?QuadProtocol.zones(true,scene.mode,scene.colors,scene.brightness,scene.speed)
                        :QuadProtocol.light(true,scene.mode,c,scene.brightness,scene.speed);
                send(QuadProtocol.lightPower(true,scene.mode==19?0:scene.mode,c,scene.brightness,scene.speed),settings);
            }
        } else if(tab==1) {
            if(group>=device.fanCount) {alert(L.s("Fan group unavailable","Groupe indisponible"),L.s("This fan group was not detected.","Ce groupe n’a pas été détecté."));return;}
            int profile=fanMode[group];
            byte[] data=QuadProtocol.fan(group,profile,speed[group]);
            String setting=fans[profile]+(profile==3?L.s(" at "," à ")+speed[group]+L.s("%"," %"):"");
            confirm(L.s("Change fan settings?","Modifier la ventilation ?"),groups[group]+"   ·   "+setting+L.s("\n\nCheck the case temperature after this change.","\n\nSurveille la température du boîtier après ce changement."),L.s("Apply","Appliquer"),()->send(data));
        } else {
            byte[] data=QuadProtocol.vents(open);
            confirm(open?L.s("Open vents?","Ouvrir les volets ?"):L.s("Close vents?","Fermer les volets ?"),L.s("Make sure all four vents can move freely. Keep your fingers clear.","Assure-toi que les quatre volets peuvent bouger librement. Garde les doigts à distance."),open?L.s("Open","Ouvrir"):L.s("Close","Fermer"),()->send(data));
        }
    }
}
