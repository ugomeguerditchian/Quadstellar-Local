using System;
using System.Collections.Generic;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Threading;
using System.Windows.Interop;
using UiLanguage=Quadstellar.Language;
using Automation=System.Windows.Automation.AutomationProperties;
using Forms=System.Windows.Forms;

namespace Quadstellar;

public partial class MainWindow : Window
{
    readonly RelayEngine engine;
    readonly DispatcherTimer timer=new() { Interval=TimeSpan.FromMilliseconds(40) };
    readonly Forms.NotifyIcon tray=new();
    readonly List<Button> tiles=new();
    enum Page { Studio, Lighting, Case }
    Page page;
    readonly int[] zoneColors=[0x5FF0DC,0x4690FF,0xA273FF,0xFF4584,0xFF9341,0xFFEA82];
    static readonly int[] Palette=[0x5FF0DC,0x4690FF,0xA273FF,0xFF4584,0xFF9341,0xFFEA82,0xFFFFFF,0x000000];
    static readonly int[] CommonModes=[0,1,6,4,9,5,10,18];
    readonly int[] fanProfiles=[1,1], fanSpeeds=[100,100];
    int fanGroup, zone, globalColor=0x5FF0DC, nativeMode;
    bool byZone, updatingColor, refreshing, pairing;
    long nextReading;
    int mode=106,tint=0x5FF0DC;
    long epoch=Environment.TickCount64, checkNetwork;
    bool quitting, checking, networkPage, applying;
    long checkUpdates;
    TaskCompletionSource<bool>? pending;
    readonly Brush mint=Paint(0x60E6CF), ink=Paint(0xF0F6FF), sub=Paint(0xA8BBCE), panel=Paint(0x152232), active=Paint(0x16353B);
    [DllImport("dwmapi.dll")]
    static extern int DwmSetWindowAttribute(IntPtr handle,int attribute,ref int value,int size);

    public MainWindow() : this(new LocalData()) { }

    internal MainWindow(LocalData store) {
        InitializeComponent();
        engine=new RelayEngine(store);
        engine.Changed=Refresh;
        engine.Approve=Approve;
        engine.OnStudio=s=>{
            tint=s.Rgb; Speed.Value=s.Speed; Brightness.Value=s.Brightness;
            Select(s.Mode);
        };
        SourceInitialized+=(_,_)=>{
            int dark=1;
            DwmSetWindowAttribute(new WindowInteropHelper(this).Handle,20,ref dark,sizeof(int));
        };
        Closing+=(_,e)=>{ if(!quitting) {e.Cancel=true; Hide();} };
        StateChanged+=(_,_)=>{ if(WindowState==WindowState.Minimized) Hide(); };
        PreviewKeyDown+=(_,e)=>{ if(e.Key==System.Windows.Input.Key.Escape && Overlay.IsVisible && !pairing) CloseLayer(); };
        Speed.ValueChanged+=(_,_)=>Labels();
        Brightness.ValueChanged+=(_,_)=>Labels();
        for(int i=0;i<LiveEffects.Count;i++) {
            int m=100+i;
            Button tile=new() { Margin=new Thickness(4),Padding=new Thickness(13,5,13,5), HorizontalContentAlignment=HorizontalAlignment.Stretch };
            tile.Click+=(_,_)=>Select(m);
            tiles.Add(tile); Tiles.Children.Add(tile);
        }
        if(engine.Current is Scene s) { tint=s.Rgb; Speed.Value=s.Speed; Brightness.Value=s.Brightness; mode=s.Mode; }
        foreach(var slider in new[]{Red,Green,Blue}) slider.ValueChanged+=(_,_)=>{
            if(updatingColor) return;
            SetColor((int)Red.Value<<16 | (int)Green.Value<<8 | (int)Blue.Value);
        };
        FixedSpeed.ValueChanged+=(_,_)=>{
            fanSpeeds[fanGroup]=(int)FixedSpeed.Value;
            FanPercent.Text=fanSpeeds[fanGroup]+L("%"," %");
        };
        Localize();
    }

