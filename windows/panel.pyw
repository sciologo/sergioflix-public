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
    original = title
    btn.config(state="disabled", text="Revisando…")

    def task():
        logging.info("Abrir %s", title)
        try:
            url = local_apps.launch(title, lambda msg: root.after(0, lambda: btn.config(text=msg.replace("Base de datos", "Base local"))))
            os.startfile(url)
        except Exception as exc:
            logging.exception("Inicio de %s", title)
            error = str(exc) if isinstance(exc, RuntimeError) else "No se pudo iniciar. Revisa panel.log."
            root.after(0, lambda: messagebox.showerror(title, error, parent=root))
        finally:
            root.after(0, lambda: btn.config(state="normal", text=original))
    background(task)


def draw_switch(state, placeholder="—"):
    active = state is True
    switch.config(text={True:"Flix activo", False:"Flix apagado", None:placeholder}[state],
                  image=images["on" if active else "off"],
                  bg="#192b22" if active else "#202125",
                  state="disabled" if state is None else "normal",
                  command=lambda: activate("stop" if active else "start"))


def tile(index, title, icon, action):
    # Un marco fijo evita que el texto de progreso cambie el tamaño de la cuadrícula.
    box = tk.Frame(grid, width=98, height=98, highlightthickness=1,
                   highlightbackground="#393a3e", bg=bg)
    box.grid(row=index//3, column=index%3, padx=4, pady=4)
    box.pack_propagate(False)
    btn = tk.Button(box, image=images[icon], compound="top", text=title,
                    bg="#202125", fg="white", activebackground="#36383e",
                    disabledforeground="#ffca84", activeforeground="white",
                    bd=0, relief="flat", cursor="hand2", pady=6,
                    font=("Segoe UI Semibold", -13))
    if action:
        btn.config(command=lambda: activate(action))
    elif index in (3, 4):
        btn.config(command=lambda: open_local(btn, title))
    btn.bind("<Enter>", lambda e: box.config(highlightbackground="#85888f"))
    btn.bind("<Leave>", lambda e: box.config(highlightbackground="#393a3e"))
    btn.pack(fill="both", expand=True)
    return btn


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
              for name in ("araucaria", "play", "docker", "chat", "paper", "saic", "on", "off")}
    hero = tk.Canvas(root, width=332, height=224, highlightthickness=0, cursor="fleur")
    hero.pack()
    hero.create_image(0, -24, image=images["araucaria"], anchor="nw")
    clock = hero.create_text(18, 41, anchor="w", fill="white", font=("Segoe UI", -52, "bold"))
    day = hero.create_text(22, 83, anchor="w", fill="white", font=("Segoe UI", -18, "bold"))
    temp = hero.create_text(22, 115, anchor="w", text="Temuco  …", fill="white",
                            font=("Segoe UI Semibold", -19))
    hero.bind("<Button-1>", grab)
    hero.bind("<B1-Motion>", move)
    close = hero.create_text(308, 23, text="×", fill="white", font=("Segoe UI", -24))
    hero.tag_bind(close, "<Button-1>", lambda e: root.after_idle(root.destroy))
    hero.tag_bind(close, "<Enter>", lambda e: hero.config(cursor="hand2"))
    hero.tag_bind(close, "<Leave>", lambda e: hero.config(cursor="fleur"))

    grid = tk.Frame(root, bg=bg)
    grid.pack(pady=7)
    panel = tile(0, "SergioFlix", "play", "open")
    panel.config(state="disabled")
    tile(1, "Docker", "docker", "Docker")
    tile(2, "ChatGPT", "chat", "ChatGPT")
    if local_apps.CONFIG.exists():
        tile(3, "Smartpaper", "paper", None)
        tile(4, "Portal SAIC", "saic", None)
    switch = tile(5, "…", "off", None)
    draw_switch(None)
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


