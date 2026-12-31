using System;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Threading;
using System.Threading.Tasks;

namespace Quadstellar;

/// <summary>One selected case, either directly paired or shared by an Android phone.</summary>
internal sealed class RelayEngine : IDisposable
{
    readonly LocalData data;
    readonly Func<Link,Adapter,Controller> open;
    readonly Func<string,string,string,CancellationToken,Task<Controller.CaseInfo?>> pairCase;
    readonly CancellationTokenSource ending=new();
    readonly SemaphoreSlim mutex=new(1,1);
    Settings saved;
    Controller? controller;
    PhoneServer? server;
    X509Certificate2? cert;
    long nextFrame, nextCheck, origin;
    static long Now=>Environment.TickCount64;
    internal Func<string,Task<bool>>? Approve;
    internal Action? Changed { get; set; }
    internal Action<Scene>? OnStudio { get; set; }
    Phrase status;
    internal string Status => status.Local;
    internal Adapter? Network {get;private set;}
    internal string Pin=>server?.Pin??"";
    internal bool Listening=>server!=null;
    internal bool Paired=>saved.Phone!=null;
    // Keep the original Phone property in the serialized settings so existing links still load.
    // A local-only link has no phone credential and must never start the phone listener.
    internal bool Direct=>saved.Phone is { TokenHash:"" };
    internal int FanCount=>saved.Phone?.FanCount??0;
    internal string Firmware=>saved.Phone?.Firmware??"";
    internal string CaseIp=>saved.Phone?.Ip??"";
    internal Controller.Readings? Readings {get;private set;}
    internal bool Playing=>saved.Resume!=null;
    internal Scene? Current=>saved.Resume;
    internal bool Ready=>controller!=null;
    internal string? NetworkId=>saved.Phone?.NetworkId;
    internal long InviteUntil {get;private set;}
    internal bool Inviting=>InviteUntil>Now;
    internal bool Checking {get;private set;}
    internal RelayEngine(LocalData store,Func<Link,Adapter,Controller>? factory=null,
            Func<string,string,string,CancellationToken,Task<Controller.CaseInfo?>>? pair=null) {
        data=store;
        saved=store.Load();
        open=factory??((phone,nic)=>new Controller(phone.Installation,phone.Mac,phone.Ip,nic.Ip));
        pairCase=pair??Controller.PairAsync;
        status=Paired?new Phrase("Looking for the paired network…", "Recherche du réseau associé…"):NoLink;
    }
    static readonly Phrase NoLink=new("Connect your case directly or pair your phone.", "Connecte le boîtier directement ou associe ton téléphone.");
    static readonly Phrase Busy=new("An operation is already in progress.", "Une opération est déjà en cours.");
    static readonly Phrase Offline=new("The case did not respond. Check its address and your network.", "Le boîtier ne répond pas. Vérifie son adresse et ton réseau.");
    static readonly Phrase WrongNetwork=new("The PC and case must be on the same local subnet.", "Le PC et le boîtier doivent être sur le même sous-réseau local.");
    void Show(Phrase msg) { status=msg; Changed?.Invoke(); }
    void ClearSocket() {
        controller?.Dispose(); controller=null;
    }
    void Disconnect() {
        ClearSocket(); server?.Dispose(); server=null; Network=null; Readings=null;
    }
    void Persist(Settings state) {
        data.Write(state); saved=state;
    }
    internal async Task BindAsync(Adapter? nic,bool invite=false) {
        await mutex.WaitAsync();
        try {
            if(ending.IsCancellationRequested) return;
            if(invite && !Paired) InviteUntil=Now+300000;
            if(!Paired&&!Inviting) return;
            if(nic!=null && Network==nic && (Direct || server!=null)) return;
            Disconnect();
            if(nic==null || (Paired && nic.Key!=NetworkId) || (Direct && !nic.Peer(CaseIp))) {
                Show(new Phrase("Paired network unavailable. Reconnecting automatically.", "Réseau associé indisponible. Reconnexion automatique.")); return;
            }
            if(Direct) {
                Network=nic;
                nextCheck=0;
                Show(new Phrase("Checking the case…", "Vérification du boîtier…"));
                return;
            }
            cert??=data.Certificate();
            var active=new PhoneServer(nic,cert,Handle);
            server=active;
            Network=nic;
            nextCheck=0;
            Show(Paired?new Phrase("Phone paired. Checking the case…", "Téléphone associé. Vérification du boîtier…"):new Phrase("Waiting for a pairing request from your phone.", "Prêt à recevoir la demande du téléphone."));
        } catch(Exception) { Disconnect(); Show(new Phrase("Connection unavailable. Check your network and TCP port 45876.", "Connexion indisponible. Vérifie le réseau et le port TCP 45876.")); }
        finally { mutex.Release(); }
    }
    internal async Task ForgetAsync() {
        await mutex.WaitAsync();
        try {
            bool direct=Direct;
            InviteUntil=0;
            Persist(new());
            Disconnect();
            Show(direct?new Phrase("Case disconnected. No reset was sent.", "Boîtier déconnecté. Aucune réinitialisation envoyée."):
                new Phrase("Relay disabled. Your phone is still paired with the case.", "Relais désactivé. L’association entre ton téléphone et le boîtier est conservée."));
        } catch(Exception) { Show(new Phrase("Could not save the pairing change on this PC.", "Impossible d’enregistrer la dissociation sur ce PC.")); }
        finally { mutex.Release(); }
    }
    async Task<Controller?> Verified(Link peer,Adapter? nic=null) {
        nic??=Network;
        if(nic==null || !nic.Peer(peer.Ip) || nic.Key!=peer.NetworkId) return null;
        var device=open(peer,nic);
        try {
            if(await device.VerifyAsync(ending.Token)) return device;
        } catch { device.Dispose(); throw; }
        device.Dispose(); return null;
    }
    internal readonly record struct Result(bool Ok, Phrase Message, bool Playing=false);

