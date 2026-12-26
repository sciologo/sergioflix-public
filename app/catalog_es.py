"""Textos en español para las fichas, sin alterar los originales de Cinemeta."""
import json
from functools import lru_cache

from app.settings import ROOT


@lru_cache(maxsize=3)
def index(section):
    return json.loads((ROOT / "tv" / (section + ".json")).read_text(encoding="utf-8"))


def editorial():
    # El inventario mensual no debe consultar miles de fichas por añadir una fila.
    return {key: item for section in ("peliculas", "series", "animacion")
            for key, item in index(section)["titles"].items()
            if section != "peliculas" or item.get("description")}


GENRES = {
    "Action": "Acción", "Adventure": "Aventura", "Animation": "Animación", "Biography": "Biografía",
    "Comedy": "Comedia", "Crime": "Crimen", "Documentary": "Documental", "Family": "Familia",
    "Fantasy": "Fantasía", "History": "Historia", "Horror": "Terror", "Music": "Música",
    "Mystery": "Misterio", "News": "Noticias", "Sci-Fi": "Ciencia ficción", "Short": "Cortometraje",
    "Sport": "Deporte", "Thriller": "Suspenso", "War": "Bélica", "Reality-TV": "Telerrealidad",
    "Science Fiction": "Ciencia ficción", "Game-Show": "Concursos", "Talk-Show": "Entrevistas",
}


class SpanishCatalog:
    """Una copia por proceso. La navegación nunca consulta el servicio de traducción."""

    def __init__(self):
        self.local = {k: v["description"] for k, v in editorial().items() if v.get("description")}
        self.texts = self.local

    def reload(self, store):
        with store.connect() as conn:
            saved = dict(conn.execute("SELECT content_id, synopsis FROM catalog_es").fetchall())
        self.texts = {**saved, **self.local}

    def item(self, raw, key=None):
        item = dict(raw)
        text = self.texts.get(key or item.get("id"))
        if text:
            item["description"] = text
        if item.get("genres"):
            item["genres"] = [GENRES.get(g, g) for g in item["genres"]]
        if item.get("episodes"):
            # Algunos clientes leen overview y otros description.
            item["episodes"] = [
                {**ep, "overview": es, "description": es} if (es := self.texts.get(ep.get("id"))) else ep
                for ep in item["episodes"]
            ]
        return item

    def items(self, items):
        return [self.item(x) for x in items]

    def section(self, name):
        data = index(name)
        return {**data, "titles": {k: self.item(v, k) for k, v in data["titles"].items()}}
