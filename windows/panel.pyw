"""Panel opcional de Windows. Recibe la instalación local como argumento."""
import ctypes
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
        toggle.config(text="Espera…", state="disabled")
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
    toggle.config(text={True:"Detener", False:"Iniciar", None:"Sin señal"}[state],
                  state="disabled" if state is None else "normal",
                  fg="#69edc0" if state else "#ffca84",
                  command=lambda: activate("stop" if state else "start"))
    poll = root.after(6000, refresh)


def climate():
    try:
        value = weather()
    except Exception:
        value = "Temuco  — °C"
    root.after(0, lambda: temp.config(text=value))
    root.after(900000 if "—" not in value else 60000, background, climate)


def tick():
    now = datetime.datetime.now()
    clock.config(text=now.strftime("%H:%M"))
    day.config(text="Lun Mar Mié Jue Vie Sáb Dom".split()[now.weekday()] +
               now.strftime("  %d/%m"))
    root.after(1000, tick)


def move(event):
    x = min(max(0, event.x_root-offset[0]), root.winfo_screenwidth()-root.winfo_width())
    y = min(max(0, event.y_root-offset[1]), root.winfo_screenheight()-root.winfo_height())
    root.geometry(f"+{x}+{y}")


def grab(event):
    global offset
    offset = event.x_root-root.winfo_x(), event.y_root-root.winfo_y()


def button(parent, label, action):
    return tk.Button(parent, text=label, command=action, bg="#26364c", fg="white",
                     activebackground="#385372", activeforeground="white", relief="flat",
                     font=("Segoe UI", 10, "bold"), cursor="hand2", pady=5, padx=10)


if __name__ == "__main__":
    assert python.is_file() and control.is_file()
    ctypes.windll.user32.SetProcessDPIAware()
    root = tk.Tk()
    root.title("Panel SergioFlix")
    root.overrideredirect(True)
    bg = "#121d2e"
    root.config(bg=bg, padx=14, pady=12)
    busy, generation = False, 0
    def label(size, color):
        return tk.Label(root, bg=bg, fg=color, font=("Segoe UI", size, "bold"))
    day = label(10, "#a3b6ce")
    day.grid(row=0, column=0, sticky="w")
    close = label(12, "#a3b6ce")
    close.config(text="×", cursor="hand2")
    close.grid(row=0, column=1, sticky="e")
    close.bind("<Button-1>", lambda e: root.destroy())
    clock = label(33, "white")
    clock.grid(row=1, column=0, sticky="w")
    temp = label(11, "#77e4ff")
    temp.config(text="Temuco  …")
    temp.grid(row=1, column=1, sticky="e")
    for item in (day, clock, temp):
        item.config(cursor="fleur")
        item.bind("<Button-1>", grab)
        item.bind("<B1-Motion>", move)
    panel = button(root, "SergioFlix  ↗", lambda: activate("open"))
    toggle = button(root, "…", None)
    for i, item in enumerate((panel, toggle, button(root, "Docker  ↗", lambda: activate("Docker")),
                              button(root, "ChatGPT  ↗", lambda: activate("ChatGPT")))):
        item.grid(row=2+i//2, column=i%2, sticky="ew", padx=3, pady=3)
    panel.config(state="disabled")
    toggle.config(state="disabled")
    tick()
    root.update_idletasks()
    root.geometry(f"+{root.winfo_screenwidth()-root.winfo_reqwidth()-36}+54")
    refresh()
    background(climate)
    logging.info("Inicio")
    root.mainloop()

