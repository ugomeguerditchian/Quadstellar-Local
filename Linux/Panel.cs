namespace Quadstellar;

internal sealed record Command(
    string? Op, string? Local=null, string? Ip=null, bool? Confirm=null, string? Check=null,
    int? Group=null, int? Profile=null, int? Speed=null, bool? Open=null, bool? On=null,
    int? Mode=null, int? Rgb=null, int? Brightness=null, bool? Zones=null, int[]? Colors=null,
    string? Language=null, bool? Enabled=null);

internal sealed class Panel : IDisposable
{
    sealed record Pending(string Digits, TaskCompletionSource<bool> Decision);
    readonly RelayEngine engine;
    readonly Preferences prefs;
    readonly Action quit;
    Pending? pending;
    Adapter[] adapters=[];
    long nextAdapterCheck, nextReading, lastView;
    readonly SemaphoreSlim operation=new(1,1);

    internal Panel(LocalData data, Preferences settings, Action stop) {
        engine=new RelayEngine(data);
        prefs=settings;
        quit=stop;
        engine.Approve=Approve;
    }

    async Task<bool> Approve(string digits) {
        var request=new Pending(digits,new(TaskCreationOptions.RunContinuationsAsynchronously));
        if(Interlocked.CompareExchange(ref pending,request,null)!=null) return false;
        try { return await request.Decision.Task.WaitAsync(TimeSpan.FromSeconds(45)); }
        catch(TimeoutException) { return false; }
        finally { Interlocked.CompareExchange(ref pending,null,request); }
    }

    internal async Task Run(CancellationToken ct) {
        using var timer=new PeriodicTimer(TimeSpan.FromMilliseconds(50));
        try {
            do {
                long now=Environment.TickCount64;
                if(now>=nextAdapterCheck) {
                    nextAdapterCheck=now+6000;
                    adapters=Adapter.All().ToArray();
                    if(engine.Paired || engine.Inviting) {
                        var network=engine.Network;
                        var key=engine.NetworkId??network?.Key;
                        var match=adapters.FirstOrDefault(a=>a==network)??
                            adapters.FirstOrDefault(a=>a.Key==key && (!engine.Paired || a.Peer(engine.CaseIp)));
                        await engine.BindAsync(match);
                    }
                }
                await engine.TickAsync();
                if(engine.Ready && now>=nextReading && lastView!=0 && now-lastView<6000) {
                    nextReading=now+10000;
                    await engine.RefreshAsync();
                }
                if(prefs.Due) _=prefs.Check(false);
            } while(await timer.WaitForNextTickAsync(ct));
        } catch(OperationCanceledException) when(ct.IsCancellationRequested) { }
    }

    object State() {
        var current=engine.Current;
        var sensor=engine.Readings;
        var nic=engine.Network;
        bool fr=Language.French;
        return new {
            version=Preferences.VersionText, lang=fr?"fr":"en", language=Language.Preference,
            engine.Paired, engine.Direct, engine.Ready, engine.Status, playing=engine.Playing&&engine.Ready,
            scene=current==null?null:new {current.Mode,current.Rgb,current.Brightness,current.Speed},
            engine.CaseIp,engine.Firmware,engine.FanCount,
            celsius=sensor?.Celsius, intake=sensor?.Intake, exhaust=sensor?.Exhaust,
            adapters=adapters.Select(a=>new {a.Ip,a.Name}).ToArray(),
            invite=engine.Inviting && !engine.Paired && nic!=null?new {nic.Ip,engine.Pin}:null,
            approval=pending?.Digits, update=prefs.Update, autoUpdate=prefs.Enabled,
            effects=Enumerable.Range(100,LiveEffects.Count).Select(mode=>new {
                mode, name=LiveEffects.Name(mode,fr), description=LiveEffects.Description(mode,fr),
                tintable=LiveEffects.Tintable(mode), period=LiveEffects.PeriodSeconds(mode,50)
            }).ToArray()
        };
    }

