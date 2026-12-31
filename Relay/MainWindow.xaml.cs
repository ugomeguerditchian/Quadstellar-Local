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
    int mode=106,tint=0x5FF0DC;
    long epoch=Environment.TickCount64, checkNetwork;
    bool quitting, checking, networkPage, applying;
    long checkUpdates;
    TaskCompletionSource<bool>? pending;
    readonly Brush mint=Paint(0x60E6CF), ink=Paint(0xF0F6FF), sub=Paint(0xA8BBCE), panel=Paint(0x152232), active=Paint(0x16353B);
    [DllImport("dwmapi.dll")]
    static extern int DwmSetWindowAttribute(IntPtr handle,int attribute,ref int value,int size);

    public MainWindow() {
        InitializeComponent();
        engine=new RelayEngine(new LocalData());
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
        PreviewKeyDown+=(_,e)=>{ if(e.Key==System.Windows.Input.Key.Escape && Overlay.IsVisible) CloseLayer(); };
        Speed.ValueChanged+=(_,_)=>Labels();
        Brightness.ValueChanged+=(_,_)=>Labels();
        for(int i=0;i<LiveEffects.Count;i++) {
            int m=100+i;
            Button tile=new() { Margin=new Thickness(4),Padding=new Thickness(13,5,13,5), HorizontalContentAlignment=HorizontalAlignment.Stretch };
            tile.Click+=(_,_)=>Select(m);
            tiles.Add(tile); Tiles.Children.Add(tile);
        }
        if(engine.Current is Scene s) { tint=s.Rgb; Speed.Value=s.Speed; Brightness.Value=s.Brightness; mode=s.Mode; }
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
        ZoneCount.Text=L("12 effects  /  6 zones", "12 effets  /  6 zones");
        Stop.Content=L("Stop", "Arrêter");
        Power.Content=L("Lights off", "Éteindre");
        Power.ToolTip=L("Turn off the LEDs", "Éteindre les LED");
        Automation.SetName(Model,L("Quadstellar front panel preview", "Aperçu de la façade du Quadstellar"));
        Automation.SetName(Brightness,LightTitle.Text);
        Automation.SetName(Speed,SpeedTitle.Text);
        LocalizeTray();
        Select(mode); Labels(); Refresh();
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
        Pair.Content=engine.Paired?L("Phone paired", "Téléphone associé"):L("Pair my phone", "Associer mon téléphone");
        State.Text=engine.Status;
        Dot.Fill=engine.Ready?mint:engine.Paired?Paint(0xFFBD77):sub;
        Stop.IsEnabled=engine.Playing; Power.IsEnabled=engine.Paired;
        Apply.Content=engine.Paired?L("Apply to case", "Appliquer au boîtier"):L("Pair to apply", "Associer pour appliquer");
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
    Scene Draft()=>new(mode,tint,(int)Brightness.Value,(int)Speed.Value);
    void Draw() {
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
        } finally {checking=false;}
    }

    async Task ApplyScene(Scene? scene) {
        if(applying) return;
        if(!engine.Paired) { PairClick(this,new RoutedEventArgs()); return; }
        applying=true;
        try {
            var reply=await engine.SetAsync(scene);
            Refresh(); State.Text=reply.Message.Local;
        } finally {applying=false;}
    }
    async void ApplyClick(object sender,RoutedEventArgs e)=>await ApplyScene(Draft());
    async void StopClick(object sender,RoutedEventArgs e)=>await ApplyScene(null);
    async void PowerClick(object sender,RoutedEventArgs e)=>await ApplyScene(new Scene(0,0,80,50,false));

    void Layer(string title) {
        Panel.Children.Clear();
        Overlay.Visibility=Visibility.Visible;
        Text(title,22,ink,true);
    }
    void CloseLayer() {
        pending?.TrySetResult(false);
        networkPage=false; Overlay.Visibility=Visibility.Collapsed;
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
        networkPage=true;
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
        Text(L("Version 0.5.0   ·   Confirm before installing",
                "Version 0.5.0   ·   Installation après confirmation"));
        AddButton(L("Check now", "Vérifier maintenant"),async ()=>await ReleaseCheck.CheckAsync(this,true));
        AddButton(L("Quit app", "Quitter complètement"),Quit);
        AddButton(L("Done", "Terminé"),CloseLayer,true);
    }
}
