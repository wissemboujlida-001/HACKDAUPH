"""Lettres ↔ sons : quelles lettres du mot écrivent quel son ?

Sert à montrer l'erreur DANS le mot :  ch·a·p·eau  ↔  ʃ a p o.
Le découpage est calculé tout seul à partir du mot et de sa prononciation :
rien de plus à écrire dans le lexique quand on ajoute un mot.

Méthode : on essaie toutes les façons de couper le mot et on garde la moins coûteuse.
Une écriture connue (« eau » pour o) ne coûte rien, une lettre muette coûte un peu,
une correspondance inconnue coûte cher.
"""
from __future__ import annotations

import unicodedata
from dataclasses import dataclass, field
from functools import lru_cache

from .phonetics import normaliser

LETTRE_MUETTE, INCONNU, SON_SANS_LETTRE = 0.6, 1.5, 2.0

# ---------------------------------------------------------------- français
# écriture -> sons possibles (symboles normalisés ; « ~ » = voyelle nasale)
_FR = {
    "a": "a", "à": "a", "â": "a", "e": "e", "é": "e", "è": "e", "ê": "e", "ë": "e", "ai": "e", "aî": "e", "ei": "e",
    "er": "e", "ez": "e", "i": "i/j", "î": "i", "ï": "i/j", "y": "i/j", "o": "o", "ô": "o", "au": "o", "eau": "o",
    "ou": "u/w", "où": "u", "oû": "u", "u": "y/ɥ", "û": "y", "eu": "œ", "œu": "œ", "oeu": "œ",
    "oi": "w a", "oî": "w a", "oy": "w a j", "ay": "e j", "oin": "w e~",
    "on": "o~", "om": "o~", "an": "a~", "am": "a~", "en": "a~/e~", "em": "a~", "in": "e~", "im": "e~", "yn": "e~",
    "ym": "e~", "ain": "e~", "ein": "e~", "un": "œ~/e~", "um": "œ~",
    "b": "b", "c": "k/s", "ç": "s", "ch": "ʃ/k", "d": "d", "f": "f", "ph": "f", "g": "g/ʒ", "ge": "ʒ", "gn": "ɲ",
    "gu": "g", "j": "ʒ", "k": "k", "ck": "k", "l": "l", "ill": "j", "il": "j", "m": "m", "n": "n", "p": "p",
    "q": "k", "qu": "k", "r": "ʁ", "s": "s/z", "sc": "s", "t": "t/s", "th": "t", "v": "v", "w": "w/v",
    "x": "k s/g z/s/z", "z": "z",
}
_FR |= {c * 2: _FR[c] for c in "bcdfgmnprt"} | {"ss": "s", "ll": "l/j"}

# ---------------------------------------------------------------- arabe
_AR = {"ب": "b", "ت": "t", "ث": "θ", "ج": "ʒ", "ح": "ħ", "خ": "x", "د": "d", "ذ": "ð", "ر": "r", "ز": "z", "س": "s",
       "ش": "ʃ", "ص": "s", "ض": "d", "ط": "t", "ظ": "ð", "ع": "ʕ", "غ": "ʁ", "ف": "f", "ق": "q", "ك": "k", "ل": "l",
       "م": "m", "ن": "n", "ه": "h", "و": "w", "ي": "j", "ة": "t", "ء": "ʔ", "أ": "ʔ", "إ": "ʔ", "ؤ": "ʔ", "ئ": "ʔ"}
_AR_NON_LIEES = set("اأإآدذرزوؤىةء")       # lettres qui ne s'attachent pas à la suivante
_AR_LONGUES = {"ا": "a", "ى": "a", "و": "u", "ي": "i"}
_AR_VOYELLES = {"َ": "a", "ُ": "u", "ِ": "i"}                 # fatha, damma, kasra
_AR_TANWIN = {"ً": "a", "ٌ": "u", "ٍ": "i"}


@dataclass(frozen=True)
class Groupe:
    lettres: str
    sons: tuple[int, ...] = ()      # indices des sons attendus écrits par ces lettres (vide = lettre muette)


