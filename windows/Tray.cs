using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

class SergioFlix : ApplicationContext {
    static string root = AppDomain.CurrentDomain.BaseDirectory;
    NotifyIcon tray = new NotifyIcon();
    ToolStripMenuItem status, automatic;
    bool busy;

    // El lanzador genera su propio ticket de acceso de un solo uso.
    static int Execute(string action) {
        bool launch=action=="open" || action=="start";
        string file=launch?Path.Combine(root,@".venv\Scripts\python.exe"):
            Path.Combine(Environment.SystemDirectory,@"WindowsPowerShell\v1.0\powershell.exe");
        string args=launch?"-X utf8 -m app.launcher"+(action=="start"?" --no-browser":""):
            "-NoProfile -NonInteractive -File \""+Path.Combine(root,"Control.ps1")+"\" "+action;
        using(var p=Process.Start(new ProcessStartInfo(file,args) {
            WorkingDirectory=root, UseShellExecute=false, CreateNoWindow=true
        })) {
            p.WaitForExit();
            if(p.ExitCode==0 && action=="restart") return Execute("start");
            return p.ExitCode;
        }
    }
    async void Run(string action) {
        if(busy) return;
        busy=true;
        status.Text="Procesando…";
        try {
            int result=await Task.Run(()=>Execute(action));
            if(result!=0) throw new Exception();
            if(action=="enable" || action=="disable") automatic.Checked=action=="enable";
            RefreshStatus();
        } catch {
            status.Text="Revisa los registros";
            MessageBox.Show("No se pudo completar la operación. Consulta los registros de SergioFlix.","SergioFlix");
        } finally {busy=false;}
    }
    async void RefreshStatus() {
        bool ok=await Task.Run(()=> {
            try {
                var req=System.Net.WebRequest.Create("http://127.0.0.1:8765/health");
                req.Timeout=3000; req.Proxy=null;
                using(var response=req.GetResponse()) return true;
            } catch {return false;}
        });
        status.Text=ok?"Servidor disponible":"Servidor sin conexión";
        tray.Text="SergioFlix · "+status.Text;
    }
    SergioFlix(bool background) {
        var menu=new ContextMenuStrip();
        status=new ToolStripMenuItem("Iniciando…"){Enabled=false};
        menu.Items.Add(status);
        menu.Items.Add("Abrir SergioFlix",null,delegate {Run("open");});
        menu.Items.Add("Ver registros",null,delegate {Process.Start(Path.Combine(root,"logs"));});
        menu.Items.Add(new ToolStripSeparator());
        automatic=new ToolStripMenuItem("Iniciar con Windows");
        automatic.Checked=File.Exists(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Startup),"SergioFlix.lnk"));
        automatic.Click+=delegate {Run(automatic.Checked?"disable":"enable");};
        menu.Items.Add(automatic);
        menu.Items.Add("Iniciar servidor",null,delegate {Run("start");});
        foreach(string op in new[]{"restart","stop"}) {
            string label=op=="restart"?"Reiniciar servidor":"Detener servidor";
            menu.Items.Add(label,null,delegate {
                if(MessageBox.Show("Se interrumpirán las reproducciones activas. ¿Continuar?",label,MessageBoxButtons.YesNo)==DialogResult.Yes) Run(op);
            });
        }
        menu.Items.Add("Cerrar solo el icono",null,delegate {if(!busy) ExitThread();});
        menu.Opening+=delegate {if(!busy) RefreshStatus();};
        tray.Icon=Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        tray.ContextMenuStrip=menu;
        tray.DoubleClick+=delegate {Run("open");};
        tray.Text="SergioFlix";
        tray.Visible=true;
        Application.ApplicationExit+=delegate {tray.Visible=false;tray.Dispose();};
        Run(background?"start":"open");
    }
    [STAThread] static int Main(string[] args) {
        bool background=Array.IndexOf(args,"--background")>=0;
        bool first;
        using(var mutex=new Mutex(true,@"Local\SergioFlixTray",out first)) {
            if(!first) return background?0:Execute("open");
            Application.EnableVisualStyles();
            Application.Run(new SergioFlix(background));
            return 0;
        }
    }
}
