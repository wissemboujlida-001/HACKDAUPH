"""Contrôles communs : clé de l'orthophoniste, noms de patients et de fichiers sûrs."""
from __future__ import annotations

import hmac
import re

from fastapi import Header, HTTPException

from . import config

_PSEUDO = re.compile(r"[A-Za-z0-9_\-]{1,40}")
_FICHIER_SEANCE = re.compile(r"seance_[0-9_]+\.json")
_VIDEO = re.compile(r"[A-Za-z0-9_\-]+\.(webm|mp4)")


def orthophoniste(x_cle_orthophoniste: str | None = Header(default=None)) -> None:
    """Routes de l'orthophoniste : la clé doit correspondre (si une clé est configurée)."""
    if config.CLE_ORTHOPHONISTE and not hmac.compare_digest(x_cle_orthophoniste or "", config.CLE_ORTHOPHONISTE):
        raise HTTPException(401, "clé de l'orthophoniste absente ou incorrecte (en-tête X-Cle-Orthophoniste)")


def patient_valide(patient: str) -> str:
    """Un pseudonyme (jamais le vrai nom) : lettres, chiffres, _ et -, 40 caractères au plus."""
    if not _PSEUDO.fullmatch(patient):
        raise HTTPException(422, "patient : pseudonyme de 1 à 40 caractères (lettres, chiffres, _ ou -)")
    return patient


def seance_valide(seance: str) -> str:
    if not _FICHIER_SEANCE.fullmatch(seance):
        raise HTTPException(422, "identifiant de séance invalide")
    return seance


def video_valide(nom: str) -> str:
    if not _VIDEO.fullmatch(nom):
        raise HTTPException(422, "nom de vidéo invalide")
    return nom


def langue_valide(langue: str) -> str:
    if langue not in config.LANGUES:
        raise HTTPException(422, "langue doit être 'fr' ou 'ar'")
    return langue