def _sons(api: tuple[str, ...], langue: str) -> list[str]:
    sortie = []
    for s in api:
        n = normaliser(s, langue)
        if n:
            sortie.append(n + ("~" if "̃" in unicodedata.normalize("NFD", s) else ""))
    return sortie


def _unites(mot: str, langue: str) -> list[str]:
    """Français : une lettre. Arabe : une lettre avec ses signes (شَ)."""
    if langue == "fr":
        return list(unicodedata.normalize("NFC", mot))
    unites: list[str] = []
    for c in mot:
        if unites and unicodedata.category(c) == "Mn":
            unites[-1] += c
        else:
            unites.append(c)
    return unites


def _choix_fr(unites: list[str], i: int):
    """(nombre de lettres, sons écrits, coût) possibles à partir de la lettre i."""
    for n in range(1, 4):
        ecriture = "".join(unites[i:i + n]).lower()
        if len(ecriture) == n and ecriture in _FR:
            for sons in _FR[ecriture].split("/"):
                yield n, sons.split(), 0.0


def _choix_ar(unites: list[str], i: int):
    base, signes = unites[i][0], unites[i][1:]
    voyelle = next((_AR_VOYELLES[c] for c in signes if c in _AR_VOYELLES), None)
    tanwin = next((_AR_TANWIN[c] for c in signes if c in _AR_TANWIN), None)
    suivante = unites[i + 1] if i + 1 < len(unites) else ""
    if base in _AR_LONGUES and not voyelle:
        yield 1, [_AR_LONGUES[base]], 0.0                    # voyelle longue : بَا
    if base == "آ":
        yield 1, ["ʔ", "a"], 0.0
        yield 1, ["a"], 0.1
    consonne = _AR.get(base)
    if consonne is None:
        return
    allongee = voyelle is not None and _AR_LONGUES.get(suivante) == voyelle
    if tanwin:
        yield 1, [consonne, tanwin, "n"], 0.0
    if voyelle and not allongee:
        yield 1, [consonne, voyelle], 0.0
        if consonne == "ʔ":
            yield 1, [voyelle], 0.1                          # hamza non écrite dans la prononciation
    if base == "ة":
        yield 1, [], 0.0                                     # ة muette à la pause
    yield 1, [consonne], 0.0 if allongee or not (voyelle or tanwin) else 0.2


@lru_cache(maxsize=None)
def decouper(mot: str, api: tuple[str, ...], langue: str) -> tuple[Groupe, ...]:
    """Coupe le mot en groupes de lettres et dit quels sons attendus chacun écrit."""
    unites, sons = _unites(mot, langue), _sons(api, langue)
    n, m = len(unites), len(sons)
    choix = _choix_fr if langue == "fr" else _choix_ar
    # meilleur[i, j] : (coût, découpage) pour les lettres à partir de i et les sons à partir de j
    meilleur: dict[tuple[int, int], tuple[float, tuple]] = {(n, m): (0.0, ())}
    for i in range(n, -1, -1):
        for j in range(m, -1, -1):
            options = []
            if i < n:
                options = [(k, len(s), c) for k, s, c in choix(unites, i) if sons[j:j + len(s)] == s]
                muette = 0.0 if not unites[i][0].isalpha() else LETTRE_MUETTE
                options += [(1, 0, muette), (1, 1, INCONNU)]
            options.append((0, 1, SON_SANS_LETTRE))
            candidats = [(c + meilleur[i + k, j + s][0], ((i, i + k, j, j + s),) + meilleur[i + k, j + s][1])
                         for k, s, c in options if (i + k, j + s) in meilleur]
            if candidats and (i, j) != (n, m):
                meilleur[i, j] = min(candidats, key=lambda c: (c[0], len(c[1])))
    groupes: list[Groupe] = []
    for a, b, x, y in meilleur[0, 0][1]:
        if a == b and groupes:          # son sans lettre : rattaché aux lettres précédentes
            groupes[-1] = Groupe(groupes[-1].lettres, groupes[-1].sons + tuple(range(x, y)))
        else:
            groupes.append(Groupe("".join(unites[a:b]), tuple(range(x, y))))
    return tuple(groupes)


