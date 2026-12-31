using System;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Net.Security;
using System.Security.Authentication;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace Quadstellar;

internal sealed record Request(int v,string? op,string? token,string? scene,string? mac,string? ip,string? id,string? check,string? lang=null,int fans=2,string? firmware=null);
internal sealed record Reply(bool ok,string text,bool playing=false,string lang="fr");

/// <summary>Listen on one interface and accept one message per TLS connection. No network discovery.</summary>
internal sealed class PhoneServer : IDisposable
{
    readonly TcpListener listener;
    readonly CancellationTokenSource stop=new();
    readonly X509Certificate2 certificate;
    readonly SemaphoreSlim slots=new(4);
    readonly Func<Request,Task<Reply>> handle;
    internal Adapter Local {get;}
    internal string Pin {get;}
    internal PhoneServer(Adapter local,X509Certificate2 cert,Func<Request,Task<Reply>> onRequest) {
        Local=local;
        certificate=cert;
        handle=onRequest;
        Pin=Convert.ToHexString(SHA256.HashData(cert.RawData))[..20];
        listener=new(IPAddress.Parse(local.Ip),45876);
        listener.ExclusiveAddressUse=true;
        listener.Start(6);
        _=Listen();
    }
    async Task Listen() {
        while(!stop.IsCancellationRequested) {
            try {
                var socket=await listener.AcceptTcpClientAsync(stop.Token);
                if(socket.Client.RemoteEndPoint is IPEndPoint ep && Local.Peer(ep.Address.ToString()) && slots.Wait(0))
                    _=Exchange(socket);
                else socket.Dispose();
            } catch(OperationCanceledException) { break; }
            catch(ObjectDisposedException) {break;}
            catch(SocketException) {await Task.Delay(750);}
        }
    }

    static async Task<Request?> Read(SslStream tls,CancellationToken ct) {
        byte[] line=new byte[4097];
        int n=0;
        while(n<line.Length) {
            int read=await tls.ReadAsync(line.AsMemory(n),ct);
            if(read==0) break;
            int end=Array.IndexOf(line,(byte)10,n,read);
            if(end>=0) return JsonSerializer.Deserialize<Request>(line.AsSpan(0,end));
            n+=read;
        }
        return null;
    }
    async Task Exchange(TcpClient socket) {
        try {
            using var timeout=CancellationTokenSource.CreateLinkedTokenSource(stop.Token);
            timeout.CancelAfter(6000);
            using var tls=new SslStream(socket.GetStream(),false);
            await tls.AuthenticateAsServerAsync(new SslServerAuthenticationOptions {
                ServerCertificate=certificate, EnabledSslProtocols=SslProtocols.Tls12|SslProtocols.Tls13,
                ClientCertificateRequired=false, AllowRenegotiation=false
            },timeout.Token);
            var msg=await Read(tls,timeout.Token);
            if(msg==null || stop.IsCancellationRequested) return;
            timeout.CancelAfter(59000);
            Reply answer=await handle(msg);
            byte[] result=Encoding.UTF8.GetBytes(JsonSerializer.Serialize(answer)+"\n");
            await tls.WriteAsync(result,timeout.Token);
            await tls.FlushAsync(timeout.Token);
        }
        catch(Exception ex) when(ex is IOException or SocketException or AuthenticationException
            or OperationCanceledException or JsonException or InvalidOperationException or CryptographicException) { }
        finally { socket.Dispose(); slots.Release(); }
    }
    public void Dispose() { stop.Cancel(); listener.Stop(); }
}