    internal void Launch(bool hidden) {
        tray.Text="Quadstellar Local";
        tray.Icon=System.Drawing.Icon.ExtractAssociatedIcon(Environment.ProcessPath!);
        tray.DoubleClick+=(_,_)=>Restore();
        var menu=new Forms.ContextMenuStrip();
        menu.Items.Add("",null,(_,_)=>Restore());
        menu.Items.Add("",null,async (_,_)=>await engine.SetAsync(null));
        menu.Items.Add("",null,(_,_)=>Quit());
        tray.ContextMenuStrip=menu;
        LocalizeTray();
        tray.Visible=true;
        timer.Tick+=Tick;
        timer.Start();
        checkUpdates=Environment.TickCount64+3600000;
        if(!hidden) Restore(); else _=ReleaseCheck.CheckAsync(this,false);
    }
    static string L(string english,string french) => UiLanguage.Text(english,french);
    void LocalizeTray() {
        if(tray.ContextMenuStrip is not { } menu) return;
        menu.Items[0].Text=L("Open Quadstellar", "Ouvrir Quadstellar");
        menu.Items[1].Text=L("Stop Studio", "Arrêter le Studio");
        menu.Items[2].Text=L("Quit", "Quitter");
    }
    void Localize() {
        SettingsButton.Content=L("Settings", "Réglages");
        LightTitle.Text=L("Brightness", "Luminosité");
        SpeedTitle.Text=L("Speed", "Vitesse");
        LightTab.Content=L("Lighting","Éclairage");
        CaseTab.Content=L("Case controls","Boîtier");
        Connect.Content=L("Connect case","Connecter le boîtier");
        Stop.Content=L("Stop", "Arrêter");
        Power.Content=L("Lights off", "Éteindre");
        Power.ToolTip=L("Turn off the LEDs", "Éteindre les LED");
        Automation.SetName(Model,L("Quadstellar front panel preview", "Aperçu de la façade du Quadstellar"));
        Automation.SetName(Brightness,LightTitle.Text);
        Automation.SetName(Speed,SpeedTitle.Text);
        LocalizeTray();
        Labels(); ShowPage(page); Refresh();
    }
    internal void Restore() {
        Show(); WindowState=WindowState.Normal; Activate();
        _=ReleaseCheck.CheckAsync(this,false);
    }
    void Quit() {
        quitting=true; pending?.TrySetResult(false);
        timer.Stop(); tray.Visible=false; tray.Dispose(); engine.Dispose();
        Application.Current.Shutdown();
    }
    void Refresh() {
        Connect.Visibility=engine.Paired?Visibility.Collapsed:Visibility.Visible;
        Pair.Content=engine.Paired?L("Phone paired", "Téléphone associé"):L("Pair my phone", "Associer mon téléphone");
        if(engine.Direct) Pair.Content=L("Direct connection","Connexion directe");
        State.Text=engine.Status;
        State.ToolTip=engine.Status;
        Dot.Fill=engine.Ready?mint:engine.Paired?Paint(0xFFBD77):sub;
        Stop.IsEnabled=engine.Playing; Power.IsEnabled=engine.Paired;
        Apply.Content=engine.Paired?L("Apply to case", "Appliquer au boîtier"):L("Connect to apply", "Connecter pour appliquer");
        if(page==Page.Case) UpdateMonitor();
        if(networkPage && engine.Paired && pending==null) CloseLayer();
    }
    static SolidColorBrush Paint(int rgb) {
        var b=new SolidColorBrush(Color.FromRgb((byte)(rgb>>16),(byte)(rgb>>8),(byte)rgb));
        b.Freeze(); return b;
    }
    static int Fade(int c,int brightness) {
        int result=0;
        for(int n=0;n<24;n+=8) result|=(((c>>n)&255)*brightness/100)<<n;
        return result;
    }
    void Select(int selected) {
        mode=selected; epoch=Environment.TickCount64;
        if(page!=Page.Studio) return;
        EffectTitle.Text=LiveEffects.Name(mode,UiLanguage.French); EffectInfo.Text=LiveEffects.Description(mode,UiLanguage.French);
        for(int i=0;i<tiles.Count;i++) {
            int m=i+100;
            var button=tiles[i];
            button.ToolTip=LiveEffects.Description(m,UiLanguage.French);
            bool current=m==selected;
            button.Background=current?active:panel;
            button.BorderBrush=current?mint:Paint(0x203142);
            var contents=new StackPanel();
            var header=new DockPanel();
            if(current) {
                var mark=new TextBlock{Text="✓",Foreground=mint};
                DockPanel.SetDock(mark,Dock.Right); header.Children.Add(mark);
            }
            header.Children.Add(new TextBlock{Text=LiveEffects.Name(m,UiLanguage.French),FontSize=15,Foreground=current?mint:ink});
            contents.Children.Add(header);
            var brush=new LinearGradientBrush{StartPoint=new Point(0,.5),EndPoint=new Point(1,.5)};
            for(int j=0;j<=32;j++) {
                int sample=LiveEffects.Color(m,tint,0,j/32.0);
                brush.GradientStops.Add(new GradientStop(Paint(sample).Color,j/32.0));
            }
            contents.Children.Add(new Border{Background=brush,Height=6,CornerRadius=new CornerRadius(4),Margin=new Thickness(0,8,0,0)});
            button.Content=contents;
            Automation.SetName(button,LiveEffects.Name(m,UiLanguage.French));
        }
        Tints.Children.Clear();
        Tints.Visibility=LiveEffects.Tintable(mode)?Visibility.Visible:Visibility.Collapsed;
        foreach(int rgb in new[]{0x5FF0DC,0x4690FF,0xA273FF,0xFF4584,0xFF9341,0xFFEA82,0xFFFFFF}) {
            var b=new Button {Background=Paint(rgb),BorderBrush=tint==rgb?ink:Brushes.Transparent,Height=23,Width=30,Margin=new Thickness(0,0,8,0),Padding=new Thickness(0),ToolTip="#"+rgb.ToString("X6")};
            b.Click+=(_,_)=>{tint=rgb;Select(mode);};
            Tints.Children.Add(b);
        }
        Draw();
    }
    void Labels() {
        LightLabel.Text=Brightness.Value.ToString("0")+L("%"," %");
        SpeedLabel.Text=Speed.Value.ToString("0")+L("%"," %");
    }
    Scene Draft()=>page==Page.Lighting
        ?new(nativeMode,globalColor,(int)Brightness.Value,(int)Speed.Value,true,byZone,byZone?(int[])zoneColors.Clone():null)
        :new(mode,tint,(int)Brightness.Value,(int)Speed.Value);
    void Draw() {
        if(page==Page.Lighting) { DrawNative(); return; }
        if(page==Page.Case) {
            var live=engine.Ready?engine.Current:null;
            if(live==null) Model.SetLights([0,0,0,0,0,0]);
            else Model.SetLights(live.Sample(engine.Phase(live)).Select(c=>Fade(c,live.Brightness)).ToArray());
            return;
        }
        Scene s=Draft();
        bool playing=engine.Ready && engine.Current is Scene x && x.Mode==mode && x.Brightness==s.Brightness && x.Speed==s.Speed && (x.Rgb&0xffffff)==tint;
        string label=playing?L("LIVE", "EN DIRECT"):L("PREVIEW", "APERÇU");
        if(ModeLabel.Text!=label) ModeLabel.Text=label;
        double phase=playing?engine.Phase(s):((Environment.TickCount64-epoch)*.001/LiveEffects.PeriodSeconds(mode,s.Speed))%1;
        var colors=s.Sample(phase);
        for(int i=0;i<6;i++) colors[i]=Fade(colors[i],s.Brightness);
        Model.SetLights(colors);
    }

