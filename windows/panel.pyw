"""Panel opcional de Windows. Recibe la instalación local como argumento."""
import ctypes
import local_apps
import datetime
import json
import logging
import os
from pathlib import Path
import subprocess as sp
import sys
import threading
import tkinter as tk
from tkinter import messagebox
from urllib.request import urlopen, build_opener, ProxyHandler
from urllib.error import URLError

home = Path(sys.argv[1]).resolve()
python = home / ".venv/Scripts/python.exe"
control = home / "Control.ps1"
data = Path(os.environ["LOCALAPPDATA"]) / "PanelSergioFlix"
data.mkdir(exist_ok=True)
logging.basicConfig(filename=data / "panel.log", level=logging.INFO,
                    format="%(asctime)s %(message)s")
local = build_opener(ProxyHandler({}))


def status():
    try:
        with local.open("http://127.0.0.1:8765/health", timeout=2) as response:
            return response.status == 200
    except URLError as exc:
        if isinstance(exc.reason, ConnectionRefusedError):
            return False
    except OSError:
        pass
    return None


def weather():
    url = ("https://api.open-meteo.com/v1/forecast?"
           "latitude=-38.735&longitude=-72.59&current=temperature_2m")
    with urlopen(url, timeout=8) as response:
        return f"Temuco  {json.load(response)['current']['temperature_2m']:.0f} °C"


def command(action):
    if action == "stop":
        return ["powershell.exe", "-NoProfile", "-NonInteractive", "-File", control, "stop"]
    return [python, "-X", "utf8", "-m", "app.launcher"] + (
        ["--no-browser"] if action == "start" else [])


def run(action):
    logging.info(action)
    try:
        if action == "ChatGPT":
            sp.Popen(["explorer.exe", r"shell:AppsFolder\OpenAI.Codex_2p2nqsd0c76g0!App"])
        elif action == "Docker":
            os.startfile(Path(os.environ["ProgramFiles"]) / "Docker/Docker/Docker Desktop.exe")
        else:
            sp.run(command(action), cwd=home, creationflags=sp.CREATE_NO_WINDOW,
                   check=True, timeout=180)
    except (OSError, sp.SubprocessError):
        logging.exception(action)
        root.after(0, lambda: messagebox.showerror("Panel", "Falló la acción " + action, parent=root))
    finally:
        if action in ("start", "stop", "open"):
            root.after(0, refresh)


def background(fn, *args):
    threading.Thread(target=fn, args=args, daemon=True).start()


def activate(action):
    global busy, generation
    if action in ("start", "stop", "open"):
        if busy:
            return
        busy = True
        generation += 1
        root.after_cancel(poll)
        if action == "stop" and not messagebox.askyesno(
                "Detener SergioFlix", "Se interrumpirán las reproducciones. ¿Continuar?", parent=root):
            busy = False
            refresh()
            return
        draw_switch(None, "…")
        panel.config(state="disabled")
    background(run, action)


# Descartar sondeos anteriores si el usuario inició una operación.
def refresh():
    global generation
    generation += 1
    def check(ticket):
        root.after(0, display, ticket, status())
    background(check, generation)


def display(ticket, state):
    global busy, poll
    if ticket != generation:
        return
    busy = False
    panel.config(state="normal")
    draw_switch(state)
    poll = root.after(6000, refresh)


def climate():
    try:
        value = weather()
    except Exception:
        value = "Temuco  — °C"
    root.after(0, lambda: hero.itemconfig(temp, text=value))
    root.after(900000 if "—" not in value else 60000, background, climate)


def tick():
    now = datetime.datetime.now()
    hero.itemconfig(clock, text=now.strftime("%H:%M"))
    hero.itemconfig(day, text="Lun Mar Mié Jue Vie Sáb Dom".split()[now.weekday()] +
               now.strftime("  %d/%m"))
    root.after(1000, tick)


def move(event):
    x = min(max(0, event.x_root-offset[0]), root.winfo_screenwidth()-root.winfo_width())
    y = min(max(0, event.y_root-offset[1]), root.winfo_screenheight()-root.winfo_height())
    root.geometry(f"+{x}+{y}")


def grab(event):
    global offset
    offset = event.x_root-root.winfo_x(), event.y_root-root.winfo_y()


def open_local(btn, title):
    original = btn["text"]
    btn.config(state="disabled", text="Comprobando…")

    def task():
        logging.info("Abrir %s", title)
        try:
            url = local_apps.launch(title, lambda msg: root.after(0, lambda: btn.config(text=msg)))
            os.startfile(url)
        except Exception as exc:
            logging.exception("Inicio de %s", title)
            error = str(exc) if isinstance(exc, RuntimeError) else "No se pudo iniciar. Revisa panel.log."
            root.after(0, lambda: messagebox.showerror(title, error, parent=root))
        finally:
            root.after(0, lambda: btn.config(state="normal", text=original))
    background(task)


