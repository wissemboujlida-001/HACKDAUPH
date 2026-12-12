"""Le moteur d'analyse, utilisé par les routes : audio + mots attendus -> résultat détaillé.
L'audio est décodé et analysé EN MÉMOIRE, puis oublié (rien n'est écrit sur disque ici)."""
from __future__ import annotations

import json
from typing import Literal

import numpy as np
from fastapi import HTTPException

from nutq import youtube
from nutq.analyse import Erreur, ResultatMot, ResultatPhrase, analyser_phrase
from nutq.audio_io import AudioIllisible, convertir_en_wav
from nutq.bouche import nom_du_son
from nutq.lettres import deviner_api
from nutq.lexique import api_du_mot
from nutq.phonetics import normaliser
from nutq.recognizer import (MODELES, ReconnaisseurPhonemes, lire_audio, mesurer_voix, nettoyer,
                              pour_le_modele, voix_presente)

from .modeles import FauteDetail, MotDetail, ReponseAnalyse, VideoConseil

_MODELES_CHARGES: dict[str, ReconnaisseurPhonemes] = {}
SANS_CONSEIL = {"oubli du son", "son ajouté", "substitution"}    # le message dit déjà tout


def reconnaisseur(langue: str) -> ReconnaisseurPhonemes:
    """Un seul modèle chargé par langue, gardé en mémoire entre les requêtes."""
    nom = MODELES.get(langue, MODELES["ar"])
    if nom not in _MODELES_CHARGES:
        try:
            _MODELES_CHARGES[nom] = ReconnaisseurPhonemes(nom)
        except Exception:
            nom = MODELES["ar"]
            _MODELES_CHARGES.setdefault(nom, ReconnaisseurPhonemes(nom))
    return _MODELES_CHARGES[nom]


def api_attendu(langue: str, mot: str) -> list[str]:
    """Prononciation attendue : celle, vérifiée à la main, du lexique si le mot y est connu,
    sinon une estimation à partir de l'écriture (moins fiable)."""
    connue = api_du_mot(langue, mot)
    return connue if connue is not None else deviner_api(mot, langue)


def liste_mots(mots: str) -> list[str]:
    try:
        liste = json.loads(mots)
    except json.JSONDecodeError:
        raise HTTPException(422, "mots doit être une liste JSON, ex. [\"le\",\"chat\",\"dort\"]")
    if not isinstance(liste, list) or not liste or not all(isinstance(m, str) and m for m in liste):
        raise HTTPException(422, "mots doit être une liste JSON de mots non vide")
    return liste


def _conseil(fautes: list[Erreur], fr: bool) -> str:
    """Un conseil articulatoire/tactile pour la faute la plus utile du mot (sinon rien)."""
    if not fautes:
        return ""
    utiles = [f for f in fautes if f.type_erreur not in SANS_CONSEIL]
    f = utiles[0] if utiles else fautes[0]
    return f.conseil_fr if fr else f.conseil_ar


def _feedback(fr: bool, essai: int, mot_fautif: str | None) -> str:
    if mot_fautif is None:
        return ("Bravo ! Tu as bien dit toute la phrase." if fr
                else "أَحْسَنْتَ! قُلْتَ الْجُمْلَةَ كُلَّهَا جَيِّدًا.")
    if essai <= 1:
        return (f"Attention, regarde bien le mot « {mot_fautif} »." if fr
                else f"اِنْتَبِهْ، اُنْظُرْ جَيِّدًا إِلَى كَلِمَةِ « {mot_fautif} ».")
    return (f"Presque ! On reprend le mot « {mot_fautif} »." if fr
            else f"اِقْتَرَبْتَ! نُعِيدُ كَلِمَةَ « {mot_fautif} ».")


def message_faute(mot: str, f: Erreur, langue: str) -> str:
    """La faute dite simplement à l'enfant, dans sa langue."""
    a = nom_du_son(f.attendu, langue) if f.attendu else ""
    e = nom_du_son(f.entendu, langue) if f.entendu else ""
    if langue == "ar":
        quoi = (f"نَسِيتَ « {a} »" if f.operation == "oubli" else f"أَضَفْتَ « {e} »" if f.operation == "ajout"
                else f"قُلْتَ « {e} » بَدَلَ « {a} »")
        return f"فِي « {mot} »، {quoi}."
    quoi = (f"tu as oublié « {a} »" if f.operation == "oubli" else f"tu as ajouté « {e} »" if f.operation == "ajout"
            else f"tu as dit « {e} » au lieu de « {a} »")
    return f"Dans « {mot} », {quoi}."


