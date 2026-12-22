"""Prepara un WGT privado. La clave creada aquí solo permite seleccionar una sección."""
import argparse
import ipaddress
from pathlib import Path
import secrets
import shutil

from app.lan import lan_client


def prepare(root: Path, host: str, output: Path) -> None:
    address = ipaddress.IPv4Address(host)
    if not lan_client(str(address)) or address.is_loopback:
        raise ValueError("Indica la IP LAN del servidor")
    private = root.resolve() / "private"
    if not output.resolve().is_relative_to(private):
        raise ValueError("El destino debe estar en private/")
    private.mkdir(exist_ok=True)
    key_file = private / "orbita.key"
    if not key_file.exists():
        with key_file.open("x", encoding="ascii") as stream:
            stream.write(secrets.token_hex(32))
    key = key_file.read_text(encoding="ascii").strip()
    if len(key) != 64 or not all(c in "0123456789abcdef" for c in key):
        raise ValueError("Revisa la clave específica de Órbita")
    shutil.copytree(Path(__file__).parent / "orbita", output)
    for name in ("inicio.js", "config.xml"):
        path = output / name
        text = path.read_text(encoding="utf-8")
        text = text.replace("http://127.0.0.1:8765", f"http://{address}:8765")
        path.write_text(text.replace("__ORBITA_KEY__", key), encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("host")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    prepare(root, args.host, root / "private" / "tizen-app" / "orbita")