    static string L(string en,string fr)=>Language.Text(en,fr);
    object Response(bool ok=true,string message="")=>new { ok,message,state=State() };
    object Result(RelayEngine.Result r)=>Response(r.Ok,r.Message.Local);
    object Invalid()=>Response(false,L("Check the selected settings.","Vérifie les réglages sélectionnés."));

    static Scene? Lighting(Command c) {
        if(c.Mode is not int mode || c.On is not bool on || c.Brightness is not (>=2 and <=100) ||
           c.Speed is not (>=0 and <=100) || c.Rgb is not (>=0 and <=0xffffff)) return null;
        bool zones=c.Zones==true;
        if(zones && (c.Colors is not {Length:6} || c.Colors.Any(color=>color is <0 or >0xffffff))) return null;
        int[] values=[on?1:0,zones?1:0,mode,c.Rgb.Value,c.Brightness.Value,c.Speed.Value,
            ..(zones?c.Colors!:new int[6])];
        return Scene.Decode(string.Join(",",values));
    }

    internal async Task<object> Execute(Command c) {
        if(c.Op=="state") { lastView=Environment.TickCount64; return Response(); }
        if(c.Op=="samples" && c.Mode is int id && LiveEffects.Valid(id) && c.Rgb is >=0 and <=0xffffff) {
            var scene=new Scene(id,c.Rgb.Value,100,50);
            return new {ok=true,frames=Enumerable.Range(0,120).Select(i=>scene.Sample(i/120d)).ToArray()};
        }
        // Never block a pairing confirmation on the engine's in-flight network operation.
        if(c.Op=="approve" && c.Confirm.HasValue) {
            var request=pending;
            if(request==null || c.Check!=request.Digits || !request.Decision.TrySetResult(c.Confirm.Value))
                return Response(false,L("Pairing request expired.","Demande d’association expirée."));
            return Response();
        }
        if(!operation.Wait(0)) return Response(false,L("Another command is in progress.","Commande en cours."));
        try {
            switch(c.Op) {
                case "pair" when c.Confirm==true && c.Ip!=null:
                case "invite":
                    var nic=Adapter.All().FirstOrDefault(a=>a.Ip==c.Local);
                    if(nic==null || engine.Paired) return Invalid();
                    if(c.Op=="pair") return Result(await engine.PairCaseAsync(nic,c.Ip!));
                    await engine.BindAsync(nic,true);
                    return Response(engine.Inviting&&engine.Listening,engine.Status);
                case "forget" when c.Confirm==true:
                    pending?.Decision.TrySetResult(false);
                    await engine.ForgetAsync();
                    return Response(!engine.Paired,engine.Status);
                case "refresh":
                    nextReading=Environment.TickCount64+10000;
                    return Result(await engine.RefreshAsync());
                case "fan" when c.Confirm==true && c.Group is int group && c.Profile is int profile && c.Speed is int speed:
                    return Result(await engine.FanAsync(group,profile,speed));
                case "vents" when c.Confirm==true && c.Open is bool open:
                    return Result(await engine.VentsAsync(open));
                case "apply" when Lighting(c) is Scene scene:
                    return Result(await engine.SetAsync(scene));
                case "stop":
                    return Result(await engine.SetAsync(null));
                case "language" when c.Language is "en" or "fr" or "system":
                    prefs.Change(c.Language,prefs.Enabled);
                    return Response();
                case "autoUpdate" when c.Enabled is bool enabled:
                    prefs.Change(Language.Preference,enabled);
                    return Response();
                case "update":
                    var check=await prefs.Check(true);
                    return Response(check.Ok,check.Message);
                case "quit" when c.Confirm==true:
                    var answer=Response();
                    quit();
                    return answer;
                default: return Invalid();
            }
        } catch(Exception e) when(e is IOException or UnauthorizedAccessException or InvalidOperationException or ArgumentException) {
            return Response(false,L("Operation failed. Check your connection and settings.","Échec de l’opération. Vérifie la connexion et les réglages."));
        } finally { operation.Release(); }
    }

    public void Dispose() {
        pending?.Decision.TrySetResult(false);
        engine.Dispose();
    }
}
