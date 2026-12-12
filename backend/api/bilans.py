"""Bilans pour l'orthophoniste (lettres, mots, fautes), mis en forme pour l'API.
Utilisé par /bilan (sans mémoire, pour Spring Boot) et par /patients/{p}/bilan (mode autonome)."""
from __future__ import annotations

from nutq.bouche import nom_du_son
from nutq.suivi import Seance, bilan_des_lettres, bilan_des_mots, fautes_frequentes

from .modeles import FauteFrequente, LettreBilan, MotBilan


def _lettre(son: str | None, langue: str) -> str | None:
    return nom_du_son(son, langue) if son else None


def lettres(seances: list[Seance]) -> list[LettreBilan]:
    return [LettreBilan(langue=b["langue"], son=b["son"], lettre=nom_du_son(b["son"], b["langue"]),
                        dite=b["essais"], fausse=b["fautes"], reussite=b["reussite"],
                        aLaPlace=[{"son": x, "lettre": nom_du_son(x, b["langue"]), "fois": n} for x, n in b["a_la_place"]],
                        oubliee=b["oublis"], mots=b["mots"], debut=b["debut"], fin=b["fin"], nbSeances=b["nb_seances"])
            for b in bilan_des_lettres(seances)]


def mots(seances: list[Seance]) -> list[MotBilan]:
    return [MotBilan(langue=b["langue"], mot=b["mot"], dit=b["dit"], rate=b["rate"], saute=b["saute"],
                     reussite=b["reussite"], debut=b["debut"], fin=b["fin"], nbSeances=b["nb_seances"],
                     fautes=[{"lettre": _lettre(c["attendu"], b["langue"]), "lettreDite": _lettre(c["entendu"], b["langue"]),
                              "son": c["attendu"], "sonDit": c["entendu"], "operation": c["operation"], "fois": c["fois"]}
                             for c in b["confusions"]])
            for b in bilan_des_mots(seances)]


def fautes(seances: list[Seance]) -> list[FauteFrequente]:
    return [FauteFrequente(langue=c["langue"], son=c["attendu"], sonDit=c["entendu"], operation=c["operation"] or "",
                           lettre=_lettre(c["attendu"], c["langue"]), lettreDite=_lettre(c["entendu"], c["langue"]),
                           typeErreur=c["type"] or "", fois=c["fois"], mots=c["mots"])
            for c in fautes_frequentes(seances)]
