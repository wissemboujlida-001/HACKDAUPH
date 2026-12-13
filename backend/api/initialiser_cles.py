"""Prépare les clés distinctes du serveur local au premier lancement."""
import os
import secrets
from pathlib import Path


def initialiser():
    fichier = Path(__file__).resolve().parents[1] / ".env"
    if fichier.exists() or os.getenv("NUTQ_CLE_SERVEUR"):
        return
    try:
        descripteur = os.open(fichier, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    except FileExistsError:
        return
    with os.fdopen(descripteur, "w", encoding="utf-8") as sortie:
        for nom in ("NUTQ_CLE_SERVEUR", "NUTQ_CLE_ORTHOPHONISTE"):
            sortie.write(f"{nom}={secrets.token_hex(32)}\n")


if __name__ == "__main__":
    initialiser()
