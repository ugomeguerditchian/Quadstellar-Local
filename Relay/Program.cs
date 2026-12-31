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

    // Run before single-instance activation, startup changes, or any device I/O.
    static int SelfTest() {
        var temp=System.IO.Directory.CreateTempSubdirectory("quadstellar-test-");
        try {
            var storage=new LocalData(temp.FullName);
            if(storage.InstallationId()!=storage.InstallationId()) return 2;
            var app=new Application { ShutdownMode=ShutdownMode.OnExplicitShutdown };
            var window=new MainWindow(storage);
            var view=(FrameworkElement)window.Content;
            foreach(var tab in new[]{window.LightTab,window.CaseTab,window.StudioTab}) {
                tab.RaiseEvent(new RoutedEventArgs(System.Windows.Controls.Button.ClickEvent));
                view.Measure(new Size(962,666));
                view.Arrange(new Rect(0,0,962,666));
                view.UpdateLayout();
            }
            if(window.Tiles.Children.Count!=12) return 3;
            app.Shutdown();
            return 0;
        } catch { return 1; }
        finally {
            foreach(var file in temp.GetFiles()) file.Delete();
            temp.Delete();
        }
    }

    [STAThread]
    static void Main(string[] args) {
        if(args.Length==1 && args[0]=="--self-test") { Environment.ExitCode=SelfTest(); return; }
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
