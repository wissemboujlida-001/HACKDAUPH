"""Phonétique : normalisation des symboles et traits articulatoires.

Le modèle de reconnaissance écrit les sons en alphabet phonétique (API).
On normalise ces symboles pour comparer ce que l'enfant a dit avec ce qui
était attendu, et on décrit chaque consonne par ses traits articulatoires
(lieu, mode, voisement) pour expliquer l'erreur.
"""
from __future__ import annotations

import unicodedata

# Signes à retirer : longueur, accent, liaison, emphase, nasalisation...
_A_RETIRER = {"ː", "ˑ", "ˈ", "ˌ", "͡", "‿", "ˤ", "ˠ", "ʰ", "ʲ", "ʷ", "̃", "̩", "̯", "̪", "̥", "̬"}

# Équivalences communes aux deux langues
_EQUIV_COMMUNES = {
    "ɡ": "g",
    "dʒ": "ʒ",   # ج se prononce ʒ en Tunisie : on accepte les deux
    "ʤ": "ʒ",
    "ʧ": "tʃ",
    "ɑ": "a", "æ": "a", "ɐ": "a", "ä": "a", "ʌ": "a", "ɒ": "o", "ɤ": "o",
    "ɜ": "e", "ɘ": "e", "ɞ": "œ", "ʏ": "y", "ɯ": "u", "ɨ": "i",
    "ɛ": "e", "ə": "e", "ɪ": "i", "ʊ": "u", "ɔ": "o",
    "ø": "œ", "ɵ": "œ",
    "ɫ": "l",
}

# En français, tous les « r » sont acceptés (r roulé = accent, pas une erreur).
_EQUIV_FR = {"r": "ʁ", "ʀ": "ʁ", "ɾ": "ʁ", "χ": "ʁ", "ɹ": "ʁ"}
# En arabe, ر (r roulé) et غ (ʁ / ɣ) sont deux sons différents.
_EQUIV_AR = {"ɾ": "r", "ʀ": "r", "ɹ": "r", "ɣ": "ʁ"}

VOYELLES = set("aeiouyœ")

# Voyelles dites par le nez : « an », « in », « on », « un ». Le modèle français écrit la voyelle, puis un
# tilde. normaliser() le retire ; ces noms servent à comparer et à afficher (« chant » n'est pas « chat »).
TILDE = "\u0303"
NASALES = {"a": "ɑ̃", "e": "ɛ̃", "o": "ɔ̃", "œ": "œ̃"}

# Le modèle multilingue écrit parfois deux sons en un symbole : بَيْت entendu « b aɪ t »
DIPHTONGUES = {"aɪ": "a j", "eɪ": "a j", "ɔɪ": "o j", "aʊ": "a w", "oʊ": "o"}


def _retirer_diacritiques(symbole: str) -> str:
    s = unicodedata.normalize("NFD", symbole)
    # On retire les marques combinantes (tilde, etc.) et les modificateurs listés
    return "".join(c for c in s if c not in _A_RETIRER and unicodedata.category(c) != "Mn")


def normaliser(symbole: str, langue: str) -> str:
    """Ramène un symbole phonétique à sa forme de comparaison."""
    s = _retirer_diacritiques(symbole.strip())
    s = "".join(c for c in s if c not in _A_RETIRER)
    if not s:
        return ""
    # Le modèle multilingue encode parfois une voyelle avec un ton (u5, i2).
    # Le ton ne distingue pas les voyelles de l'arabe. Garder les diphtongues entières.
    if langue == "ar" and len(s) == 2 and s[1] in "12345" and _EQUIV_COMMUNES.get(s[0], s[0]) in VOYELLES:
        s = s[0]
    s = _EQUIV_COMMUNES.get(s, s)
    table = _EQUIV_FR if langue == "fr" else _EQUIV_AR
    s = table.get(s, s)
    # Une consonne doublée (gémination arabe : ʃʃ) compte comme une seule
    if len(s) == 2 and s[0] == s[1]:
        s = s[0]
    return s