def draw_switch(state, placeholder="—"):
    switch.delete("all")
    switch.unbind("<Button-1>")
    color = "#f43f48" if state else "#48484d"
    for x in (1, 37):
        switch.create_oval(x, 1, x+28, 29, fill=color, outline="")
    switch.create_rectangle(15, 1, 51, 29, fill=color, outline="")
    if state is not None:
        x = 40 if state else 4
        switch.create_oval(x, 4, x+22, 26, fill="white", outline="")
        switch.bind("<Button-1>", lambda e: activate("stop" if state else "start"))
    switch.create_text(21 if state else 44 if state is False else 33, 15,
                       text={True:"ON", False:"OFF", None:placeholder}[state],
                       fill="white", font=("Segoe UI", -12, "bold"))


if __name__ == "__main__":
    assert python.is_file() and control.is_file()
    ctypes.windll.user32.SetProcessDPIAware()
    root = tk.Tk()
    root.title("Panel SergioFlix")
    root.overrideredirect(True)
    bg = "#101011"
    root.config(bg=bg)
    busy, generation = False, 0
    images = {name: tk.PhotoImage(file=str(Path(__file__).with_name(name+".png")))
              for name in ("araucaria", "play", "docker", "chat")}
    hero = tk.Canvas(root, width=332, height=298, highlightthickness=0, cursor="fleur")
    hero.pack()
    hero.create_image(0, 0, image=images["araucaria"], anchor="nw")
    clock = hero.create_text(20, 54, anchor="w", fill="white", font=("Segoe UI", -61, "bold"))
    day = hero.create_text(25, 101, anchor="w", fill="white", font=("Segoe UI", -18, "bold"))
    temp = hero.create_text(25, 138, anchor="w", text="Temuco  …", fill="white",
                            font=("Segoe UI Semibold", -19))
    hero.bind("<Button-1>", grab)
    hero.bind("<B1-Motion>", move)
    close = hero.create_text(308, 23, text="×", fill="white", font=("Segoe UI", -24))
    hero.tag_bind(close, "<Button-1>", lambda e: root.after_idle(root.destroy))
    hero.tag_bind(close, "<Enter>", lambda e: hero.config(cursor="hand2"))
    hero.tag_bind(close, "<Leave>", lambda e: hero.config(cursor="fleur"))

    for icon, title, action in (("play","SergioFlix","open"), ("docker","Docker","Docker"),
                                ("chat","ChatGPT","ChatGPT")):
        tk.Frame(root, bg="#343437", height=1).pack(fill="x", padx=15)
        row = tk.Frame(root, bg=bg)
        row.pack(fill="x", padx=17, pady=6)
        btn = tk.Button(row, image=images[icon], compound="left", text="   "+title+"  ↗",
                        command=lambda a=action: activate(a), anchor="w", bg=bg, fg="white",
                        activebackground="#29292c", activeforeground="white", bd=0,
                        font=("Segoe UI Semibold", -17), cursor="hand2", pady=4)
        if action == "open":
            panel = btn
            panel.config(state="disabled")
            switch = tk.Canvas(row, width=66, height=30, bg=bg, highlightthickness=0, cursor="hand2")
            switch.pack(side="right")
            draw_switch(None)
        btn.pack(side="left", fill="x", expand=True)
    if local_apps.CONFIG.exists():
        for title, symbol, color in (("Smartpaper", "▤", "#72caff"), ("Portal SAIC", "◈", "#ac98ff")):
            tk.Frame(root, bg="#343437", height=1).pack(fill="x", padx=15)
            row = tk.Frame(root, bg=bg)
            row.pack(fill="x", padx=17, pady=6)
            icon = tk.Label(row, text=symbol, bg=bg, fg=color, width=2, font=("Segoe UI Symbol", -22))
            icon.pack(side="left")
            btn = tk.Button(row, text="   "+title+"  ↗", anchor="w", bg=bg, fg="white",
                            disabledforeground="#ffca84", activebackground="#29292c",
                            activeforeground="white", bd=0, cursor="hand2", pady=4,
                            font=("Segoe UI Semibold", -17))
            btn.config(command=lambda b=btn, t=title: open_local(b, t))
            icon.bind("<Button-1>", lambda e, b=btn: b.invoke())
            icon.config(cursor="hand2")
            btn.pack(side="left", fill="x", expand=True)
    tick()
    root.update_idletasks()
    w, h = root.winfo_reqwidth(), root.winfo_reqheight()
    root.geometry(f"+{root.winfo_screenwidth()-w-36}+54")
    # Windows asume la propiedad de la región al aplicarla.
    win = ctypes.windll.user32
    region = ctypes.windll.gdi32.CreateRoundRectRgn(0, 0, w+1, h+1, 36, 36)
    win.SetWindowRgn(win.GetParent(root.winfo_id()), region, True)
    refresh()
    background(climate)
    logging.info("Inicio")
    root.mainloop()

