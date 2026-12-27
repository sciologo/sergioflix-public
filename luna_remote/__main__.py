"""Herramienta de preparación, diagnóstico y arranque local de Luna."""
import argparse
import json
import logging
import os
import secrets

import uvicorn
from cryptography import x509
from ipaddress import IPv4Address

from app.tls import generate
from .server import create_app
from .tv import PRIVATE, TV, TVError, lan


def prepare(host):
    cert, key = generate(host, PRIVATE)
    certificate = x509.load_pem_x509_certificate(cert.read_bytes())
    names = certificate.extensions.get_extension_for_class(x509.SubjectAlternativeName)
    if IPv4Address(host) not in names.value.get_values_for_type(x509.IPAddress):
        raise SystemExit("La IP no coincide con el certificado privado de Luna.")
    raw = PRIVATE / "android-res" / "raw"
    raw.mkdir(parents=True, exist_ok=True)
    (raw / "luna_server.crt").write_bytes(cert.read_bytes())
    return cert, key


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["preparar", "servidor", "estado", "abrir", "buscar", "vincular"])
    parser.add_argument("text", nargs="?", default="")
    parser.add_argument("--tv")
    parser.add_argument("--modo", choices=["normal", "campo", "borrar", "resultados", "enlace"], default="normal")
    args = parser.parse_args()
    config = json.loads((PRIVATE / "config.json").read_text(encoding="utf-8-sig"))
    host = lan(config["host"])
    tvs = {name: TV(**params) for name, params in config["tvs"].items()}
    if not tvs:
        parser.error("Configura al menos una TV.")
    if args.action in ("preparar", "servidor"):
        cert, key = prepare(host)
        if args.action == "preparar":
            return
        logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s",
                            filename=PRIVATE / "access.log")
        logging.getLogger("httpx").setLevel(logging.WARNING)
        pin = f"{secrets.randbelow(1000000):06}"
        print(f"Código para conectar un celular (10 minutos): {pin}", flush=True)
        app = create_app(tvs, pin, ai_key=os.getenv("VIDEO_OPENAI_API_KEY", ""),
                         model=os.getenv("VIDEO_OPENAI_MODEL", ""))
        uvicorn.run(app, host=host, port=8743, ssl_certfile=str(cert), ssl_keyfile=str(key),
                    access_log=False)
        return
    name = args.tv or next(iter(tvs))
    if name not in tvs:
        parser.error("Televisor no configurado.")
    try:
        print(tvs[name].execute(args.action, args.text, args.modo))
    except TVError as exc:
        raise SystemExit(str(exc)) from None


if __name__ == "__main__":
    main()
