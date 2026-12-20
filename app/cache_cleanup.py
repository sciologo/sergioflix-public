"""Limpiar únicamente directorios generados por esta app, conservando sesiones activas."""
import os
import re
import shutil
import stat
import time
from pathlib import Path


def _inventory(folder: Path):
    """Una lectura de metadatos por archivo. No seguir enlaces ni uniones de Windows."""
    initial = folder.lstat()
    size, modified = 0, initial.st_mtime
    pending = [folder]
    while pending:
        current = pending.pop()
        with os.scandir(current) as files:
            for entry in files:
                info = entry.stat(follow_symlinks=False)
                if getattr(info, 'st_file_attributes', 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT:
                    return None
                if stat.S_ISDIR(info.st_mode):
                    pending.append(entry.path)
                elif stat.S_ISREG(info.st_mode):
                    size += info.st_size
                    modified = max(modified, info.st_mtime)
                else:
                    # Si hay un enlace u otro elemento ajeno, conservar toda la carpeta.
                    return None
    return modified, size, folder, initial


def cleanup(root:Path,protected:set[str],budget:int=48*1024**3):
    root=root.resolve()
    entries=[]
    for folder in root.iterdir():
        if not folder.is_dir() or folder.is_symlink() or not re.fullmatch(r'[A-Za-z0-9_-]{20,80}',folder.name):continue
        if folder.resolve()!=folder:continue
        try:
            entry = _inventory(folder)
        except FileNotFoundError:
            # Otra conversión puede sustituir un temporal durante el recorrido.
            continue
        if entry is not None:entries.append(entry)
    total=sum(row[1] for row in entries)
    for modified,size,folder,initial in sorted(entries,key=lambda row:row[0]):
        if folder.name in protected:continue
        if total<=budget and time.time()-modified<48*3600:continue
        # Última comprobación antes de borrar: no salir de la raíz de caché del proyecto.
        try:
            current = folder.lstat()
            if folder.resolve()!=folder or folder.is_symlink():continue
            if not os.path.samestat(initial,current) or initial.st_mtime_ns!=current.st_mtime_ns:continue
            shutil.rmtree(folder)
        except FileNotFoundError:
            continue
        total-=size
