"""Santé du service et analyse d'un enregistrement (sans rien garder)."""
from __future__ import annotations

from fastapi import APIRouter, Form, HTTPException, UploadFile

from .. import config, moteur
from ..modeles import ReponseAnalyse
from ..securite import langue_valide

routeur = APIRouter(tags=["Analyse"])


@routeur.get("/sante", summary="Le service répond-il ?")
def sante() -> dict:
    return {"statut": "ok", "modeSecurise": bool(config.CLE_ORTHOPHONISTE)}


@routeur.post("/analyser", response_model=ReponseAnalyse,
              summary="Analyser un essai sans l'enregistrer dans le suivi")
async def analyser(audio: UploadFile, langue: str = Form(...), mots: str = Form(...),
                   etape: int = Form(1), essai: int = Form(1)) -> ReponseAnalyse:
    """`audio` : webm, ogg, mp4 ou wav. `mots` : liste JSON des mots attendus, dans l'ordre.
    Répond 422 (jamais un faux résultat) si l'audio est illisible, vide ou sans voix."""
    langue_valide(langue)
    if etape < 1 or essai < 1:
        raise HTTPException(422, "etape et essai commencent à 1")
    contenu = await audio.read()
    if len(contenu) > config.TAILLE_MAX_AUDIO:
        raise HTTPException(413, "audio trop gros")
    reponse, _, _ = moteur.analyser_audio(contenu, langue, moteur.liste_mots(mots), essai)
    return reponse