    // Only the explicit, confirmed desktop pairing action may request a binding.
    // Reconnects use the stored identity and read-only verification instead.
    internal async Task<Result> PairCaseAsync(Adapter nic,string ip) {
        if(!await mutex.WaitAsync(3000)) return new(false,Busy);
        try {
            if(ending.IsCancellationRequested) return new(false,Offline);
            if(Paired) return new(false,new Phrase("Disconnect the current case or phone first.", "Déconnecte d’abord le boîtier ou le téléphone actuel."));
            if(Inviting) return new(false,new Phrase("Cancel the phone invitation first.", "Annule d’abord l’invitation du téléphone."));
            if(!nic.Peer(ip)) return new(false,WrongNetwork);
            InviteUntil=0;
            Disconnect();
            var installation=data.InstallationId();
            Show(new Phrase("Checking the case at the selected address…", "Vérification du boîtier à l’adresse choisie…"));
            var device=await pairCase(installation,ip,nic.Ip,ending.Token);
            if(device==null || device.FanCount is <1 or >2 || !Hex(device.Mac,12)) {
                Show(new Phrase("No compatible case replied. Check the IP or share its existing Android pairing.",
                    "Aucun boîtier compatible n’a répondu. Vérifie l’IP ou partage l’association Android existante."));
                return new(false,status);
            }
            var link=new Link(installation,device.Mac,ip,nic.Key,"",device.FanCount,device.Firmware);
            var verified=await Verified(link,nic);
            if(verified==null) { Show(Offline); return new(false,status); }
            try {
                ending.Token.ThrowIfCancellationRequested();
                Persist(new(link));
            } catch { verified.Dispose(); throw; }
            Network=nic;
            controller=verified;
            nextCheck=Now+15000;
            Show(new Phrase("Case connected directly.", "Boîtier connecté directement."));
            return Report();
        } catch(Exception) {
            Show(new Phrase("Could not connect directly. Check the case address, network and local settings.",
                "Connexion directe impossible. Vérifie l’adresse du boîtier, le réseau et les réglages locaux."));
            return new(false,status);
        } finally { mutex.Release(); }
    }

    Result Report()=>new(true,status,Playing && Ready);
    static bool Hex(string? value,int n)=>value!=null && value.Length==n && value.All(char.IsAsciiHexDigit);
    internal async Task<Reply> Handle(Request r) {
        // A 0.4 client has no language preference and expects a French message.
        Result result=await HandleRequest(r);
        bool english=r.lang=="en";
        return new(result.Ok,english?result.Message.English:result.Message.French,result.Playing,english?"en":"fr");
    }

