using System;
using System.Diagnostics;
using System.Threading;
using System.Windows;
using Microsoft.Win32;

namespace Quadstellar;

internal static class Program
{
    const string Key=@"Software\Microsoft\Windows\CurrentVersion\Run";
    const string Name="Quadstellar Local";
    static string Command=>"\""+Environment.ProcessPath+"\" --tray";

    internal static bool Startup {
        get { using var reg=Registry.CurrentUser.OpenSubKey(Key); return reg?.GetValue(Name) as string==Command; }
        set {
            using var reg=Registry.CurrentUser.CreateSubKey(Key);
            if(value) reg.SetValue(Name,Command,RegistryValueKind.String);
            else if(reg.GetValue(Name) as string==Command) reg.DeleteValue(Name,false);
        }
    }

    [STAThread]
    static void Main(string[] args) {
        try {
            using var first=new Mutex(true,@"Local\QuadstellarLocalDesktop",out bool owner);
            using var focus=new EventWaitHandle(false,EventResetMode.AutoReset,@"Local\QuadstellarLocalShow");
            bool tray=Array.IndexOf(args,"--tray")>=0;
            if(!owner) { if(!tray) focus.Set(); return; }
            var app=new Application { ShutdownMode=ShutdownMode.OnExplicitShutdown };
            if(Array.IndexOf(args,"--enable-startup")>=0) Startup=true;
            var main=new MainWindow();
            app.MainWindow=main;
            var watch=ThreadPool.RegisterWaitForSingleObject(focus,(_,_)=>main.Dispatcher.InvokeAsync(main.Restore),null,-1,false);
            app.Startup+=(_,_)=>main.Launch(tray);
            app.Run();
            watch.Unregister(null);
        } catch(Exception e) {
            MessageBox.Show(Language.Text(
                "Could not start Quadstellar Local. Check your Windows account permissions and app installation.",
                "Démarrage impossible. Vérifie les droits de ton compte Windows et l’installation de Quadstellar Local.")+"\n\n"+e.GetType().Name,Name);
        }
    }
}
