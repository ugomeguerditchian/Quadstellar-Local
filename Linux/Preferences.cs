using System.Text.Json;

namespace Quadstellar;

internal sealed class Preferences
{
    internal const string VersionText="0.6.0";
    sealed record Options(string Language="system",bool AutoUpdate=true,long LastCheck=0);
    static readonly HttpClient Client=new(new HttpClientHandler { AllowAutoRedirect=false,UseCookies=false }) {
        Timeout=TimeSpan.FromSeconds(7),MaxResponseContentBufferSize=1024*1024,
        DefaultRequestHeaders={{"User-Agent","Quadstellar-Local/"+VersionText},{"Accept","application/vnd.github+json"}}
    };
    readonly string file;
    readonly object sync=new();
    Options options;
    int checking;
    internal string? Update {get;private set;}
    internal bool Enabled=>options.AutoUpdate;
    internal bool Due=>Enabled && checking==0 &&
        (options.LastCheck>DateTime.UtcNow.Ticks || DateTime.UtcNow.Ticks-options.LastCheck>=TimeSpan.TicksPerDay);

    internal Preferences(string folder) {
        file=Path.Combine(folder,"preferences.json");
        options=File.Exists(file)?JsonSerializer.Deserialize<Options>(File.ReadAllText(file))??new():new();
        Language.Preference=options.Language is "en" or "fr"?options.Language:"system";
    }

    void Store(Options value) {
        File.WriteAllText(file+".new",JsonSerializer.Serialize(value));
        File.Move(file+".new",file,true);
        options=value;
    }
    internal void Change(string language,bool enabled) {
        lock(sync) {
            Store(options with {Language=language,AutoUpdate=enabled});
            Language.Preference=language;
            if(!enabled) Update=null;
        }
    }

    internal async Task<(bool Ok,string Message)> Check(bool manual) {
        if(Interlocked.Exchange(ref checking,1)==1)
            return (false,Language.Text("Checking for updates…","Vérification en cours…"));
        try {
            lock(sync) {
                if(!manual&&!Enabled) return (true,"");
                var stamp=options with {LastCheck=DateTime.UtcNow.Ticks};
                // Rate-limit even if this session cannot save its preferences.
                options=stamp;
                Store(stamp);
            }
            byte[] data=await Client.GetByteArrayAsync("https://api.github.com/repos/ugomeguerditchian/Quadstellar-Local/releases/latest");
            using var doc=JsonDocument.Parse(data);
            var root=doc.RootElement;
            string? tag=root.GetProperty("tag_name").GetString();
            if(root.GetProperty("draft").GetBoolean() || root.GetProperty("prerelease").GetBoolean() ||
               tag==null || !tag.StartsWith('v') || !Version.TryParse(tag[1..],out var v) ||
               v.Build<0 || v.Revision>=0 || tag!="v"+v) throw new InvalidDataException();
            if(!manual&&!Enabled) return (true,"");
            if(v<=new Version(VersionText)) {
                Update=null;
                return (true,Language.Text("Quadstellar Local is up to date.","Quadstellar Local est à jour."));
            }
            if(!root.GetProperty("assets").EnumerateArray().Any(asset=>
                asset.GetProperty("name").GetString()=="Quadstellar-Linux-arm64.tar.gz" &&
                asset.GetProperty("state").GetString()=="uploaded")) throw new InvalidDataException();
            Update=v.ToString();
            return (true,Language.Text($"Version {v} is available.",$"La version {v} est disponible."));
        } catch(Exception e) when(e is IOException or HttpRequestException or UnauthorizedAccessException or
                OperationCanceledException or KeyNotFoundException or JsonException or InvalidOperationException or InvalidDataException) {
            return (false,Language.Text("Could not check the Linux ARM64 release on GitHub.","Impossible de vérifier la version Linux ARM64 sur GitHub."));
        } finally { Interlocked.Exchange(ref checking,0); }
    }
}