    async Task<Result> HandleRequest(Request r) {
        if(r.v!=1 || !Hex(r.token,64)) return new(false,new Phrase("Unrecognized request.", "Demande non reconnue."));
        byte[] digest=SHA256.HashData(Convert.FromHexString(r.token!));
        if(!await mutex.WaitAsync(2900)) return new(false,new Phrase("The PC is busy. Try again.", "Le PC est occupé. Réessaie."));
        try {
            if(ending.IsCancellationRequested || Network==null || Direct) return new(false,new Phrase("Relay offline.", "Relais hors ligne."));
            if(r.op=="pair") {
                if(Paired || !Inviting || Approve==null) return new(false,new Phrase("Open the pairing screen on the PC.", "Ouvre l’association sur le PC."));
                if(!Hex(r.id,32)||!Hex(r.mac,12)||!Network.Peer(r.ip)||
                   r.check==null||r.check.Length!=6||!r.check.All(char.IsAsciiDigit))
                    return new(false,WrongNetwork);
                var phone=new Link(r.id!,r.mac!,r.ip!,Network.Key,Convert.ToHexString(digest),
                    r.fans is 1 or 2 ? r.fans : 2, Version.TryParse(r.firmware,out var version)?version.ToString():"");
                if(!await Approve(r.check) || ending.IsCancellationRequested)
                    return new(false,new Phrase("The request expired or was declined on the PC.", "Demande expirée ou refusée sur le PC."));
                Show(new Phrase("Checking the case before pairing…", "Vérification du boîtier avant association…"));
                var verified=await Verified(phone);
                if(verified==null) {
                    Show(new Phrase("The case did not respond. Check your network. Do not reset the case.", "Boîtier sans réponse. Vérifie le réseau. Ne réinitialise pas le boîtier."));
                    return new(false,status);
                }
                try { Persist(new(phone)); } catch { verified.Dispose(); throw; }
                controller=verified;
                nextCheck=Now+15000;
                InviteUntil=0;
                Show(new Phrase("Phone paired. The case responded to the PC.", "Téléphone associé. Le boîtier a répondu au PC."));
                return Report();
            }
            var known=saved.Phone;
            if(known==null || !CryptographicOperations.FixedTimeEquals(digest,Convert.FromHexString(known.TokenHash)))
                return new(false,new Phrase("Phone not paired. Check the connection on the PC.", "Téléphone non associé. Vérifie la liaison sur le PC."));
            if(r.op=="status") return Report();
            if(r.op=="stop") return Stop();
            if(r.op!="apply" || Scene.Decode(r.scene) is not Scene effect) return new(false,new Phrase("Unknown or unsupported effect.", "Effet inconnu ou incompatible."));
            if(r.ip!=null || r.mac!=null) {
                if(!string.Equals(r.mac,known.Mac,StringComparison.OrdinalIgnoreCase)||!Network.Peer(r.ip))
                    return new(false,new Phrase("This case does not match the paired case.", "Le boîtier ne correspond pas au relais."));
                known=known with { Ip=r.ip! };
            }
            return await Send(known,effect);
        } catch(Exception) { return Error(); }
        finally {mutex.Release();}
    }

    Result Error() {
        ClearSocket(); Readings=null; nextCheck=Now+8000;
        Show(new Phrase("The PC could not apply the command. Check the connection to the case.", "Le PC n’a pas pu appliquer la commande. Vérifie la connexion au boîtier."));
        return new(false,status);
    }

    Result Unavailable() {
        ClearSocket(); Readings=null; nextCheck=Now+10000;
        Show(Offline);
        return new(false,status);
    }

    // Fan and vent actions are desktop-only. Verify the selected case again immediately
    // before each operation and leave the Studio playback socket and phase intact.
    async Task<Result> CaseOperation(Func<Controller,Task<Result>> operation,bool monitoring=false) {
        if(!await mutex.WaitAsync(3000)) return new(false,Busy);
        try {
            if(saved.Phone is not Link peer) return new(false,NoLink);
            if(ending.IsCancellationRequested || Network==null) return new(false,Offline);
            if(monitoring && controller!=null) return await operation(controller);
            using var checkedCase=await Verified(peer);
            if(checkedCase==null) return Unavailable();
            if(controller==null) nextCheck=0;
            return await operation(checkedCase);
        } catch(Exception) { return Error(); }
        finally { mutex.Release(); }
    }

    internal Task<Result> RefreshAsync()=>CaseOperation(async device=>{
        var sample=await device.ReadAsync(ending.Token);
        Readings=FanCount==1 ? sample with { Exhaust=null } : sample;
        if(Readings.Celsius==null && Readings.Intake==null && Readings.Exhaust==null) return Unavailable();
        Changed?.Invoke();
        return new(true,new Phrase("Readings updated.", "Mesures actualisées."),Playing && Ready);
    },true);

