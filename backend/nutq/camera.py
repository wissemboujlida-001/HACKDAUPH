"""🎥 Vidéo de la bouche pendant l'exercice, pour que l'orthophoniste revoie le geste de l'enfant.

Protection de l'enfant (vie privée, CDPH art. 22) :
- la caméra ne s'ouvre qu'après l'ACCORD ÉCRIT du parent ou du tuteur, enregistré pour ce patient ;
- seule la ZONE DE LA BOUCHE est enregistrée (le cadre vert), jamais le visage entier ;
- les vidéos restent SUR CET ORDINATEUR (data/enfants/, exclu de GitHub) et ne partent vers aucun service ;
- l'accord peut être retiré, et toutes les vidéos d'un patient supprimées en un clic.

Fichiers : data/enfants/<prenom>_suivi/consentement_video.json et .../videos/<séance>_<heure>.webm
"""
from __future__ import annotations

import base64
import io
import json
import shutil
from datetime import datetime
from pathlib import Path

DOSSIER_COMPOSANT = Path(__file__).resolve().parent / "composants" / "camera_bouche"
_composant = None


class Enregistrement(io.BytesIO):
    """Un essai filmé : se lit comme l'enregistrement du micro (le son WAV, pour l'analyse),
    avec en plus la vidéo de la bouche (`video`, `mime`)."""

    def __init__(self, wav: bytes, video: bytes, mime: str = "video/webm"):
        super().__init__(wav)
        self.video, self.mime = video, mime


def camera_bouche(cle: str, langue: str = "fr", max_secondes: int = 8) -> Enregistrement | None:
    """Aperçu de la caméra avec le cadre de la bouche et le bouton « Appuie et parle ».
    Renvoie le dernier essai filmé (ou None tant que rien n'est enregistré)."""
    global _composant
    import streamlit.components.v1 as components
    if _composant is None:
        _composant = components.declare_component("camera_bouche", path=str(DOSSIER_COMPOSANT))
    valeur = _composant(langue=langue, max_secondes=max_secondes, key=cle, default=None)
    if not valeur or not valeur.get("wav"):
        return None
    return Enregistrement(base64.b64decode(valeur["wav"]), base64.b64decode(valeur.get("video") or ""),
                          valeur.get("mime") or "video/webm")


# ---------------------------------------------------------------- accord du parent
def _dossier(dossier_enfants: str | Path, patient: str) -> Path:
    return Path(dossier_enfants) / f"{patient}_suivi"


def accord(dossier_enfants: str | Path, patient: str) -> dict | None:
    f = _dossier(dossier_enfants, patient) / "consentement_video.json"
    try:
        donnees = json.loads(f.read_text(encoding="utf-8"))
        return donnees if donnees.get("accord") else None
    except (FileNotFoundError, json.JSONDecodeError):
        return None


def donner_accord(dossier_enfants: str | Path, patient: str, donne_par: str) -> dict:
    d = _dossier(dossier_enfants, patient)
    d.mkdir(parents=True, exist_ok=True)
    donnees = {"accord": True, "donne_par": donne_par.strip(), "date": datetime.now().strftime("%Y-%m-%dT%H:%M:%S"),
               "portee": "vidéo de la zone de la bouche, conservée sur cet ordinateur pour l'orthophoniste"}
    (d / "consentement_video.json").write_text(json.dumps(donnees, ensure_ascii=False, indent=1), encoding="utf-8")
    return donnees


def retirer_accord(dossier_enfants: str | Path, patient: str) -> None:
    (_dossier(dossier_enfants, patient) / "consentement_video.json").unlink(missing_ok=True)


# ---------------------------------------------------------------- vidéos
def sauver_video(dossier_enfants: str | Path, patient: str, seance_fichier: str, enreg: Enregistrement) -> str:
    """Range la vidéo de l'essai ; renvoie son nom relatif au dossier du patient (« videos/... »)."""
    if not getattr(enreg, "video", b""):
        return ""
    videos = _dossier(dossier_enfants, patient) / "videos"
    videos.mkdir(parents=True, exist_ok=True)
    extension = ".mp4" if "mp4" in enreg.mime else ".webm"
    base = (Path(seance_fichier).stem or "seance") + "_" + datetime.now().strftime("%H%M%S")
    nom, k = base + extension, 1
    while (videos / nom).exists():
        k += 1
        nom = f"{base}_{k}{extension}"
    (videos / nom).write_bytes(enreg.video)
    return f"videos/{nom}"


def chemin_video(dossier_enfants: str | Path, patient: str, nom: str) -> Path | None:
    if not nom:
        return None
    f = _dossier(dossier_enfants, patient) / nom
    return f if f.exists() else None


def supprimer_videos(dossier_enfants: str | Path, patient: str) -> int:
    videos = _dossier(dossier_enfants, patient) / "videos"
    n = len(list(videos.glob("*"))) if videos.exists() else 0
    shutil.rmtree(videos, ignore_errors=True)
    return n
