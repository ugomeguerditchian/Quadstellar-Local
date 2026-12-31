using System.Diagnostics;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace Quadstellar;

internal static class Program
{
    static string L(string english,string french)=>Language.Text(english,french);

    static void Open(string address,bool print) {
        if(!print && (Environment.GetEnvironmentVariable("DISPLAY")!=null ||
                Environment.GetEnvironmentVariable("WAYLAND_DISPLAY")!=null)) {
            try {
                using var launch=Process.Start(new ProcessStartInfo("xdg-open") {
                    UseShellExecute=false,ArgumentList={address}
                });
                if(launch!=null) return;
            } catch(System.ComponentModel.Win32Exception) { }
        }
        Console.WriteLine(L("Private dashboard address. Do not share it.","Adresse privée du panneau. Ne la partage pas."));
        Console.WriteLine(address);
    }

    static async Task<int> Main(string[] args) {
        if(args.Contains("--help")) {
            Console.WriteLine("quadstellar-local [--no-browser | --background | --self-test | --version]");
            Console.WriteLine("Run again to reopen the local dashboard. Use --no-browser to print its private URL.");
            return 0;
        }
        if(args.Contains("--version")) {Console.WriteLine(Preferences.VersionText);return 0;}
        bool test=args.Contains("--self-test"), print=args.Contains("--no-browser"), quiet=args.Contains("--background");
        if(args.Length>1 || args.Length==1 && !test && !print && !quiet) return 2;
        string folder=test?Directory.CreateTempSubdirectory("quadstellar-test-").FullName:
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData,Environment.SpecialFolderOption.Create),"quadstellar-local");
        try {
            var data=new LocalData(folder);
            string file=Path.Combine(folder,"dashboard");
            FileStream single;
            try {
                single=new FileStream(Path.Combine(folder,"running.lock"),FileMode.OpenOrCreate,FileAccess.ReadWrite,FileShare.None);
            } catch(IOException) when(!test && File.Exists(file)) {
                if(quiet) return 0;
                var url=File.ReadAllText(file);
                if(!Uri.TryCreate(url,UriKind.Absolute,out var uri) || uri.Scheme!="http" ||
                    uri.Host!="127.0.0.1" || uri.AbsolutePath!="/" || uri.Fragment.Length!=65 ||
                    !uri.Fragment[1..].All(char.IsAsciiHexDigit) || uri.UserInfo.Length!=0 || uri.Query.Length!=0)
                    throw new InvalidDataException();
                Open(url,print);
                return 0;
            }
            using(single) {
                try { return await Serve(data,folder,file,print,quiet,test); }
                finally { if(File.Exists(file)) File.Delete(file); }
            }
        } catch(Exception e) {
            Console.Error.WriteLine(L("Could not start the dashboard. Check permissions and local settings.",
                "Impossible de démarrer le panneau. Vérifie les droits et les réglages locaux.")+" ("+e.GetType().Name+")");
            if(test) Console.Error.WriteLine(e.Message);
            return 1;
        } finally {
            if(test) {
                foreach(string file in Directory.EnumerateFiles(folder)) File.Delete(file);
                Directory.Delete(folder);
            }
        }
    }

    static async Task<int> Serve(LocalData data,string folder,string file,bool print,bool quiet,bool test) {
        var settings=new Preferences(folder);
        if(test) settings.Change("en",false);
        var builder=WebApplication.CreateSlimBuilder(new WebApplicationOptions {
            Args=Array.Empty<string>(),ContentRootPath=AppContext.BaseDirectory,EnvironmentName="Production"
        });
        builder.Configuration.Sources.Clear();
        builder.Logging.ClearProviders();
        builder.WebHost.ConfigureKestrel(server=>{
            server.AddServerHeader=false;
            server.Listen(IPAddress.Loopback,0);
            server.Limits.MaxRequestBodySize=4096;
            server.Limits.MaxRequestHeadersTotalSize=16384;
        });
        await using var app=builder.Build();
        using var panel=new Panel(data,settings,app.Lifetime.StopApplication);
        var key=Convert.ToHexString(RandomNumberGenerator.GetBytes(32));
        app.Use(async (http,next)=>{
            var request=http.Request;
            var headers=http.Response.Headers;
            headers.CacheControl="no-store";
            headers["Referrer-Policy"]="no-referrer";
            headers["Content-Security-Policy"]="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'";
            headers["X-Content-Type-Options"]="nosniff";
            string host="127.0.0.1:"+http.Connection.LocalPort;
            if(request.Host.Value!=host || request.Headers.Origin.Count>0 && request.Headers.Origin.ToString()!="http://"+host) {
                http.Response.StatusCode=403;return;
            }
            await next();
        });
        var asm=typeof(Program).Assembly;
        foreach(var entry in new[]{("index.html","text/html"),("app.js","text/javascript"),("app.css","text/css")}) {
            using var stream=asm.GetManifestResourceStream("web/"+entry.Item1)??throw new InvalidDataException(entry.Item1);
            using var bytes=new MemoryStream();
            stream.CopyTo(bytes);
            byte[] content=bytes.ToArray();
            app.MapGet(entry.Item1=="index.html"?"/":"/"+entry.Item1,()=>Results.Bytes(content,entry.Item2+"; charset=utf-8"));
        }
        app.MapPost("/api",async (HttpContext http)=>{
            var req=http.Request;
            if(!req.HasJsonContentType() || !CryptographicOperations.FixedTimeEquals(
                Encoding.ASCII.GetBytes(req.Headers["X-Quadstellar"].ToString()),Encoding.ASCII.GetBytes(key)))
                return Results.StatusCode(403);
            try {
                var command=await req.ReadFromJsonAsync<Command>(http.RequestAborted);
                if(command==null) return Results.BadRequest();
                var result=await panel.Execute(command);
                return Results.Json(result);
            } catch(JsonException) { return Results.BadRequest(); }
        });
        await app.StartAsync();
        string address=app.Urls.Single();
        if(!address.StartsWith("http://127.0.0.1:",StringComparison.Ordinal)) throw new InvalidOperationException();
        if(test) {
            await SelfTest(address,key,data);
            await app.StopAsync();
            return 0;
        }
        string link=address+"/#"+key;
        File.WriteAllText(file,link);
        if(OperatingSystem.IsLinux()) File.SetUnixFileMode(file,UnixFileMode.UserRead|UnixFileMode.UserWrite);
        if(!quiet) Open(link,print);
        var run=panel.Run(app.Lifetime.ApplicationStopping);
        await app.WaitForShutdownAsync();
        await run;
        return 0;
    }

    // Exercise embedded assets and both languages without binding a case or contacting GitHub.
    static async Task SelfTest(string url,string key,LocalData data) {
        using var client=new HttpClient(new HttpClientHandler {UseProxy=false}) {BaseAddress=new Uri(url)};
        client.DefaultRequestHeaders.Add("X-Quadstellar",key);
        foreach(var page in new[]{"/","/app.css","/app.js"})
            if((await client.GetStringAsync(page)).Length<100) throw new InvalidDataException(page);
        async Task<JsonElement> Run(object cmd) {
            using var res=await client.PostAsJsonAsync("/api",cmd);
            res.EnsureSuccessStatusCode();
            return await res.Content.ReadFromJsonAsync<JsonElement>();
        }
        foreach(string language in new[]{"fr","en"}) {
            var state=(await Run(new {op="language",language})).GetProperty("state");
            if(state.GetProperty("lang").GetString()!=language || state.GetProperty("paired").GetBoolean() ||
               state.GetProperty("effects").GetArrayLength()!=12) throw new InvalidDataException(language);
        }
        var frames=(await Run(new {op="samples",mode=106,rgb=65280})).GetProperty("frames");
        if(frames.GetArrayLength()!=120 || frames[0].GetArrayLength()!=6) throw new InvalidDataException("Prism");
        if(data.InstallationId()!=data.InstallationId()) throw new InvalidDataException("Installation ID");
        using var certificate=data.Certificate();
        using var loaded=data.Certificate();
        if(!loaded.HasPrivateKey || certificate.Thumbprint!=loaded.Thumbprint) throw new InvalidDataException("TLS");
        Console.WriteLine("Quadstellar Local "+Preferences.VersionText+" self-test OK on "+
            System.Runtime.InteropServices.RuntimeInformation.RuntimeIdentifier);
    }
}
