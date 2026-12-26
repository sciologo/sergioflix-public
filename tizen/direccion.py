"""Prepara una copia privada del arranque Tizen con la dirección de esta instalación.

Las plantillas públicas permanecen genéricas. Certificados, firmas y el paquete
se generan en private/tizen-app; nunca se reescriben dentro del árbol público.
"""
import argparse
import ipaddress
import re
import shutil

from app.settings import ROOT, Settings

INICIO = ("inicio.css", "inicio.js", "orbita.js", "constelacion.js")

def prepare(settings, *, juegos=False, voz=False):
    """Copia las plantillas y actualiza URL y navegación antes del empaquetado."""
    ipaddress.IPv4Address(settings.lan_ip)
    source = ROOT / "tizen" / "app"
    destination = ROOT / "private" / "tizen-app"
    # Solo se limpia la salida generada del SDK, después de resolver su destino.
    build = destination / ".buildResult"
    if build.exists():
        if not build.resolve().is_relative_to((ROOT / "private").resolve()):
            raise RuntimeError("La salida Tizen queda fuera de private/.")
        shutil.rmtree(build)
    # El arranque es estático. El piloto se puede firmar directamente desde
    # una carpeta limpia incluso si build-web falla en el SDK instalado.
    if juegos:
        destination = build
    shutil.copytree(source, destination, dirs_exist_ok=True,
                    ignore=shutil.ignore_patterns(".buildResult", "*-signature.xml", "signature1.xml", "*.wgt"))
    # El paquete debe dibujar la misma entrada aun cuando el PC esté apagado.
    for name in INICIO:
        shutil.copyfile(ROOT / "tv" / name, destination / name)
    script = destination / "arranque.js"
    text, count = re.subn(r"(var BASE = ')[^']*(')",
                         lambda m: m[1] + f"http://{settings.lan_ip}:{settings.media_port}" + m[2],
                         script.read_text(encoding="utf-8"), count=1)
    if count != 1:
        raise RuntimeError("No se encontró la dirección en la plantilla Tizen.")
    if juegos:
        flag = "var JUEGOS = false;"
        if text.count(flag) != 1:
            raise RuntimeError("No se encontró la opción Juegos en la plantilla Tizen.")
        text = text.replace(flag, "var JUEGOS = true;")
    if voz:
        if text.count("BASE + '/tv/'") != 1:
            raise RuntimeError("Ruta del arranque de voz no encontrada.")
        text = text.replace("BASE + '/tv/'", "BASE + '/tv/?voz=1'")
    script.write_text(text, encoding="utf-8")
    config = destination / "config.xml"
    text, count = re.subn(r"(<tizen:allow-navigation>)[^<]*(</tizen:allow-navigation>)",
                         lambda m: m[1] + settings.lan_ip + m[2],
                         config.read_text(encoding="utf-8"), count=1)
    if count != 1:
        raise RuntimeError("No se encontró allow-navigation en la plantilla Tizen.")
    if juegos:
        marker = "<!-- permiso-juegos -->"
        if text.count(marker) != 1:
            raise RuntimeError("No se encontró el permiso Juegos en la plantilla Tizen.")
        text = text.replace(marker, '<tizen:privilege name="http://tizen.org/privilege/application.launch"/>')
    if voz:
        # Los paquetes sin dictado conservan sus permisos anteriores.
        permisos = (
            '  <tizen:privilege name="http://tizen.org/privilege/mediacapture"/>\n'
            '  <tizen:privilege name="http://developer.samsung.com/privilege/microphone"/>\n'
        )
        text = text.replace("</widget>", permisos + "</widget>")
    config.write_text(text, encoding="utf-8")
    return destination


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--juegos", action="store_true", help="Muestra la entrada a Moonlight en el arranque.")
    parser.add_argument("--voz", action="store_true", help="Activar el dictado directo en TV compatible")
    args = parser.parse_args()
    destination = prepare(Settings(), juegos=args.juegos, voz=args.voz)
    print("Arranque Tizen preparado en " + str(destination.relative_to(ROOT)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
