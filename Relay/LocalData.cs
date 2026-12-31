using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text.Json;

namespace Quadstellar;

internal sealed record Adapter(string Key,string Name,string Ip,IPAddress Mask,bool Primary)
{
    internal static bool Private(string? ip)
    {
        if(!IPAddress.TryParse(ip,out var a)||a.AddressFamily!=AddressFamily.InterNetwork || a.ToString()!=ip) return false;
        byte[] b=a.GetAddressBytes();
        return b[0]==10 || b[0]==192 && b[1]==168 || b[0]==172 && b[1]>=16 && b[1]<=31;
    }
    internal bool Peer(string? ip)
    {
        if(!Private(ip) || ip==Ip) return false;
        uint a=BitConverter.ToUInt32(IPAddress.Parse(Ip).GetAddressBytes());
        uint b=BitConverter.ToUInt32(IPAddress.Parse(ip!).GetAddressBytes());
        uint m=BitConverter.ToUInt32(Mask.GetAddressBytes());
        return (a&m)==(b&m) && (b&~m)!=0 && (b&~m)!=~m;
    }
    internal static List<Adapter> All()
    {
        var list=new List<Adapter>();
        try {
            foreach(var nic in NetworkInterface.GetAllNetworkInterfaces()) {
                if(nic.OperationalStatus!=OperationalStatus.Up ||
                   nic.NetworkInterfaceType is NetworkInterfaceType.Tunnel or NetworkInterfaceType.Loopback) continue;
                var props=nic.GetIPProperties();
                bool gw=props.GatewayAddresses.Any(g=>Private(g.Address.ToString()));
                foreach(var u in props.UnicastAddresses)
                    if(Private(u.Address.ToString()) && u.PrefixLength is >=8 and <=30)
                        list.Add(new(nic.Id,nic.Name,u.Address.ToString(),u.IPv4Mask,gw));
            }
        } catch(NetworkInformationException) { }
        return list.OrderByDescending(a=>a.Primary).ToList();
    }
    public override string ToString()=>Name+"   ·   "+Ip;
}
internal sealed record Link(string Installation,string Mac,string Ip,string NetworkId,string TokenHash,int FanCount=2,string Firmware="");
internal sealed record Scene(int Mode, int Rgb, int Brightness, int Speed, bool On=true, bool Zones=false, int[]? Colors=null)
{
    internal bool Animated=>On && LiveEffects.Valid(Mode);
    internal int[] Sample(double phase) => Enumerable.Range(0,6).Select(i=>LiveEffects.Color(Mode,Rgb,i,phase)).ToArray();
    internal static Scene? Decode(string? raw)
    {
        if(raw==null || raw.Length>192) return null;
        string[] fields=raw.Split(',');
        int[] v=new int[12];
        if(fields.Length!=12) return null;
        for(int i=0;i<12;i++)
            if(!int.TryParse(fields[i],System.Globalization.NumberStyles.AllowLeadingSign,System.Globalization.CultureInfo.InvariantCulture,out v[i])) return null;
        if(v[0] is not (0 or 1)||v[1] is not (0 or 1)||v[4] is <2 or >100 || v[5] is <0 or >100) return null;
        bool zones=v[1]==1;
        if(v[2] is not (0 or 1 or 4 or 5 or 6 or 9 or 10 or 18)
            && !(zones ? v[2]==19 : v[2] is 3 or 16 or 20 or 21 or 22 || LiveEffects.Valid(v[2]))) return null;
        return new(v[2],v[3]&0xffffff,v[4],v[5],v[0]==1,zones,v[6..]);
    }
}
internal sealed record Settings(Link? Phone=null,Scene? Resume=null);

internal sealed class LocalData
{
    readonly string folder;
    internal LocalData(string? path=null) {
        folder=path??Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"QuadstellarLocal");
#if DESKTOP_LINUX
        if(OperatingSystem.IsLinux()) {
            Directory.CreateDirectory(folder, UnixFileMode.UserRead | UnixFileMode.UserWrite | UnixFileMode.UserExecute);
            if(new DirectoryInfo(folder).LinkTarget!=null)
                throw new IOException("Choose a local settings directory.");
            File.SetUnixFileMode(folder, UnixFileMode.UserRead | UnixFileMode.UserWrite | UnixFileMode.UserExecute);
        } else Directory.CreateDirectory(folder);
#else
        Directory.CreateDirectory(folder);
#endif
    }
    byte[]? Read(string file)
    {
        string p=Path.Combine(folder,file);
#if DESKTOP_LINUX
        return File.Exists(p)?File.ReadAllBytes(p):null;
#else
        return File.Exists(p)?ProtectedData.Unprotect(File.ReadAllBytes(p),null,DataProtectionScope.CurrentUser):null;
#endif
    }
    void Save(string file,byte[] content)
    {
        string path=Path.Combine(folder,file);
#if DESKTOP_LINUX
        var tmp=path+"."+Path.GetRandomFileName();
        var mode=new FileStreamOptions { Access=FileAccess.Write, Mode=FileMode.CreateNew, Share=FileShare.None };
        if(OperatingSystem.IsLinux()) mode.UnixCreateMode=UnixFileMode.UserRead|UnixFileMode.UserWrite;
        using(var stream=new FileStream(tmp,mode)) stream.Write(content);
        File.Move(tmp,path,true);
#else
        File.WriteAllBytes(path+".new",ProtectedData.Protect(content,null,DataProtectionScope.CurrentUser));
        File.Move(path+".new",path,true);
#endif
    }
    internal string InstallationId() {
        var id=Read("installation.bin");
        if(id==null) {
            id=Guid.NewGuid().ToByteArray();
            Save("installation.bin",id);
        }
        if(id.Length!=16) throw new InvalidDataException("Invalid local installation ID.");
        return Convert.ToHexString(id);
    }
    internal Settings Load()=>Read("pair.bin") is byte[] data ? JsonSerializer.Deserialize<Settings>(data)??new() : new();
    internal void Write(Settings state)=>Save("pair.bin",JsonSerializer.SerializeToUtf8Bytes(state));
    internal X509Certificate2 Certificate()
    {
        byte[]? data=Read("tls.bin");
        if(data==null) {
            using RSA rsa=RSA.Create(3072);
            var req=new CertificateRequest("CN=Quadstellar Local",rsa,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1);
            req.CertificateExtensions.Add(new X509BasicConstraintsExtension(false,false,0,true));
            req.CertificateExtensions.Add(new X509EnhancedKeyUsageExtension(new OidCollection { new("1.3.6.1.5.5.7.3.1") },false));
            using var cert=req.CreateSelfSigned(DateTimeOffset.UtcNow.AddDays(-1),DateTimeOffset.UtcNow.AddYears(10));
            data=cert.Export(X509ContentType.Pfx);
            Save("tls.bin",data);
        }
        try { return X509CertificateLoader.LoadPkcs12(data,null,
#if DESKTOP_LINUX
            X509KeyStorageFlags.EphemeralKeySet
#else
            X509KeyStorageFlags.UserKeySet
#endif
        ); }
        finally { CryptographicOperations.ZeroMemory(data); }
    }
}