def details(resultat: ResultatPhrase, mots_api: list[dict], statuts: list[str], langue: str) -> list[MotDetail]:
    """Le détail mot par mot : sons attendus, ce qui a été compris, et chaque faute avec sa lettre."""
    sortie = []
    for m, attendu, statut in zip(resultat.mots, mots_api, statuts):
        sortie.append(MotDetail(
            mot=m.mot, statut=statut, motSaute=m.statut == "mot_saute",
            sonsAttendus=[s for s in attendu["api"] if normaliser(s, langue)], entendu=list(m.entendu),
            fautes=[FauteDetail(son=f.attendu, lettre=nom_du_son(f.attendu, langue) if f.attendu else None,
                                sonDit=f.entendu, lettreDite=nom_du_son(f.entendu, langue) if f.entendu else None,
                                operation=f.operation, typeErreur=f.type_erreur, position=f.position,
                                message=message_faute(m.mot, f, langue))
                    for f in m.fautes]))
    return sortie


def video_conseil(langue: str, mot: ResultatMot | None) -> VideoConseil | None:
    """La vidéo YouTube qui traite la faute du premier mot raté (son travaillé d'abord)."""
    if mot is None:
        return None
    fautes = sorted((f for f in mot.fautes if f.attendu and f.operation != "ajout"),
                    key=lambda f: f is not mot.erreur_cible)
    for f in fautes:
        entendu = f.entendu if f.entendu and f.entendu != "-" else None
        v = youtube.suggestion(langue, f.attendu, entendu)
        if v:
            vid = youtube.id_video(v["url"])
            return VideoConseil(idYoutube=vid, url=v["url"], urlIntegration=f"https://www.youtube-nocookie.com/embed/{vid}",
                                titre=v["titre"], son=f.attendu, sonDit=entendu, precise=bool(v["precise"]),
                                choisieParOrthophoniste=bool(v["choisie"]))
    return None


def analyser_audio(contenu: bytes, langue: str, mots: list[str], essai: int, offre: str = "gratuite"
                   ) -> tuple[ReponseAnalyse, ResultatPhrase, list[dict]]:
    """Décode l'audio (webm, ogg, mp4 ou wav), reconnaît les sons et compare aux mots attendus.
    Offre gratuite : les fautes. Offre payante : en plus, la vidéo YouTube qui corrige la faute."""
    try:
        wav = convertir_en_wav(contenu)
    except AudioIllisible as exc:
        raise HTTPException(422, f"audio illisible : {exc}") from exc

    if not voix_presente(*mesurer_voix(lire_audio(wav))):
        raise HTTPException(422, "aucune voix détectée dans l'audio")

    sons = reconnaisseur(langue).transcrire(pour_le_modele(nettoyer(wav)))
    if not sons:
        raise HTTPException(422, "audio illisible : aucun son reconnu")

    mots_api = [{"mot": m, "api": api_attendu(langue, m)} for m in mots]
    resultat = analyser_phrase(sons, mots_api, cible="", langue=langue)

    fr = langue == "fr"
    statuts: list[Literal["ok", "erreur"]] = ["ok" if m.mot_reussi else "erreur" for m in resultat.mots]
    premier_fautif = next((m for m, s in zip(resultat.mots, statuts) if s == "erreur"), None)
    det = details(resultat, mots_api, statuts, langue)
    reponse = ReponseAnalyse(
        offre=offre,
        confiance=round(float(np.mean([s.proba for s in sons])), 3),
        motsStatuts=statuts,
        feedbackMessage=_feedback(fr, essai, premier_fautif.mot if premier_fautif else None),
        astuceTactile=_conseil(premier_fautif.fautes, fr) if premier_fautif else "",
        erreurDetectee=premier_fautif is not None,
        details=det,
        messagesFautes=[f.message for m in det for f in m.fautes][:6],
        videoConseil=video_conseil(langue, premier_fautif) if offre == "payante" else None,
    )
    return reponse, resultat, mots_api
