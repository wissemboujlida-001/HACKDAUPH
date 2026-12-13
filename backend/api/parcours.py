"""Parcours de l'enfant pour un son : 3 niveaux, du plus facile au plus difficile.

  1. les syllabes (« cha ché », « شَ شُ ») ;
  2. les mots (« chapeau », « شَمْس ») ;
  3. les phrases, mêlées à quelques mots.
Aux niveaux 2 et 3, chaque mot de plusieurs syllabes est précédé de la syllabe qui contient le son travaillé
(« cha », puis « chapeau ») : l'enfant va droit à la difficulté, puis lit le mot entier.

Le contenu vient du lexique, vérifié à la main. Chaque ligne est un exercice, au format lu par le
frontend (LecteurProgramme) : mots séparés par des espaces, sans « / » ni parenthèses.
La « graine » change l'ordre d'une séance à l'autre, sans hasard caché : même graine, même séance.
"""
from __future__ import annotations

import random
import re

from nutq.bouche import nom_du_son
from nutq.lexique import charger
from nutq.syllabes import avec_le_son

NIVEAUX = 3
LIGNES_SYLLABES = 6       # une syllabe par exercice, comme l'onglet « Mot » de la première version
LIGNES_MOTS = 4           # chacun précédé de sa syllabe difficile : 8 exercices au plus
MOTS_AVEC_PHRASES = 3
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
    api = {_propre(m["mot"]): m["api"] for m in infos["mots"]}
    mots = list(api)
    hasard.shuffle(mots)
    if niveau == 1:
        syllabes = [_propre(s["mot"]) for s in infos.get("syllabes", [])] or mots
        hasard.shuffle(syllabes)
        return syllabes[:LIGNES_SYLLABES]
    def avec_syllabe(mot: str) -> list[str]:
        """La syllabe difficile, puis le mot entier."""
        difficiles = avec_le_son(mot, api[mot], cle, langue)
        return ([difficiles[0].texte] if difficiles else []) + [mot]

    if niveau == 2:
        return [ligne for mot in mots[:LIGNES_MOTS] for ligne in avec_syllabe(mot)]
    phrases = [_propre(p["texte"]) for p in infos["phrases"]]
    hasard.shuffle(phrases)
    choisis = mots[:MOTS_AVEC_PHRASES]
    # Les mots en trop d'abord, puis un mot et une phrase en alternance : la séance finit sur une phrase.
    debut = max(0, len(choisis) - len(phrases))
    sortie = [ligne for mot in choisis[:debut] for ligne in avec_syllabe(mot)]
    for mot, phrase in zip(choisis[debut:], phrases):
        sortie += avec_syllabe(mot) + [phrase]
    return sortie + phrases[len(choisis) - debut:]