    async void Tick(object? sender,EventArgs e) {
        long now=Environment.TickCount64;
        if(IsVisible && WindowState!=WindowState.Minimized) Draw();
        if(now>=checkUpdates) {
            checkUpdates=now+3600000;
            _=ReleaseCheck.CheckAsync(this,false);
        }
        if(checking || quitting) return;
        checking=true;
        try {
            if(now>=checkNetwork && (engine.Paired || engine.Inviting)) {
                checkNetwork=now+6000;
                var all=Adapter.All();
                var current=all.FirstOrDefault(a=>a==engine.Network)??all.FirstOrDefault(a=>a.Key==(engine.NetworkId??engine.Network?.Key));
                await engine.BindAsync(current);
            }
            await engine.TickAsync();
            if(page==Page.Case && IsVisible && engine.Ready && !refreshing && !applying && now>=nextReading)
                await GetReadings(false);
        } finally {checking=false;}
    }

    async Task ApplyScene(Scene? scene) {
        if(applying) return;
        if(!engine.Paired) { ConnectClick(this,new RoutedEventArgs()); return; }
        if(scene is {Mode:20,On:true} && !Confirm(L("Switch to motherboard control? Check that the sync cable is connected first.",
                "Passer à la carte mère ? Vérifie d’abord que le câble de synchronisation est branché."))) return;
        applying=true;
        try {
            var reply=await engine.SetAsync(scene);
            Refresh(); State.Text=reply.Message.Local;
        } finally {applying=false;}
    }
    async void ApplyClick(object sender,RoutedEventArgs e)=>await ApplyScene(Draft());
    async void StopClick(object sender,RoutedEventArgs e)=>await ApplyScene(null);
    async void PowerClick(object sender,RoutedEventArgs e)=>await ApplyScene(new Scene(0,0,80,50,false));

    static Visibility Visible(bool show)=>show?Visibility.Visible:Visibility.Collapsed;
    void Choose(Button b,bool selected) {
        b.Background=selected?active:panel;
        b.Foreground=selected?mint:sub;
        b.BorderBrush=selected?Paint(0x39847D):Paint(0x203142);
        Automation.SetHelpText(b,selected?L("Selected","Sélectionné"):"");
    }
    void StudioClick(object sender,RoutedEventArgs e)=>ShowPage(Page.Studio);
    void LightClick(object sender,RoutedEventArgs e)=>ShowPage(Page.Lighting);
    void CaseClick(object sender,RoutedEventArgs e)=>ShowPage(Page.Case);
    void ShowPage(Page selected) {
        page=selected;
        Choose(StudioTab,page==Page.Studio);
        Choose(LightTab,page==Page.Lighting);
        Choose(CaseTab,page==Page.Case);
        Tiles.Visibility=Visible(page==Page.Studio);
        LightPage.Visibility=Visible(page==Page.Lighting);
        ControlsPage.Visibility=MonitorPanel.Visibility=Visible(page==Page.Case);
        EffectDetails.Visibility=LightActions.Visibility=Visible(page!=Page.Case);
        BrightnessGroup.Visibility=SpeedGroup.Visibility=Visibility.Visible;
        if(page==Page.Studio) {
            ZoneCount.Text=L("12 effects  /  6 zones","12 effets  /  6 zones");
            Select(mode);
        } else if(page==Page.Lighting) {
            LightPage.ScrollToTop();
            SetupLighting();
        } else {
            ControlsPage.ScrollToTop();
            nextReading=0;
            SetupControls();
        }
        Draw();
    }