    internal Task<Result> FanAsync(int group,int profile,int speed) {
        if(group is <0 or >1 || group>=FanCount || profile is <0 or >3 || speed is <30 or >100)
            return Task.FromResult(new Result(false,new Phrase("Check the fan group, profile and speed.", "Vérifie le groupe, le profil et la vitesse des ventilateurs.")));
        return CaseOperation(async device=>{
            if(group>=FanCount) return new(false,new Phrase("Fan group unavailable.", "Groupe de ventilateurs indisponible."));
            await device.FanAsync(group,profile,speed,ending.Token);
            Show(new Phrase("Fan setting sent. Check the fan speed and temperature.", "Réglage envoyé. Vérifie la vitesse des ventilateurs et la température."));
            return Report();
        });
    }

    internal Task<Result> VentsAsync(bool open)=>CaseOperation(async device=>{
        await device.VentsAsync(open,ending.Token);
        Show(open?new Phrase("Open command sent. Check the vents.", "Commande d’ouverture envoyée. Vérifie les volets."):
            new Phrase("Close command sent. Check airflow and temperature.", "Commande de fermeture envoyée. Vérifie le débit d’air et la température."));
        return Report();
    });

    internal async Task<Result> SetAsync(Scene? effect) {
        if(!await mutex.WaitAsync(3000)) return new(false,Busy);
        try {
            if(saved.Phone==null) return new(false,NoLink);
            return effect==null ? Stop() : await Send(saved.Phone,effect);
        } catch(Exception) { return Error(); }
        finally { mutex.Release(); }
    }
    Result Stop() {
        Persist(saved with { Resume=null });
        Show(new Phrase("Animation stopped on the PC. The last colors remain on the case.", "Animation arrêtée sur le PC. Les dernières couleurs restent en place."));
        return Report();
    }
    async Task<Result> Send(Link phone, Scene scene) {
        var current=await Verified(phone);
        if(current==null) return new(false,Offline);
        ClearSocket(); controller=current;
        nextCheck=Now+15000;
        await Dispatch(scene);
        Persist(new(phone,scene.Animated?scene:null));
        if(scene.Animated) OnStudio?.Invoke(scene);
        Show(scene.Animated?LiveLabel(scene):scene.On?new Phrase("Effect sent to the case.", "Effet transmis au boîtier."):new Phrase("Lights-off command sent to the case.", "Extinction transmise au boîtier."));
        return Report();
    }
    static Phrase LiveLabel(Scene s)=>new(
        LiveEffects.Name(s.Mode)+" is playing on the PC.",
        LiveEffects.Name(s.Mode,true)+" en cours sur le PC.");
    async Task Dispatch(Scene scene) {
        if(scene.Animated) {
            var frame=scene.Sample(0);
            await controller!.PowerAsync(frame[0],scene.Brightness,ending.Token);
            await Task.Delay(100,ending.Token);
            origin=Now;
            await controller.FrameAsync(frame,scene.Brightness,ending.Token);
            nextFrame=Now+250;
        } else {
            await controller!.ApplyAsync(scene.On,scene.Mode,scene.Zones,scene.Zones?scene.Colors![0]:scene.Rgb,
                scene.Colors??Array.Empty<int>(),scene.Brightness,scene.Speed,ending.Token);
        }
    }

    internal double Phase(Scene scene) => ((Now-origin)*.001/LiveEffects.PeriodSeconds(scene.Mode,scene.Speed))%1;
    internal async Task TickAsync() {
        if(ending.IsCancellationRequested || Network==null || !mutex.Wait(0)) return;
        try {
            if(!Paired) {
                if(!Inviting) { Disconnect(); Show(new Phrase("Invitation expired. You can create a new one.", "Invitation expirée. Tu peux en créer une autre.")); }
                return;
            }
            Scene? active=saved.Resume;
            if(Now>=nextCheck) {
                bool wasReady=Ready;
                Checking=true;
                var verified=await Verified(saved.Phone!);
                ClearSocket(); controller=verified;
                nextCheck=Now+(Ready?15000:10000);
                if(!Ready) { Readings=null; Show(new Phrase("Case offline. Trying again in 10 seconds.", "Boîtier hors ligne. Nouvel essai dans 10 s.")); return; }
                if(!wasReady) {
                    if(active!=null) await Dispatch(active);
                    Show(active!=null?LiveLabel(active):new Phrase("Case connected to the PC.", "Boîtier connecté au PC."));
                }
            }
            if(controller==null || active==null || Now<nextFrame) return;
            await controller.FrameAsync(active.Sample(Phase(active)),active.Brightness,ending.Token);
            nextFrame=Now+250;
        } catch(Exception) { Error(); }
        finally { Checking=false; mutex.Release(); }
    }
    public void Dispose() {
        ending.Cancel(); InviteUntil=0; Disconnect(); cert?.Dispose();
    }
}
