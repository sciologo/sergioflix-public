"""Distribución observada en YouTube TV, español latinoamericano, MU6100."""
from . import TVError

ROWS = ("abcdefg", "hijklmn", "ñopqrst", "uvwxyz-")
POSITIONS = {c: (x, y) for y, row in enumerate(ROWS) for x, c in enumerate(row)}
ACCENTS = str.maketrans("áéíóúü", "aeiouu")


def sequence(text, from_bottom=False):
    """Desde la primera sugerencia. Generar todo antes de enviar una sola tecla."""
    value = text.lower().translate(ACCENTS)
    if any(c not in POSITIONS and c != " " for c in value):
        raise TVError("Este teclado admite letras, espacios y guion. Revisa la consulta.")
    # Al repetir, el teclado recuerda la U desde donde fuimos a Buscar.
    x, y = (0, 3) if from_bottom else (0, 0)
    keys = [] if from_bottom else ["derecha"]  # Primera sugerencia → A.

    def move(col, row):
        nonlocal x, y
        # Subir desde una vocal puede activar el selector de tildes de YouTube.
        # Escoge la columna más cercana que permita ascender por consonantes.
        via = col
        if row < y:
            options = [i for i in range(7) if all(ROWS[j][i] not in "aeiou" for j in range(row + 1, y + 1))]
            via = min(options, key=lambda i: (abs(x - i) + abs(col - i), abs(col - i)))
        keys.extend(["derecha" if via > x else "izquierda"] * abs(via - x))
        keys.extend(["abajo" if row > y else "arriba"] * abs(row - y))
        keys.extend(["derecha" if col > via else "izquierda"] * abs(col - via))
        x, y = col, row

    for c in value:
        if c == " ":
            move(0, 3)
            keys.extend(["abajo", "aceptar", "arriba"])
            # YouTube recuerda la última columna. Bajamos siempre desde U.
        else:
            move(*POSITIONS[c])
            keys.append("aceptar")
    # Al bajar desde la fila de U, el MU6100 enfoca Espacio.
    move(0, 3)
    keys.extend(["abajo", "derecha", "derecha", "aceptar"])
    return keys