    // Built-in effects play on the case after a single settings command.
    static string NativeName(int id)=>id switch {
        0=>L("Solid","Fixe"), 1=>L("Breathing","Respiration"), 6=>"Flash",
        4=>L("Alternating breathing","Respiration alternée"), 9=>L("Alternating flash","Flash alterné"),
        5=>L("Circular breathing","Respiration circulaire"), 10=>L("Circular flash","Flash circulaire"),
        18=>L("Clock","Horloge"), 19=>L("Clock 2","Horloge 2"), 3=>L("Seven colors","Sept couleurs"),
        16=>L("Neon","Néon"), 21=>L("Multicolor clock","Horloge multicolore"),
        22=>L("Multicolor flow","Flux multicolore"), 20=>L("Motherboard","Carte mère"),
        _=>throw new ArgumentOutOfRangeException(nameof(id))
    };
    void AllClick(object sender,RoutedEventArgs e)=>ChangeScope(false);
    void ZonesClick(object sender,RoutedEventArgs e)=>ChangeScope(true);
    void ChangeScope(bool separate) {
        if(byZone==separate) return;
        byZone=separate;
        if(!CommonModes.Contains(nativeMode)) nativeMode=0;
        SetupLighting();
    }
    void NativeClick(object sender,RoutedEventArgs e) {
        Layer(L("Built-in effects","Effets intégrés"));
        var choices=new System.Windows.Controls.Primitives.UniformGrid{Columns=2};
        Panel.Children.Add(choices);
        foreach(int id in CommonModes.Concat(byZone?new[]{19}:new[]{3,16,21,22,20})) {
            var b=new Button{Content=NativeName(id),Padding=new Thickness(6,10,6,10),Margin=new Thickness(3)};
            Choose(b,id==nativeMode);
            b.Click+=(_,_)=>{ nativeMode=id; CloseLayer(); SetupLighting(); };
            choices.Children.Add(b);
        }
        AddButton(L("Cancel","Annuler"),CloseLayer);
    }
    void SetupLighting() {
        ModeLabel.Text=L("COLOR PREVIEW","APERÇU COULEUR");
        ZoneCount.Text=L("BUILT IN","INTÉGRÉ");
        EffectTitle.Text=NativeTitle.Text=NativeName(nativeMode);
        NativeLabel.Text=L("Effect","Effet");
        AllZones.Content=L("All zones","Ensemble");
        ByZone.Content=L("By zone","Par zone");
        Choose(AllZones,!byZone); Choose(ByZone,byZone);
        bool hasColor=byZone || CommonModes.Contains(nativeMode);
        Mixer.Visibility=Visible(hasColor);
        NativeNote.Visibility=Visible(!hasColor);
        NativeNote.Text=nativeMode==20
            ?L("Requires the motherboard sync cable. Select another effect to regain control.",
               "Le câble de synchronisation doit être branché. Choisis un autre effet pour reprendre le contrôle.")
            :L("The case chooses the colors. Adjust brightness and speed on the left.",
               "Le boîtier choisit ses couleurs. Règle la luminosité et la vitesse à gauche.");
        EffectInfo.Text=nativeMode==20?L("The motherboard sets the colors. No preview is available.","La carte mère gère les couleurs. L’aperçu est indisponible.")
            :nativeMode==0?L("The case keeps these colors when you quit the app.","Le boîtier conserve ces couleurs quand tu quittes l’application.")
            :L("Color preview only. The case runs the animation on its own.","Aperçu des couleurs. Le boîtier gère l’animation en autonomie.");
        BrightnessGroup.Visibility=Visible(nativeMode!=20);
        SpeedGroup.Visibility=Visible(nativeMode is not 0 and not 20);
        Tints.Visibility=Visibility.Collapsed;
        ZonePicker.Visibility=Visible(byZone);
        ZonePicker.Children.Clear();
        var names=new[]{L("Top","Haut"),L("Right","Droite"),L("Bottom","Bas"),L("Left","Gauche"),L("Outline","Contour"),L("Center","Centre")};
        for(int i=0;i<6;i++) {
            int index=i;
            var b=new Button{Margin=new Thickness(3),Padding=new Thickness(6,8,6,8)};
            var line=new StackPanel{Orientation=Orientation.Horizontal};
            line.Children.Add(new Border{Background=Paint(zoneColors[i]),CornerRadius=new CornerRadius(8),Width=15,Height=15,Margin=new Thickness(0,0,9,0)});
            line.Children.Add(new TextBlock{Text=names[i]});
            b.Content=line;
            Choose(b,i==zone);
            Automation.SetName(b,names[i]);
            b.Click+=(_,_)=>{ zone=index; SetupLighting(); };
            ZonePicker.Children.Add(b);
        }
        ColorTitle.Text=byZone?names[zone]:L("Color","Couleur");
        RLabel.Text=L("Red","Rouge"); GLabel.Text=L("Green","Vert"); BLabel.Text=L("Blue","Bleu");
        Automation.SetName(Red,RLabel.Text); Automation.SetName(Green,GLabel.Text); Automation.SetName(Blue,BLabel.Text);
        Swatches.Children.Clear();
        foreach(int c in Palette) {
            var swatch=new Button{Background=Paint(c),Margin=new Thickness(3),Height=30,Padding=new Thickness(),ToolTip="#"+c.ToString("X6")};
            Automation.SetName(swatch,"#"+c.ToString("X6"));
            swatch.Click+=(_,_)=>SetColor(c);
            Swatches.Children.Add(swatch);
        }
        SetColor(byZone?zoneColors[zone]:globalColor);
    }
    void SetColor(int c) {
        if(byZone) {
            zoneColors[zone]=c;
            var b=(Button)ZonePicker.Children[zone];
            ((Border)((StackPanel)b.Content).Children[0]).Background=Paint(c);
        } else globalColor=c;
        updatingColor=true;
        Red.Value=c>>16&255; Green.Value=c>>8&255; Blue.Value=c&255;
        updatingColor=false;
        RValue.Text=Red.Value.ToString("0"); GValue.Text=Green.Value.ToString("0"); BValue.Text=Blue.Value.ToString("0");
        Hex.Text="#"+c.ToString("X6");
        for(int i=0;i<Palette.Length;i++) ((Button)Swatches.Children[i]).BorderBrush=Palette[i]==c?ink:Paint(0x304356);
        DrawNative();
    }
    void DrawNative() {
        int[] colors=nativeMode switch {
            20=>[0,0,0,0,0,0],
            3 or 16 or 21 or 22=>[0xFF4648,0xF9B743,0x60F095,0x3996FF,0x845EEF,0xFA5496],
            _=>byZone?zoneColors:Enumerable.Repeat(globalColor,6).ToArray()
        };
        Model.SetLights(colors.Select(c=>Fade(c,(int)Brightness.Value)).ToArray());
    }