# ---------------------------------------------------------------- l'erreur dans le mot
@dataclass(frozen=True)
class Morceau:
    texte: str          # lettres du mot, ou son en trop
    etat: str           # juste | remplace | oublie | ajoute | incertain


def lettres_du_son(mot: str, api: list[str], position: int, langue: str) -> str:
    """Lettres qui écrivent ce son, seulement si elles n'écrivent que lui (« eau », mais pas « oi »)."""
    for g in decouper(mot, tuple(api), langue):
        if g.sons == (position,):
            return g.lettres.lower()
    return ""


def montrer(mot: str, api: list[str], fautes: list, langue: str, doutes: list = ()) -> list[Morceau]:
    """Coupe le mot en morceaux justes ou fautifs, avec les sons en trop à leur place.
    `fautes` et `doutes` : objets avec `operation` (substitution | oubli | ajout), `position` et `entendu`."""
    faux = {f.position: f.operation for f in fautes if f.operation != "ajout"}
    ajouts = {f.position: f.entendu for f in fautes if f.operation == "ajout"}
    douteux = {f.position for f in doutes}
    morceaux: list[Morceau] = []

    def poser(texte: str, etat: str) -> None:
        if morceaux and etat == "juste" and morceaux[-1].etat == "juste":
            morceaux[-1] = Morceau(morceaux[-1].texte + texte, etat)      # « ch » + « a » = « cha »
        else:
            morceaux.append(Morceau(texte, etat))

    en_attente = [ajouts[-1]] if -1 in ajouts else []       # sons en trop pas encore placés
    for g in decouper(mot, tuple(api), langue):
        if g.sons or not morceaux:                          # une lettre muette reste collée au son d'avant
            for a in en_attente:
                poser(a, "ajoute")
            en_attente = []
        etats = [faux[k] for k in g.sons if k in faux]
        if not etats:
            poser(g.lettres, "incertain" if douteux & set(g.sons) else "juste")
        else:
            tout_oublie = len(etats) == len(g.sons) and set(etats) == {"oubli"}
            poser(g.lettres, "oublie" if tout_oublie else "remplace")
        en_attente += [ajouts[k] for k in g.sons if k in ajouts]
    for a in en_attente:
        poser(a, "ajoute")
    return _garder_attaches(morceaux) if langue == "ar" else morceaux


def deviner_api(mot: str, langue: str) -> list[str]:
    """Prononciation API estimée à partir de l'écriture, pour un mot absent du lexique.
    Contrairement aux mots du lexique, cette prononciation n'est pas vérifiée à la main :
    à préférer `api_du_mot` (nutq.lexique) quand le mot y est connu."""
    unites = _unites(mot, langue)
    i, n, sortie = 0, len(unites), []
    if langue == "fr":
        while i < n:
            for taille in (3, 2, 1):
                ecriture = "".join(unites[i:i + taille]).lower()
                if len(ecriture) == taille and ecriture in _FR:
                    sortie += _FR[ecriture].split("/")[0].split()
                    i += taille
                    break
            else:
                i += 1    # lettre inconnue (ponctuation...) : ignorée
        return sortie
    while i < n:
        choix = next(_choix_ar(unites, i), None)
        if choix is None:
            i += 1
            continue
        taille, sons, _ = choix
        sortie += sons
        i += taille
    return sortie


def _garder_attaches(morceaux: list[Morceau]) -> list[Morceau]:
    """Arabe : un « +x » posé au milieu du mot ne doit pas détacher les lettres voisines."""
    sortie = list(morceaux)
    for k in range(1, len(sortie) - 1):
        if sortie[k].etat == "ajoute":
            avant = [c for c in sortie[k - 1].texte if unicodedata.category(c) != "Mn"][-1]
            if avant not in _AR_NON_LIEES:
                sortie[k - 1] = Morceau(sortie[k - 1].texte + "\u200d", sortie[k - 1].etat)
                sortie[k + 1] = Morceau("\u200d" + sortie[k + 1].texte, sortie[k + 1].etat)
    return sortie
