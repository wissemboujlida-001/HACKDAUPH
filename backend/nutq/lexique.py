"""Chargement des listes de mots et de phrases (français et arabe)."""
from __future__ import annotations

import json
from functools import lru_cache
from pathlib import Path

from .phonetics import normaliser, normaliser_suite

DOSSIER_DATA = Path(__file__).resolve().parent.parent / "data"


@lru_cache(maxsize=None)
def charger(langue: str) -> dict:
    with open(DOSSIER_DATA / f"lexique_{langue}.json", encoding="utf-8") as f:
        return json.load(f)


def sons_disponibles(langue: str) -> list[str]:
    return list(charger(langue)["sons"].keys())


def mots_du_son(langue: str, son: str) -> list[dict]:
    return charger(langue)["sons"][son]["mots"]


def syllabes_du_son(langue: str, son: str) -> list[dict]:
    """Syllabes d'entraînement du son (ex. cha, ché, chi... ou شَ، شُ، شِ...)."""
    return charger(langue)["sons"][son].get("syllabes", [])


def phrases_du_son(langue: str, son: str) -> list[dict]:
    return charger(langue)["sons"][son]["phrases"]


def mots_contenant(langue: str, son: str) -> list[dict]:
    """Tous les mots de la langue qui contiennent ce son (pour le test croisé)."""
    cible = normaliser(son, langue)
    vus, sortie = set(), []
    for infos in charger(langue)["sons"].values():
        for m in infos["mots"]:
            if m["mot"] not in vus and cible in normaliser_suite(m["api"], langue):
                vus.add(m["mot"])
                sortie.append(m)
    return sortie


@lru_cache(maxsize=None)
def _index_mots(langue: str) -> dict[str, list[str]]:
    """mot -> prononciation API, pour tous les mots vérifiés à la main du lexique
    (mots isolés et mots des phrases)."""
    index: dict[str, list[str]] = {}
    for infos in charger(langue)["sons"].values():
        for m in infos["mots"] + infos.get("syllabes", []):
            index.setdefault(m["mot"], m["api"])
        for p in infos["phrases"]:
            for m in p["mots"]:
                index.setdefault(m["mot"], m["api"])
    return index


def api_du_mot(langue: str, mot: str) -> list[str] | None:
    """Prononciation API d'un mot déjà connu du lexique, sinon None."""
    index = _index_mots(langue)
    return index.get(mot, index.get(mot.lower()))
