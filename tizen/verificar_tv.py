"""Compara el cliente que entrega el PC con el commit local sin usar credenciales."""
import argparse
import json
from pathlib import Path
import subprocess
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT)


def coincide(path, esperado, recibido):
    if path in ("tv/animacion.json", "tv/peliculas.json", "tv/series.json"):
        # El servidor traduce las fichas con su caché local. Comparar la selección editorial.
        a, b = json.loads(esperado), json.loads(recibido)
        return (a["titles"].keys() == b["titles"].keys() and
                a["groups"] == b["groups"] and a["covers"] == b["covers"])
    if path.endswith((".html", ".js", ".css", ".svg", ".txt")):
        return esperado.replace(b"\r\n", b"\n") == recibido.replace(b"\r\n", b"\n")
    return esperado == recibido


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--puerto", type=int, default=8765)
    args = parser.parse_args()
    commit = git("rev-parse", "HEAD").decode().strip()
    archivos = git("ls-tree", "-r", "--name-only", commit, "tv").decode().splitlines()
    errores = 0
    for path in archivos:
        ruta = "tv/" if path == "tv/index.html" else path
        try:
            with urlopen(f"http://127.0.0.1:{args.puerto}/{ruta}", timeout=5) as respuesta:
                if coincide(path, git("show", f"{commit}:{path}"), respuesta.read()):
                    continue
            print("Diferencia en", path)
        except (OSError, ValueError, KeyError, TypeError, AttributeError) as error:
            print("No se pudo verificar", path, type(error).__name__)
        errores += 1
    print(commit[:12], len(archivos), "archivos revisados,", errores, "incidencias")
    return int(bool(errores) or not archivos)


if __name__ == "__main__":
    raise SystemExit(main())
