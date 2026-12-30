using System;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Threading;
using System.Threading.Tasks;

namespace Quadstellar;

/// <summary>Appels depuis le Dispatcher. Le verrou protège aussi des réentrances après await.</summary>
internal sealed class RelayEngine : IDisposable
{
    readonly LocalData data;
    readonly Func<Link,Adapter,Controller> open;
    readonly CancellationTokenSource ending=new();
    readonly SemaphoreSlim mutex=new(1,1);
    Settings saved;
    Controller? controller;
    PhoneServer? server;
    X509Certificate2? cert;
    long nextFrame, nextCheck, origin;
    static long Now=>Environment.TickCount64;
    internal Func<string,Task<bool>>? Approve;
    internal Action? Changed;
    internal Action<Scene>? OnStudio;
    internal string Status {get;private set;}="";
    internal Adapter? Network {get;private set;}
    internal string Pin=>server?.Pin??"";
    internal bool Listening=>server!=null;
    internal bool Paired=>saved.Phone!=null;
    internal bool Playing=>saved.Resume!=null;
    internal Scene? Current=>saved.Resume;
    internal bool Ready=>controller!=null;
    internal string? NetworkId=>saved.Phone?.NetworkId;
    internal long InviteUntil {get;private set;}
    internal bool Inviting=>InviteUntil>Now;
    internal bool Checking {get;private set;}
    internal RelayEngine(LocalData store,Func<Link,Adapter,Controller>? factory=null) {
        data=store;
        saved=store.Load();
        open=factory??((phone,nic)=>new Controller(phone.Installation,phone.Mac,phone.Ip,nic.Ip));
        Status=Paired?"Recherche du réseau associé…":"Associe ton téléphone pour piloter le boîtier.";
    }
    void Show(string msg) { Status=msg; Changed?.Invoke(); }
    void ClearSocket() {
        controller?.Dispose(); controller=null;
    }
    void Disconnect() {
        ClearSocket(); server?.Dispose(); server=null; Network=null;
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
            if(Network==nic && server!=null) return;
            Disconnect();
            if(nic==null || (Paired && nic.Key!=NetworkId)) {
                Show("Réseau associé indisponible. Reconnexion automatique."); return;
            }
            cert??=data.Certificate();
            var active=new PhoneServer(nic,cert,Handle);
            server=active;
            Network=nic;
            nextCheck=0;
            Show(Paired?"Téléphone associé. Vérification du boîtier…":"Prêt à recevoir la demande du téléphone.");
        } catch(Exception) { Disconnect(); Show("Connexion indisponible. Vérifie le réseau et le port TCP 45876."); }
        finally { mutex.Release(); }
    }
    internal async Task ForgetAsync() {
        await mutex.WaitAsync();
        try {
            InviteUntil=0;
            Persist(new());
            Disconnect();
            Show("Relais désactivé. L’association entre ton téléphone et le boîtier est conservée.");
        } catch(Exception) { Show("Impossible d’enregistrer la dissociation sur ce PC."); }
        finally { mutex.Release(); }
    }
    async Task<Controller?> Verified(Link peer) {
        var nic=Network;
        if(nic==null || !nic.Peer(peer.Ip) || nic.Key!=peer.NetworkId) return null;
        var device=open(peer,nic);
        try {
            if(await device.VerifyAsync(ending.Token)) return device;
        } catch { device.Dispose(); throw; }
        device.Dispose(); return null;
    }
    internal Reply Report()=>new(true,Status,Playing && Ready);
    static bool Hex(string? value,int n)=>value!=null && value.Length==n && value.All(char.IsAsciiHexDigit);
    internal async Task<Reply> Handle(Request r) {
        if(r.v!=1 || !Hex(r.token,64)) return new(false,"Demande non reconnue.");
        byte[] digest=SHA256.HashData(Convert.FromHexString(r.token!));
        if(!await mutex.WaitAsync(2900)) return new(false,"Le PC est occupé. Réessaie.");
        try {
            if(ending.IsCancellationRequested || Network==null) return new(false,"Relais hors ligne.");
            if(r.op=="pair") {
                if(Paired || !Inviting || Approve==null) return new(false,"Ouvre l’association dans l’application Windows.");
                if(!Hex(r.id,32)||!Hex(r.mac,12)||!Network.Peer(r.ip)||
                   r.check==null||r.check.Length!=6||!r.check.All(char.IsAsciiDigit))
                    return new(false,"Le PC et le boîtier doivent être sur le même sous-réseau local.");
                var phone=new Link(r.id!,r.mac!,r.ip!,Network.Key,Convert.ToHexString(digest));
                if(!await Approve(r.check) || ending.IsCancellationRequested)
                    return new(false,"Demande expirée ou refusée sur le PC.");
                Show("Vérification du boîtier avant association…");
                var verified=await Verified(phone);
                if(verified==null) {
                    Show("Boîtier sans réponse. Vérifie le réseau. Ne réinitialise pas le boîtier.");
                    return new(false,Status);
                }
                try { Persist(new(phone)); } catch { verified.Dispose(); throw; }
                controller=verified;
                nextCheck=Now+15000;
                InviteUntil=0;
                Show("Téléphone associé. Le boîtier a répondu au PC.");
                return Report();
            }
            var known=saved.Phone;
            if(known==null || !CryptographicOperations.FixedTimeEquals(digest,Convert.FromHexString(known.TokenHash)))
                return new(false,"Téléphone non associé. Vérifie la liaison dans Windows.");
            if(r.op=="status") return Report();
            if(r.op=="stop") return Stop();
            if(r.op!="apply" || Scene.Decode(r.scene) is not Scene effect) return new(false,"Effet inconnu ou incompatible.");
            if(r.ip!=null || r.mac!=null) {
                if(!string.Equals(r.mac,known.Mac,StringComparison.OrdinalIgnoreCase)||!Network.Peer(r.ip))
                    return new(false,"Le boîtier ne correspond pas au relais.");
                known=known with { Ip=r.ip! };
            }
            return await Send(known,effect);
        } catch(Exception) { return Error(); }
        finally {mutex.Release();}
    }

    Reply Error() {
        ClearSocket(); nextCheck=Now+8000;
        Show("Le PC n’a pas pu appliquer la commande. Vérifie la connexion au boîtier.");
        return new(false,Status,Playing);
    }
    internal async Task<Reply> SetAsync(Scene? effect) {
        if(!await mutex.WaitAsync(3000)) return new(false,"Une opération est déjà en cours.");
        try {
            if(saved.Phone==null) return new(false,"Associe un téléphone pour démarrer.");
            return effect==null ? Stop() : await Send(saved.Phone,effect);
        } catch(Exception) { return Error(); }
        finally { mutex.Release(); }
    }
    Reply Stop() {
        Persist(saved with { Resume=null });
        Show("Animation arrêtée sur le PC. Les dernières couleurs restent en place.");
        return Report();
    }
    async Task<Reply> Send(Link phone, Scene scene) {
        var current=await Verified(phone);
        if(current==null) return new(false,"Le boîtier ne répond pas au PC. Vérifie son adresse depuis le téléphone.");
        ClearSocket(); controller=current;
        nextCheck=Now+15000;
        await Dispatch(scene);
        Persist(new(phone,scene.Animated?scene:null));
        if(scene.Animated) OnStudio?.Invoke(scene);
        Show(scene.Animated?LiveLabel(scene):scene.On?"Effet transmis au boîtier.":"Extinction transmise au boîtier.");
        return Report();
    }
    static string LiveLabel(Scene s)=>LiveEffects.Name(s.Mode)+" en cours sur le PC.";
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
                if(!Inviting) { Disconnect(); Show("Invitation expirée. Tu peux en créer une autre."); }
                return;
            }
            Scene? active=saved.Resume;
            if(Now>=nextCheck) {
                bool wasReady=Ready;
                Checking=true;
                var verified=await Verified(saved.Phone!);
                ClearSocket(); controller=verified;
                nextCheck=Now+(Ready?15000:10000);
                if(!Ready) { Show("Boîtier hors ligne. Nouvel essai dans 10 s."); return; }
                if(!wasReady) {
                    if(active!=null) await Dispatch(active);
                    Show(active!=null?LiveLabel(active):"Boîtier connecté au PC.");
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
