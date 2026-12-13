"""Voix de l'application (synthèse vocale) : lit les mots et phrases modèles.

Arabe : voix TUNISIENNE (ar-TN). Français : voix d'enfant.
Utilise edge-tts (voix neuronales Microsoft, internet nécessaire la première fois).
Chaque son généré est gardé dans data/audio_cache/ : ensuite, plus besoin d'internet.
"""
from __future__ import annotations

import asyncio
import hashlib
from pathlib import Path

VOIX = {
    "ar": "ar-TN-ReemNeural",     # voix tunisienne féminine (autre choix : ar-TN-HediNeural)
    "fr": "fr-FR-EloiseNeural",   # voix d'enfant
}
VITESSE = "-20%"                  # un peu plus lent pour les enfants
DOSSIER_CACHE = Path(__file__).resolve().parent.parent / "data" / "audio_cache"
REFERENCE_CHOU = Path(__file__).resolve().parent.parent / "data" / "voix_modeles" / "ar-shu.mp3"


async def _generer(texte: str, voix: str, chemin: Path) -> None:
    import edge_tts

    await edge_tts.Communicate(texte, voix, rate=VITESSE).save(str(chemin))


def audio_du_texte(texte: str, langue: str, voix: str | None = None) -> bytes | None:
    """Retourne le MP3 du texte lu par la voix de la langue (None si indisponible)."""
    voix = voix or VOIX.get(langue, VOIX["fr"])
    if langue == "ar" and voix == VOIX["ar"] and texte == "شُ":
        # Première syllabe de « شُ، شُ، شُ » lue par Reem à −20 %, coupée
        # dans la pause à 0,73 s. L'exemple fonctionne aussi hors connexion.
        return REFERENCE_CHOU.read_bytes()
    DOSSIER_CACHE.mkdir(parents=True, exist_ok=True)
    cle = hashlib.sha1(f"{voix}|{VITESSE}|{texte}".encode("utf-8")).hexdigest()[:16]
    chemin = DOSSIER_CACHE / f"{cle}.mp3"
    if not chemin.exists():
        try:
            asyncio.run(_generer(texte, voix, chemin))
        except Exception:  # pas d'internet, bibliothèque absente...
            if chemin.exists():
                chemin.unlink()
            return None
    return chemin.read_bytes()
