"""Santé du service et analyse d'un enregistrement (sans rien garder)."""
from __future__ import annotations

from fastapi import APIRouter, Form, HTTPException, UploadFile

from .. import config, moteur
from ..modeles import ReponseAnalyse
from ..securite import langue_valide, offre_valide

routeur = APIRouter(tags=["Analyse"])


@routeur.get("/sante", summary="Le service répond-il ?")
def sante() -> dict:
    return {"statut": "ok", "modeSecurise": bool(config.CLE_ORTHOPHONISTE),
            "cleServeur": bool(config.CLE_SERVEUR), "offres": ["gratuite", "payante"]}


@routeur.post("/analyser", response_model=ReponseAnalyse,
              summary="Analyser un essai sans l'enregistrer dans le suivi")
def analyser(audio: UploadFile, langue: str = Form(...), mots: str = Form(...),
                   etape: int = Form(1), essai: int = Form(1),
                   offre: str = Form("gratuite", description="gratuite | payante (selon l'abonnement du parent)"),
                   son: str = Form("", max_length=20, description="son travaillé : « ch », « ʃ », « ش »… "
                                   "(les fautes sur ce son comptent d'abord, comme dans la première version)"),
                   niveauHabituel: float | None = Form(None, ge=-120, le=20, description="volume habituel de la "
                                                       "voix de l'enfant (dB), renvoyé par le site depuis niveauVoix")
                   ) -> ReponseAnalyse:
    """`audio` : webm, ogg, mp4 ou wav. `mots` : liste JSON des mots attendus, dans l'ordre.
    Un seul mot (ou syllabe) : jugé comme l'onglet « Mot » de la première version ; plusieurs : comme « Phrase ».
    Offre gratuite : statut par mot et fautes. Offre payante : en plus, `videoConseil`.
    Répond 422 (jamais un faux résultat) si l'audio est illisible, vide ou sans voix."""
    langue_valide(langue)
    offre = offre_valide(offre)
    if etape < 1 or essai < 1:
        raise HTTPException(422, "etape et essai commencent à 1")
    contenu = audio.file.read(config.TAILLE_MAX_AUDIO + 1)
    if len(contenu) > config.TAILLE_MAX_AUDIO:
        raise HTTPException(413, "audio trop gros")
    reponse, _, _ = moteur.analyser_audio(contenu, langue, moteur.liste_mots(mots), essai, offre,
                                          son=son, niveau_habituel=niveauHabituel)
    return reponse