    // Sensor values are last received measurements, never UI input or guessed values.
    static string FanName(int i)=>i switch {
        0=>"Performance", 1=>"Normal", 2=>L("Quiet","Silencieux"), _=>L("Fixed speed","Vitesse fixe")
    };
    void SetupControls() {
        MonitorTitle.Text=L("Monitor","Suivi");
        CaseTempLabel.Text=L("Case temperature","Température");
        FanIn.Content=IntakeLabel.Text=L("Intake","Admission");
        FanOut.Content=ExhaustLabel.Text=L("Exhaust","Extraction");
        FansTitle.Text=L("Fans","Ventilation");
        Automation.SetName(FixedSpeed,FanName(3));
        VentsTitle.Text=L("Motorized vents","Volets motorisés");
        VentsOpen.Content=L("Open vents","Ouvrir les volets");
        VentsClose.Content=L("Close vents","Fermer les volets");
        VentsHint.Text=L("All four vents move together. Check clearance before moving them.",
                "Les quatre volets bougent ensemble. Dégage la façade avant toute manœuvre.");
        FanProfiles.Children.Clear();
        for(int i=0;i<4;i++) {
            int p=i;
            var button=new Button{Margin=new Thickness(4),Padding=new Thickness(11,10,11,10),HorizontalContentAlignment=HorizontalAlignment.Stretch};
            var layout=new DockPanel();
            var meter=new StackPanel{Orientation=Orientation.Horizontal,VerticalAlignment=VerticalAlignment.Center};
            DockPanel.SetDock(meter,Dock.Right);
            for(int j=0;j<4;j++) meter.Children.Add(new Border{
                Height=5+3*j,Width=4,CornerRadius=new CornerRadius(1.5),Margin=new Thickness(3,0,0,0),
                VerticalAlignment=VerticalAlignment.Bottom,
                Background=i==3?Paint(0x9FB3FF):j<4-i?mint:Paint(0x3D5063)
            });
            layout.Children.Add(meter);
            layout.Children.Add(new TextBlock{Text=FanName(i)});
            button.Content=layout;
            Automation.SetName(button,FanName(i));
            button.Click+=(_,_)=>{fanProfiles[fanGroup]=p;FanChoice();};
            FanProfiles.Children.Add(button);
        }
        FanChoice(); UpdateMonitor();
    }
    void IntakeClick(object sender,RoutedEventArgs e) { fanGroup=0; FanChoice(); }
    void ExhaustClick(object sender,RoutedEventArgs e) { fanGroup=1; FanChoice(); }
    void FanChoice() {
        Choose(FanIn,fanGroup==0); Choose(FanOut,fanGroup==1);
        int profile=fanProfiles[fanGroup];
        for(int i=0;i<FanProfiles.Children.Count;i++) Choose((Button)FanProfiles.Children[i],i==profile);
        FanSlider.Visibility=Visible(profile==3);
        FixedSpeed.Value=fanSpeeds[fanGroup];
        FanPercent.Text=fanSpeeds[fanGroup]+L("%"," %");
        FanAdvice.Text=profile==3?L("Fixed speed overrides automatic fan control. Monitor case temperature.",
                "La vitesse fixe désactive la régulation automatique de ce groupe. Surveille la température.")
            :L("Only the selected fan group will change. Check the readings after applying.",
                "Seul le groupe choisi sera modifié. Vérifie les mesures après l’envoi.");
    }
    void UpdateMonitor() {
        bool ready=engine.Ready && engine.Paired;
        var sample=ready?engine.Readings:null;
        ModeLabel.Text=L("CASE","BOÎTIER");
        ZoneCount.Text=engine.Firmware.Length>0?L("Firmware ","Micrologiciel ")+engine.Firmware:
            engine.Direct?L("Direct","Direct"):engine.Paired?L("Via phone pairing","Via Android"):L("Offline","Hors ligne");
        ReadNow.Content=refreshing?"…":L("Refresh","Actualiser");
        ReadNow.IsEnabled=engine.Paired && !refreshing && !applying;
        CaseTemp.Text=sample?.Celsius is double t?t.ToString("0.0",UiLanguage.French?
            System.Globalization.CultureInfo.GetCultureInfo("fr-FR"):System.Globalization.CultureInfo.InvariantCulture)+" °C":"— °C";
        string Rpm(int? v)=>(v?.ToString()??"—")+L(" RPM"," tr/min");
        IntakeReading.Text=Rpm(sample?.Intake);
        ExhaustReading.Text=Rpm(sample?.Exhaust);
        MonitorNote.Text=ready?L("Readings refresh every 10 seconds on this tab.","Mesures toutes les 10 secondes dans cet onglet.")
            :L("Connect your case to see live readings.","Connecte le boîtier pour afficher les mesures.");
        FanOut.IsEnabled=!engine.Paired || engine.FanCount>=2;
        if(!FanOut.IsEnabled && fanGroup==1) {fanGroup=0;FanChoice();}
        SetFan.Content=engine.Paired?L("Apply fan settings","Appliquer la ventilation"):L("Connect case","Connecter le boîtier");
        SetFan.IsEnabled=!applying && (!engine.Paired || ready);
        VentsOpen.IsEnabled=VentsClose.IsEnabled=ready && !applying;
    }
    async void ReadClick(object sender,RoutedEventArgs e)=>await GetReadings(true);
    async Task GetReadings(bool manual) {
        if(refreshing || applying || !engine.Paired) return;
        refreshing=true;
        UpdateMonitor();
        try {
            var result=await engine.RefreshAsync();
            if(manual && page==Page.Case) State.Text=result.Message.Local;
        } finally {
            nextReading=Environment.TickCount64+10000;
            refreshing=false;
            if(page==Page.Case) UpdateMonitor();
        }
    }
    bool Confirm(string message)=>MessageBox.Show(this,message,"Quadstellar Local",MessageBoxButton.YesNo,
        MessageBoxImage.Warning,MessageBoxResult.No)==MessageBoxResult.Yes;
    async void SendFan(object sender,RoutedEventArgs e) {
        if(!engine.Paired) { ConnectClick(this,new RoutedEventArgs());return; }
        int group=fanGroup, profile=fanProfiles[group], speed=fanSpeeds[group];
        string settings=(group==0?FanIn.Content:FanOut.Content)+"  ·  "+FanName(profile)
            +(profile==3?"  "+speed+L("%"," %"):"");
        await CaseCommand(settings+"\n\n"+L("Apply this setting to the selected fan group? Check RPM and case temperature afterwards.",
                "Appliquer ce réglage au groupe choisi ? Surveille ensuite les tours par minute et la température."),
            ()=>engine.FanAsync(group,profile,speed));
    }
    async void OpenClick(object sender,RoutedEventArgs e)=>await ChangeVents(true);
    async void ShutClick(object sender,RoutedEventArgs e)=>await ChangeVents(false);
    Task ChangeVents(bool open)=>CaseCommand((open?L("Open all four vents?","Ouvrir les quatre volets ?"):
            L("Close all four vents? Check airflow and temperature afterwards.","Fermer les quatre volets ? Vérifie ensuite le débit d’air et la température."))
            +"\n\n"+L("Keep fingers and objects away from the front panels.","Éloigne tes doigts et tout objet des volets."),
            ()=>engine.VentsAsync(open));
    async Task CaseCommand(string question,Func<Task<RelayEngine.Result>> send) {
        if(applying || !engine.Ready || !Confirm(question) || !engine.Ready) return;
        applying=true; UpdateMonitor();
        try {
            var result=await send();
            State.Text=result.Message.Local;
            nextReading=Environment.TickCount64+2000;
        } finally {applying=false; UpdateMonitor();}
    }

