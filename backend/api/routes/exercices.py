"""Contenu des exercices : sons, syllabes, mots et phrases ; voix modèle ; vidéo conseillée."""
from __future__ import annotations

from fastapi import APIRouter, HTTPException, Query, Response

from nutq import youtube
from nutq.bouche import nom_du_son
from nutq.lexique import charger
from nutq.syllabes import syllabes
from nutq.voix import audio_du_texte

from .. import moteur, parcours
from ..modeles import DemandeSyllabes, ProgrammeNiveau, SonDuParcours, SyllabesDuMot, VideoConseil
from ..parcours import trouver_son
from ..securite import langue_valide

routeur = APIRouter(tags=["Exercices"])


@routeur.get("/lexique/{langue}", summary="Sons à travailler, avec leurs syllabes, mots et phrases")
def lexique(langue: str) -> dict:
    langue_valide(langue)
    sons = []
    for son, infos in charger(langue)["sons"].items():
        sons.append({
            "son": son, "nom": infos.get("nom") or nom_du_son(son, langue),
            "syllabes": [{"texte": s["mot"], "api": s["api"]} for s in infos.get("syllabes", [])],
            "mots": [{"texte": m["mot"], "api": m["api"], "position": m.get("position", [])} for m in infos["mots"]],
            "phrases": [{"texte": p["texte"], "mots": [m["mot"] for m in p["mots"]]} for p in infos["phrases"]],
        })
    return {"langue": langue, "sons": sons}


@routeur.get("/parcours/sons", response_model=list[SonDuParcours],
             summary="Les sons du parcours, dans l'ordre, pour les deux langues")
def sons_du_parcours() -> list[SonDuParcours]:
    return [SonDuParcours(langue=langue, son=son) for langue in ("fr", "ar") for son in parcours.sons(langue)]


@routeur.get("/parcours", response_model=ProgrammeNiveau,
             summary="Les exercices d'une séance pour un son et un niveau (1 syllabes, 2 mots, 3 phrases)")
def programme_du_niveau(langue: str, son: str = Query(..., description="« ch », « ʃ », « ش »..."),
                        niveau: int = Query(1, ge=1, le=parcours.NIVEAUX),
                        graine: int = Query(0, ge=0, description="numéro de la séance : change l'ordre des exercices")
                        ) -> ProgrammeNiveau:
    """404 si le son n'est pas dans le lexique. Les lignes suivent le format du frontend : un exercice par ligne."""
    langue_valide(langue)
    cle = parcours.trouver_son(langue, son)
    if cle is None:
        raise HTTPException(404, f"son inconnu : {son}")
    return ProgrammeNiveau(langue=langue, son=parcours.nom(langue, cle), cle=cle, niveau=niveau,
                           niveaux=parcours.NIVEAUX, lignes=parcours.lignes(langue, cle, niveau, graine))


@routeur.get("/voix", summary="Le texte lu par la voix modèle (MP3)",
             responses={200: {"content": {"audio/mpeg": {}}}})
def voix(texte: str = Query(..., min_length=1, max_length=200), langue: str = Query("fr")) -> Response:
    """Arabe : voix tunisienne ; français : voix d'enfant. Internet nécessaire la première fois,
    ensuite le son est gardé en cache sur le serveur."""
    langue_valide(langue)
    mp3 = audio_du_texte(texte, langue)
    if mp3 is None:
        raise HTTPException(503, "voix indisponible (pas d'internet au premier usage ?)")
    return Response(mp3, media_type="audio/mpeg", headers={"Cache-Control": "public, max-age=86400"})


@routeur.get("/videos-youtube/suggestion", response_model=VideoConseil | None,
             summary="La vidéo YouTube pour une erreur (son attendu -> son dit)")
def suggestion(langue: str, son: str, sonDit: str | None = None) -> VideoConseil | None:
    """null s'il n'y a pas de vidéo vraiment adaptée (on ne montre jamais une vidéo hors sujet)."""
    langue_valide(langue)
    v = youtube.suggestion(langue, son, sonDit)
    if not v:
        return None
    vid = youtube.id_video(v["url"])
    return VideoConseil(idYoutube=vid, url=v["url"], urlIntegration=f"https://www.youtube-nocookie.com/embed/{vid}",
                        titre=v["titre"], son=son, sonDit=sonDit, precise=bool(v["precise"]),
                        choisieParOrthophoniste=bool(v["choisie"]))


@routeur.post("/syllabes", response_model=list[SyllabesDuMot],
              summary="Découper des mots en syllabes, et trouver celles qui contiennent le son travaillé")
def couper_en_syllabes(demande: DemandeSyllabes) -> list[SyllabesDuMot]:
    """Pour les exercices choisis par l'orthophoniste : l'enfant lit d'abord la syllabe difficile (« cha »),
    puis le mot (« chapeau »). La lecture de ces syllabes est ensuite jugée avec la prononciation du mot."""
    cle = trouver_son(demande.langue, demande.son)
    if cle is None:
        raise HTTPException(404, f"son inconnu : {demande.son}")
    sortie = []
    for mot in demande.mots:
        mot = mot.strip()
        if not mot or len(mot) > 40:
            raise HTTPException(422, "chaque mot : de 1 à 40 lettres")
        tout = syllabes(mot, moteur.api_attendu(demande.langue, mot), demande.langue)
        difficiles = moteur.syllabes_a_travailler(demande.langue, cle, mot)
        sortie.append(SyllabesDuMot(mot=mot, syllabes=[s.texte for s in tout], aTravailler=[s.texte for s in difficiles]))
    return sortie