def normaliser_suite(symboles: list[str], langue: str) -> list[str]:
    sortie = []
    for s in symboles:
        n = normaliser(s, langue)
        if n:
            sortie.append(n)
    return sortie


# ---------------------------------------------------------------------------
# Traits articulatoires des consonnes : (lieu, mode, voisé)
# ---------------------------------------------------------------------------
TRAITS = {
    "p": ("bilabial", "occlusive", False), "b": ("bilabial", "occlusive", True),
    "m": ("bilabial", "nasale", True),
    "f": ("labiodental", "fricative", False), "v": ("labiodental", "fricative", True),
    "θ": ("dental", "fricative", False), "ð": ("dental", "fricative", True),
    "t": ("alvéolaire", "occlusive", False), "d": ("alvéolaire", "occlusive", True),
    "s": ("alvéolaire", "fricative", False), "z": ("alvéolaire", "fricative", True),
    "n": ("alvéolaire", "nasale", True),
    "l": ("alvéolaire", "latérale", True),
    "r": ("alvéolaire", "roulée", True),
    "ʃ": ("postalvéolaire", "fricative", False), "ʒ": ("postalvéolaire", "fricative", True),
    "tʃ": ("postalvéolaire", "affriquée", False),
    "j": ("palatal", "approximante", True), "ɲ": ("palatal", "nasale", True),
    "w": ("vélaire", "approximante", True), "ɥ": ("palatal", "approximante", True),
    "k": ("vélaire", "occlusive", False), "g": ("vélaire", "occlusive", True),
    "x": ("vélaire", "fricative", False),
    "ʁ": ("uvulaire", "fricative", True), "q": ("uvulaire", "occlusive", False),
    "ħ": ("pharyngal", "fricative", False), "ʕ": ("pharyngal", "fricative", True),
    "h": ("glottal", "fricative", False), "ʔ": ("glottal", "occlusive", False),
}

# Ordre d'avant en arrière dans la bouche (sert au sens de l'erreur)
ORDRE_LIEU = ["bilabial", "labiodental", "dental", "alvéolaire", "postalvéolaire",
              "palatal", "vélaire", "uvulaire", "pharyngal", "glottal"]

# Sons absents de l'arabe : une erreur sur eux en français relève souvent
# de l'apprentissage de la langue, pas d'un trouble.
ABSENTS_EN_ARABE = {"p", "v", "y", "œ", "e", "o", "ɲ", "ɥ"}
# Sons absents du français
ABSENTS_EN_FRANCAIS = {"ħ", "ʕ", "q", "x", "θ", "ð", "h", "ʔ", "r"}


def est_voyelle(p: str) -> bool:
    return p in VOYELLES


def est_nasale(symbole: str, langue: str) -> bool:
    return langue == "fr" and TILDE in unicodedata.normalize("NFD", symbole) and normaliser(symbole, langue) in NASALES


def cout_substitution(a: str, b: str) -> float:
    """Coût entre 0 (identiques) et 1 (très différents)."""
    if a == b:
        return 0.0
    va, vb = est_voyelle(a), est_voyelle(b)
    if va and vb:
        return 0.5
    if va != vb:
        return 1.0
    ta, tb = TRAITS.get(a), TRAITS.get(b)
    if ta is None or tb is None:
        return 0.65         # consonne inconnue du tableau : reste un remplacement (moins cher qu'un oubli à 0,7)
    cout = 0.2
    if ta[0] != tb[0]:
        ecart = abs(ORDRE_LIEU.index(ta[0]) - ORDRE_LIEU.index(tb[0]))
        cout += min(0.3, 0.1 * ecart)
    if ta[1] != tb[1]:
        cout += 0.25
    if ta[2] != tb[2]:
        cout += 0.15
    # Toujours moins cher qu'un oubli (0,7) : une consonne remplacée reste une substitution
    return min(cout, 0.65)
