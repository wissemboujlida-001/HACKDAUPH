"""Le moteur d'analyse, utilisé par les routes : audio + mots attendus -> résultat détaillé.
L'audio est décodé et analysé EN MÉMOIRE, puis oublié (rien n'est écrit sur disque ici)."""
from __future__ import annotations

import json
from threading import Lock
from typing import Literal

import numpy as np
from fastapi import HTTPException

from nutq import youtube
from nutq.analyse import Erreur, ResultatMot, ResultatPhrase, analyser_mot, analyser_phrase
from nutq.audio_io import AudioIllisible, convertir_en_wav
from nutq.bouche import nom_du_son
from nutq.lettres import deviner_api
from nutq.lexique import api_du_mot, charger
from nutq.syllabes import Syllabe, avec_le_son, syllabes
from nutq.phonetics import normaliser
from nutq.recognizer import (MODELES, ReconnaisseurPhonemes, lire_audio, mesurer_voix, nettoyer,
                              pour_le_modele, voix_presente)

from . import retour as retours
from .modeles import FauteDetail, MotDetail, ReponseAnalyse, VideoConseil
from .parcours import trouver_son

_MODELES_CHARGES: dict[str, ReconnaisseurPhonemes] = {}
_CHARGEMENT = Lock()
SANS_CONSEIL = {"oubli du son", "son ajouté", "substitution"}    # le message dit déjà tout


def reconnaisseur(langue: str) -> ReconnaisseurPhonemes:
    """Un seul modèle chargé par langue, gardé en mémoire entre les requêtes."""
    nom = MODELES.get(langue, MODELES["ar"])
    with _CHARGEMENT:
        if nom in _MODELES_CHARGES:
            return _MODELES_CHARGES[nom]
        try:
            _MODELES_CHARGES[nom] = ReconnaisseurPhonemes(nom)
        except Exception:
            secours = MODELES["ar"]
            if secours == nom:
                raise
            if secours not in _MODELES_CHARGES:
                _MODELES_CHARGES[secours] = ReconnaisseurPhonemes(secours)
            return _MODELES_CHARGES[secours]
        return _MODELES_CHARGES[nom]


# Syllabes déjà découpées (« cha » de « chapeau ») : leur prononciation vient du mot entier, jamais devinée.
_SYLLABES_CONNUES: dict[tuple[str, str], list[str]] = {}
_SYLLABES_DU_LEXIQUE: dict[str, dict[str, list[str]]] = {}


def _syllabes_du_lexique(langue: str) -> dict[str, list[str]]:
    """Toutes les syllabes des mots du lexique, avec leur prononciation (calculé une fois)."""
    if langue not in _SYLLABES_DU_LEXIQUE:
        index: dict[str, list[str]] = {}
        for infos in charger(langue)["sons"].values():
            mots = list(infos["mots"]) + [m for p in infos["phrases"] for m in p["mots"]]
            for m in mots:
                for s in syllabes(m["mot"], m["api"], langue):
                    index.setdefault(s.texte, list(s.api))
        _SYLLABES_DU_LEXIQUE[langue] = index
    return _SYLLABES_DU_LEXIQUE[langue]


def api_attendu(langue: str, mot: str) -> list[str]:
    """Prononciation attendue : celle, vérifiée à la main, du lexique si le mot y est connu ; pour une syllabe
    découpée d'un mot, celle du mot entier ; sinon une estimation à partir de l'écriture (moins fiable)."""
    connue = api_du_mot(langue, mot)
    if connue is not None:
        return connue
    syllabe = _syllabes_du_lexique(langue).get(mot) or _SYLLABES_CONNUES.get((langue, mot))
    return list(syllabe) if syllabe else deviner_api(mot, langue)


