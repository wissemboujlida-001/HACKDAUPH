"""Découper un mot en syllabes écrites, à partir de sa prononciation (API), pour aller droit à la difficulté :
l'enfant lit d'abord la syllabe qui contient le son travaillé (« cha »), puis le mot entier (« chapeau »).

Règles (syllabes orales) :
  - une syllabe par voyelle ;
  - une consonne entre deux voyelles commence la syllabe suivante (cha|peau) ;
  - deux consonnes ou plus : on coupe avant la dernière (par|tir), sauf en français pour une occlusive ou
    « f, v » suivie de « l, r » qui restent ensemble (ta|bleau) ;
  - les lettres muettes restent avec la syllabe d'avant (ma|chine, فَ|رَا|شَة) ;
  - à l'écrit, une consonne double se partage (pois|son).
Les lettres sont rattachées aux sons par nutq.lettres.decouper (« eau » écrit /o/).
"""
from __future__ import annotations

from dataclasses import dataclass

from .lettres import decouper
from .phonetics import est_voyelle, normaliser

ATTAQUES_FR = {"p", "b", "t", "d", "k", "g", "f", "v"}
LIQUIDES = {"l", "ʁ", "r"}


@dataclass(frozen=True)
class Syllabe:
    texte: str
    api: tuple[str, ...]


def _voyelle(son: str, langue: str) -> bool:
    n = normaliser(son, langue)
    return bool(n) and (est_voyelle(n) or est_voyelle(n.rstrip("ː")))


def _numeros(api: list[str], langue: str) -> list[int]:
    """Le numéro de syllabe de chaque son."""
    noyaux = [i for i, s in enumerate(api) if _voyelle(s, langue)]
    if len(noyaux) <= 1:
        return [0] * len(api)
    coupures = []
    for v1, v2 in zip(noyaux, noyaux[1:]):
        entre = v2 - v1 - 1
        if entre <= 1:
            coupures.append(v1 + 1)                       # hiatus, ou consonne vers la syllabe suivante
        elif (langue == "fr" and normaliser(api[v2 - 2], langue) in ATTAQUES_FR
              and normaliser(api[v2 - 1], langue) in LIQUIDES):
            coupures.append(v2 - 2)                       # ta|bleau, a|près
        else:
            coupures.append(v2 - 1)                       # par|tir, شَمْ|سٌ
    numeros, n = [], 0
    for i in range(len(api)):
        while n < len(coupures) and i >= coupures[n]:
            n += 1
        numeros.append(n)
    return numeros


def syllabes(mot: str, api: list[str], langue: str) -> list[Syllabe]:
    """Les syllabes écrites du mot, dans l'ordre. Un seul élément si le mot n'a qu'une syllabe."""
    if not mot or not api:
        return [Syllabe(mot, tuple(api))]
    numeros = _numeros(list(api), langue)
    lettres: dict[int, str] = {}
    actuel = 0
    for g in decouper(mot, tuple(api), langue):
        if g.sons:
            voyelles = [i for i in g.sons if _voyelle(api[i], langue)]
            actuel = numeros[voyelles[0] if voyelles else g.sons[0]]
        lettres[actuel] = lettres.get(actuel, "") + g.lettres   # lettre muette : syllabe d'avant
    # À l'écrit, une consonne double se partage : pois|son, chaus|sure (pas poi|sson)
    rangs = sorted(lettres)
    for avant, n in zip(rangs, rangs[1:]):
        t = lettres[n]
        if langue == "fr" and len(t) > 2 and t[0] == t[1] and t[0].isalpha() and t[0].lower() not in "aeiouyéèêàâîôû":
            lettres[avant] += t[0]
            lettres[n] = t[1:]
    sortie = []
    for n in sorted(lettres):
        sons = tuple(s for s, k in zip(api, numeros) if k == n)
        sortie.append(Syllabe(lettres[n], sons))
    # Des lettres sans son au tout début (rare) : collées à la première syllabe
    if not sortie[0].api and len(sortie) > 1:
        sortie[1] = Syllabe(sortie[0].texte + sortie[1].texte, sortie[1].api)
        sortie = sortie[1:]
    return sortie


def avec_le_son(mot: str, api: list[str], cle: str, langue: str) -> list[Syllabe]:
    """Les syllabes qui contiennent le son travaillé : là où l'enfant a du mal.
    Vide si le mot n'a qu'une syllabe (il est déjà l'exercice) ou ne contient pas le son."""
    tout = syllabes(mot, api, langue)
    if len(tout) <= 1:
        return []
    son = normaliser(cle, langue)
    return [s for s in tout if any(normaliser(x, langue) == son for x in s.api)]
