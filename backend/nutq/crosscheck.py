"""Test croisé français / arabe.

Question : quand l'enfant rate un son dans une langue, sait-il le produire
dans l'autre ? Cela distingue un trouble d'articulation d'une difficulté
de lecture ou d'apprentissage de la langue.
"""
from __future__ import annotations

from .phonetics import ABSENTS_EN_ARABE, ABSENTS_EN_FRANCAIS

CONCLUSIONS = {
    "langue_seconde": "Ce son n'existe pas dans l'autre langue de l'enfant : erreur liée à "
                      "l'apprentissage de la langue, pas d'alerte.",
    "pas_articulation": "L'enfant sait produire ce son dans l'autre langue : la difficulté "
                        "vient plutôt de la lecture ou de la langue, pas de l'articulation.",
    "articulation_probable": "Le son est raté dans les deux langues : difficulté "
                             "d'articulation probable, à signaler à l'orthophoniste.",
    "indetermine": "Résultat incertain : aucune conclusion, à faire écouter par l'orthophoniste.",
}


def conclure(son: str, langue_exercice: str, statut_exercice: str,
             statut_autre_langue: str | None) -> str:
    """Statuts possibles : correct | erreur | incertain | None (pas encore testé).

    Retourne une clé de CONCLUSIONS (ou "" si rien à conclure).
    """
    if statut_exercice == "correct":
        return ""
    absents = ABSENTS_EN_ARABE if langue_exercice == "fr" else ABSENTS_EN_FRANCAIS
    if son in absents:
        return "langue_seconde"
    if statut_exercice == "incertain" or statut_autre_langue in (None, "incertain"):
        return "indetermine"
    if statut_autre_langue == "correct":
        return "pas_articulation"
    return "articulation_probable"