    void DirectDetails() {
        Layer(L("Direct connection","Connexion directe"));
        Text(engine.Status,15,mint,true);
        Text(L("Case address     ","Adresse du boîtier     ")+engine.CaseIp,16,ink);
        if(engine.Firmware.Length>0) Text(L("Firmware     ","Micrologiciel     ")+engine.Firmware);
        Text(L("The PC controls this case without a phone. Disconnecting removes the link from this PC only.",
            "Le PC pilote ce boîtier sans téléphone. La déconnexion retire le lien de ce PC uniquement."));
        AddButton(L("Close","Fermer"),CloseLayer,true);
        AddButton(L("Disconnect case","Déconnecter le boîtier"),async ()=>{
            if(!Confirm(L("Stop Studio playback and disconnect this case from this PC? This will not reset the controller.",
                  "Arrêter le Studio et déconnecter ce boîtier du PC ? Le contrôleur ne sera pas réinitialisé."))) return;
            await engine.ForgetAsync(); CloseLayer();
        });
    }
    void ConnectClick(object sender,RoutedEventArgs e) {
        if(pairing || pending!=null) return;
        if(engine.Direct) { DirectDetails();return; }
        if(engine.Inviting || engine.Paired) { PairClick(this,e);return; }
        Layer(L("Connect case","Connecter le boîtier"));
        Text(L("Already using Android? Pair your phone to keep its existing association. A direct connection can replace that pairing.",
               "Tu utilises déjà Android ? Associe ton téléphone pour conserver son lien. Une connexion directe peut remplacer cette association."),14,Paint(0xFFD19D));
        AddButton(L("Pair my phone","Associer mon téléphone"),()=>PairClick(this,e)).Margin=new Thickness(0,0,0,16);
        Text(L("Direct connection","Connexion directe"),17,ink,true);
        Text(L("Choose the PC adapter and enter the case’s private IPv4 address from your router. Both devices must be on the same local network.",
               "Choisis l’interface du PC et saisis l’adresse IPv4 privée du boîtier indiquée par ta box. Ils doivent être sur le même réseau local."));
        var networks=Adapter.All();
        if(networks.Count==0) {
            Text(L("No local IPv4 address available.","Aucune adresse IPv4 locale disponible."),15,mint);
            AddButton(L("Refresh","Actualiser"),()=>ConnectClick(this,e),true);
        } else {
            var adapter=new ComboBox{ItemsSource=networks,SelectedIndex=0,Padding=new Thickness(7),MaxWidth=423,Margin=new Thickness(0,0,0,12)};
            Automation.SetName(adapter,L("PC network adapter","Interface réseau du PC"));
            Panel.Children.Add(adapter);
            string label=L("Case IPv4 address","Adresse IPv4 du boîtier");
            Text(label,14,ink,true).Margin=new Thickness(0,0,0,4);
            var input=new TextBox{MaxLength=15,FontSize=16,Padding=new Thickness(8,6,8,6),Foreground=ink,
                Background=Paint(0x0C1726),CaretBrush=mint,BorderBrush=Paint(0x3D566E)};
            Automation.SetName(input,label);
            Panel.Children.Add(input);
            var note=Text("",14,Paint(0xFFD19D)); note.Margin=new Thickness(0,4,0,0);
            AddButton(L("Connect directly","Connecter directement"),async ()=>{
                if(pairing || adapter.SelectedItem is not Adapter net) return;
                string ip=input.Text.Trim();
                if(!net.Peer(ip)) {
                    note.Text=L("Enter a different private IPv4 address on this subnet.",
                        "Saisis une autre adresse IPv4 privée sur ce sous-réseau."); return;
                }
                if(!Confirm(L($"Pair this PC directly with the case at {ip}? This can replace an existing phone pairing. No reset will be sent.",
                    $"Associer ce PC au boîtier à l’adresse {ip} ? Cela peut remplacer l’association du téléphone. Aucune réinitialisation ne sera envoyée."))) return;
                pairing=true; Panel.IsEnabled=false;
                note.Text=L("Checking the case…","Vérification du boîtier…");
                try {
                    var reply=await engine.PairCaseAsync(net,ip);
                    if(reply.Ok) { CloseLayer(); nextReading=0; }
                    else note.Text=reply.Message.Local;
                } finally { pairing=false; Panel.IsEnabled=true; }
            },true);
        }
        AddButton(L("Cancel","Annuler"),CloseLayer);
    }

