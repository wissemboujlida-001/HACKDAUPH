"""Parcours de l'enfant pour un son : 3 niveaux, du plus facile au plus difficile.

  1. les syllabes (« cha ché », « شَ شُ ») ;
  2. les mots (« chapeau », « شَمْس ») ;
  3. les deux phrases du son travaillé.

Le contenu vient du lexique, vérifié à la main. Chaque ligne est un exercice, au format lu par le
frontend (LecteurProgramme) : mots séparés par des espaces, sans « / » ni parenthèses.
La « graine » change l'ordre d'une séance à l'autre, sans hasard caché : même graine, même séance.
"""
from __future__ import annotations

import random
import re

from nutq.bouche import nom_du_son
from nutq.lexique import charger

NIVEAUX = 3
LIGNES_SYLLABES = 6       # une syllabe par exercice, comme l'onglet « Mot » de la première version
LIGNES_MOTS = 4
LIGNES_PHRASES = 2
_PONCTUATION = re.compile(r"[.,;:!?«»\"()/،؛؟]")


def trouver_son(langue: str, saisie: str) -> str | None:
    """Le son tapé ou choisi : « ch », « ʃ », « ش », « /ʃ/ »... -> clé du lexique (« ʃ »)."""
    texte = saisie.strip().strip("/").strip().lower()
    for son, infos in charger(langue)["sons"].items():
        if texte in {son.lower(), str(infos.get("nom", "")).lower(), nom_du_son(son, langue).lower()}:
            return son
    return None


def nom(langue: str, cle: str) -> str:
    """Nom simple du son, celui que voient l'enfant et le parent : « ch », « ش »."""
    return charger(langue)["sons"][cle].get("nom") or nom_du_son(cle, langue)


def sons(langue: str) -> list[str]:
    """Les sons du lexique, dans l'ordre du parcours (leur nom simple)."""
    return [nom(langue, cle) for cle in charger(langue)["sons"]]


def _propre(texte: str) -> str:
    return " ".join(_PONCTUATION.sub(" ", texte).split())


def lignes(langue: str, cle: str, niveau: int, graine: int = 0) -> list[str]:
    """Les exercices d'une séance pour ce son et ce niveau (1 à 3)."""
    infos = charger(langue)["sons"][cle]
    hasard = random.Random(f"{langue}|{cle}|{niveau}|{graine}")
    if niveau == 1:
        exercices = [s["mot"] for s in infos["syllabes"]]
        limite = LIGNES_SYLLABES
    elif niveau == 2:
        exercices = [m["mot"] for m in infos["mots"]]
        limite = LIGNES_MOTS
    else:
        exercices = [p["texte"] for p in infos["phrases"]]
        limite = LIGNES_PHRASES
    hasard.shuffle(exercices)
    return [_propre(texte) for texte in exercices[:limite]]