def syllabes_a_travailler(langue: str, cle: str, mot: str) -> list[Syllabe]:
    """Les syllabes du mot qui contiennent le son travaillé ; retenues pour juger leur lecture ensuite."""
    choisies = avec_le_son(mot, api_attendu(langue, mot), cle, langue)
    travaillables = []
    for s in choisies:
        # L'enfant verra cette graphie seule. Ne pas la proposer si le moteur
        # lui associe déjà une autre prononciation (ex. « son » de « maison »).
        connue = api_du_mot(langue, s.texte) or _syllabes_du_lexique(langue).get(s.texte)
        if connue is None:
            connue = _SYLLABES_CONNUES.setdefault((langue, s.texte), list(s.api))
        if tuple(connue) == s.api:
            travaillables.append(s)
    return travaillables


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


def analyser_audio(contenu: bytes, langue: str, mots: list[str], essai: int, offre: str = "gratuite",
                   son: str = "", niveau_habituel: float | None = None
                   ) -> tuple[ReponseAnalyse, ResultatPhrase, list[dict]]:
    """Décode l'audio (webm, ogg, mp4 ou wav), reconnaît les sons et juge EXACTEMENT comme la première
    version (app.py) : un mot seul (ou une syllabe) avec analyser_mot, une phrase avec analyser_phrase,
    toujours par rapport au son travaillé (`son` : « ch », « ʃ », « ش »...).
    niveau_habituel : volume habituel de la voix de l'enfant (dB), appris sur ses mots réussis.
    Offre gratuite : les fautes. Offre payante : en plus, la vidéo YouTube qui corrige la faute."""
    try:
        wav = convertir_en_wav(contenu)
    except AudioIllisible as exc:
        raise HTTPException(422, f"audio illisible : {exc}") from exc

    # La présence d'une voix se mesure sur l'enregistrement d'origine (app.py, ecouter)
    niveau, contraste = mesurer_voix(lire_audio(wav))
    if not voix_presente(niveau, contraste, niveau_habituel):
        raise HTTPException(422, "aucune voix détectée dans l'audio")

    signal = pour_le_modele(nettoyer(wav), langue=langue, texte=mots[0] if len(mots) == 1 else "")
    sons = reconnaisseur(langue).transcrire(signal)
    if not sons:
        raise HTTPException(422, "audio illisible : aucun son reconnu")

    cible = (trouver_son(langue, son) or "") if son else ""
    mots_api = [{"mot": m, "api": api_attendu(langue, m)} for m in mots]
    if len(mots_api) == 1:
        m = mots_api[0]
        r = analyser_mot(sons, m["api"], cible, langue, m["mot"])
        resultat = ResultatPhrase([r])
        statuts = [retours.statut_mot(r)]
        retour, video = retours.retour_mot(r, [s.son for s in sons], m["api"], m["mot"], langue)
    else:
        resultat = analyser_phrase(sons, mots_api, cible, langue)
        statuts = [retours.statut_mot(r) for r in resultat.mots]
        retour, video = retours.retour_phrase(resultat, mots_api, langue), None
        if offre == "payante":
            # Nutq Plus : la vidéo de la faute du premier mot raté (son travaillé d'abord)
            fautif = next((m for m, s in zip(resultat.mots, statuts) if s == "erreur"), None)
            for f in sorted((f for f in (fautif.fautes if fautif else []) if f.attendu and f.operation != "ajout"),
                            key=lambda f: f is not fautif.erreur_cible):
                video, retour.introVideo = retours.choisir_video(f, langue)
                if video:
                    break

    fr = langue == "fr"
    premier_fautif = next((m for m, s in zip(resultat.mots, statuts) if s == "erreur"), None)
    det = details(resultat, mots_api, statuts, langue)
    reponse = ReponseAnalyse(
        offre=offre,
        confiance=round(float(np.mean([s.proba for s in sons])), 3),
        motsStatuts=statuts,
        feedbackMessage=retour.titre,
        astuceTactile=retour.conseil or (_conseil(premier_fautif.fautes, fr) if premier_fautif else ""),
        erreurDetectee=premier_fautif is not None,
        details=det,
        messagesFautes=retour.messages[:6],
        videoConseil=video if offre == "payante" else None,
        retour=retour if offre == "payante" else retour.model_copy(update={"introVideo": ""}),
        niveauVoix=round(float(niveau), 2),
    )
    return reponse, resultat, mots_api