    void Layer(string title) {
        Panel.Children.Clear();
        LayerScroll.ScrollToTop();
        Workspace.IsEnabled=false;
        Overlay.Visibility=Visibility.Visible;
        Text(title,22,ink,true);
    }
    void CloseLayer() {
        pending?.TrySetResult(false);
        networkPage=false; Overlay.Visibility=Visibility.Collapsed; Workspace.IsEnabled=true;
    }
    TextBlock Text(string text,int size=14,Brush? color=null,bool bold=false) {
        var t=new TextBlock{Text=text, FontSize=size, TextWrapping=TextWrapping.Wrap, Foreground=color??sub,
            FontWeight=bold?FontWeights.SemiBold:FontWeights.Normal,Margin=new Thickness(0,0,0,11)};
        Panel.Children.Add(t);return t;
    }
    Button AddButton(string label,Action click,bool primary=false) {
        var b=new Button{Content=label,Margin=new Thickness(0,7,0,0),Background=primary?mint:Paint(0x26394D),
            Foreground=primary?Paint(0x0B1920):ink};
        b.Click+=(_,_)=>click();
        Panel.Children.Add(b);
        return b;
    }
    void PairClick(object sender,RoutedEventArgs e) {
        if(pending!=null) return;
        if(engine.Direct) { DirectDetails(); return; }
        networkPage=!engine.Paired;
        Layer(engine.Paired?L("Windows relay", "Relais Windows"):L("Pair my phone", "Associer mon téléphone"));
        if(engine.Paired) {
            Text(engine.Status,15,mint,true);
            Text(engine.Network==null?L("Waiting for the paired network.", "En attente du réseau associé."):L("PC address     ", "Adresse du PC     ")+engine.Network.Ip,16,ink);
            Text(L("On Android, choose an effect and tap “Apply via PC”. You can now lock the phone. Keep the PC awake and connected to the network.",
                "Sur Android, choisis un effet puis touche « Appliquer via le PC ». Tu peux ensuite verrouiller le téléphone. Le PC doit rester éveillé et connecté au réseau."));
            Text(L("If the address changes, update it in the PC menu on your phone.",
                "Si l’adresse change, modifie-la dans le menu PC sur ton téléphone."));
            AddButton(L("Close", "Fermer"),CloseLayer,true);
            AddButton(L("Unpair phone", "Dissocier le téléphone"),async ()=>{
                if(MessageBox.Show(this,L("Stop Studio and remove this phone from the Windows relay? Your phone will stay paired with the case.",
                "Arrêter le Studio et retirer ce téléphone du relais Windows ? Le boîtier restera associé à ton téléphone."),"Quadstellar Local",MessageBoxButton.YesNo,MessageBoxImage.Question,MessageBoxResult.No)==MessageBoxResult.Yes) {
                    await engine.ForgetAsync(); CloseLayer();
                }
            });
            return;
        }
        if(engine.Inviting && engine.Network!=null) { ShowInvite();return; }
        Text(L("1. Update Quadstellar Local on Android without uninstalling it. Connect to your case in the app.",
                "1. Mets à jour Quadstellar Local sur Android sans le désinstaller. Connecte le boîtier dans l’application."));
        Text(L("2. Select the PC network adapter on the same network as your phone and case.",
                "2. Choisis l’interface du PC sur le même réseau que ton téléphone et le boîtier."));
        var networks=Adapter.All();
        if(networks.Count==0) {
            Text(L("No local IPv4 address available.", "Aucune adresse IPv4 locale disponible."),15,mint);
            AddButton(L("Refresh", "Actualiser"),()=>PairClick(this,new RoutedEventArgs()),true);
        } else {
            var combo=new ComboBox {ItemsSource=networks,SelectedIndex=0,Padding=new Thickness(8),FontSize=14,Margin=new Thickness(0,0,0,12)};
            Panel.Children.Add(combo);
            Text(L("Use a trusted network. If Windows asks, allow this app on your home network only. You can keep your existing case settings.",
                "Utilise un réseau de confiance. Si Windows le demande, autorise cette application uniquement sur ton réseau domestique. Aucune réinitialisation du boîtier n’est prévue."));
            AddButton(L("Show PC code", "Afficher le code du PC"),async ()=>{
                if(combo.SelectedItem is not Adapter net) return;
                await engine.BindAsync(net,true);
                if(engine.Network!=null) ShowInvite();
                else { CloseLayer(); MessageBox.Show(this,engine.Status); }
            },true);
        }
        AddButton(L("Close", "Fermer"),CloseLayer);
    }
    void ShowInvite() {
        Layer(L("Pair your phone", "Relier le téléphone"));
        Text(L("On Android, open PC, tap Pair my PC and enter the details below. This invitation is valid for five minutes.",
                "Sur Android, ouvre PC puis Relier mon PC et saisis ces informations. L’invitation reste ouverte cinq minutes."));
        Text(L("PC IPv4 address", "Adresse IPv4 du PC"),13);
        Text(engine.Network!.Ip,22,ink,true);
        Text(L("PC code", "Code du PC"),13);
        string code=string.Join(" ",Enumerable.Range(0,5).Select(i=>engine.Pin.Substring(4*i,4)));
        Text(code,22,mint,true).FontFamily=new FontFamily("Consolas");
        Text(L("Before accepting, check that the six digits match on both devices.",
                "Vérifie ensuite que les six chiffres affichés sur les deux appareils correspondent avant d’accepter."));
        AddButton(L("Cancel invitation", "Annuler l’invitation"),async ()=>{await engine.ForgetAsync();CloseLayer();});
    }
    async Task<bool> Approve(string digits) {
        Restore(); networkPage=true;
        Layer(L("Allow this phone?", "Autoriser ce téléphone ?"));
        Text(L("Your phone should display the same six digits. Only accept requests you made yourself.",
                "Les mêmes six chiffres doivent être visibles sur ton téléphone. Accepte uniquement ta propre demande."));
        Text(digits,34,mint,true);
        Text(L("The PC will check the connection to the case and save your local pairing. This request expires in 45 seconds.",
                "Le PC vérifiera la connexion au boîtier puis conservera son association locale. Cette demande expire dans 45 secondes."));
        var answer=new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
        pending=answer;
        AddButton(L("Codes match", "Les codes correspondent"),()=>answer.TrySetResult(true),true);
        AddButton(L("Decline", "Refuser"),()=>answer.TrySetResult(false));
        bool ok=await Task.WhenAny(answer.Task,Task.Delay(45000))==answer.Task && await answer.Task;
        pending=null; CloseLayer();
        return ok;
    }
    void SettingsClick(object sender,RoutedEventArgs e) {
        Layer(L("Settings", "Réglages"));
        var languageTitle=L("Language", "Langue");
        var languages=new[]{"system","en","fr"};
        var language=new ComboBox {
            ItemsSource=new[]{L("System", "Système"),"English","Français"},
            SelectedIndex=Array.IndexOf(languages,UiLanguage.Preference),
            Padding=new Thickness(9,5,9,5),Width=190
        };
        Automation.SetName(language,languageTitle);
        var row=new DockPanel{Margin=new Thickness(0,0,0,3)};
        DockPanel.SetDock(language,Dock.Right);
        row.Children.Add(language);
        row.Children.Add(new TextBlock{Text=languageTitle,Foreground=ink,VerticalAlignment=VerticalAlignment.Center});
        Panel.Children.Add(row);
        language.SelectionChanged+=(_,_)=>{
            if(language.SelectedIndex<0) return;
            string selected=languages[language.SelectedIndex];
            if(selected==UiLanguage.Preference) return;
            if(!UiLanguage.Save(selected)) {
                language.SelectedIndex=Array.IndexOf(languages,UiLanguage.Preference);
                MessageBox.Show(this,L("Could not save your language.", "Impossible d’enregistrer la langue."));
                return;
            }
            Localize();
            SettingsClick(this,new RoutedEventArgs());
        };
        var launch=new CheckBox{Content=L("Start when I sign in to Windows", "Lancer à l’ouverture de ma session Windows"),IsChecked=Program.Startup};
        Panel.Children.Add(launch);
        launch.Click+=(_,_)=>{
            try {Program.Startup=launch.IsChecked==true;}
            catch {launch.IsChecked=false;MessageBox.Show(this,L("Could not change the Windows startup setting.",
                "Impossible de modifier le démarrage Windows."));}
        };
        Text(L("The relay starts in the system tray and resumes the last active Studio effect. Closing the window keeps the relay running.",
                "Le relais démarre dans la zone de notification et reprend le dernier effet Studio actif. Fermer la fenêtre garde le relais en marche."));
        var auto=new CheckBox{Content=L("Check GitHub for updates daily", "Vérifier les mises à jour sur GitHub chaque jour"),IsChecked=ReleaseCheck.Enabled};
        Panel.Children.Add(auto);
        auto.Click+=(_,_)=>ReleaseCheck.Enabled=auto.IsChecked==true;
        Text(L("Version 0.6.0   ·   Confirm before installing",
                "Version 0.6.0   ·   Installation après confirmation"));
        AddButton(L("Check now", "Vérifier maintenant"),async ()=>await ReleaseCheck.CheckAsync(this,true));
        AddButton(L("Quit app", "Quitter complètement"),Quit);
        AddButton(L("Done", "Terminé"),CloseLayer,true);
    }
}
