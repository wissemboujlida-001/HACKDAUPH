"""Suivi des patients : séances, essais (avec la vidéo de la bouche si le parent a donné son accord),
bilan des lettres pour l'orthophoniste.

Côté enfant (ouvert)      : commencer une séance, envoyer un essai, terminer, lire l'état de l'accord vidéo.
Côté orthophoniste (clé)  : liste des patients, séances, bilan, notes, accord vidéo, vidéos, vidéos YouTube.
"""
from __future__ import annotations

from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile
from fastapi.responses import FileResponse

from nutq import camera, youtube
from nutq.bouche import nom_du_son
from nutq.phonetics import normaliser
from nutq.suivi import Essai, Seance, Suivi, bilan_des_lettres, details_fautes, fautes_frequentes, maintenant

from .. import config, moteur
from ..modeles import (Accord, Bilan, ChoixVideo, DemandeAccord, EssaiSuivi, FauteFrequente, LettreBilan, Notes,
                       PatientResume, PointProgression, ReponseEssai, ResumeSeance, SeanceCreee, SeanceSuivi)
from ..securite import langue_valide, orthophoniste, patient_valide, seance_valide, video_valide

routeur = APIRouter(tags=["Suivi des patients"])
ORTHO = [Depends(orthophoniste)]


def _suivi(patient: str) -> Suivi:
    return Suivi(config.DOSSIER_ENFANTS, patient_valide(patient))


def _seance(sv: Suivi, seance: str) -> Seance:
    seance_valide(seance)
    trouvee = next((s for s in sv.seances() if s.fichier == seance), None)
    if trouvee is None:
        raise HTTPException(404, "séance introuvable")
    return trouvee


def _accord(patient: str) -> Accord:
    a = camera.accord(config.DOSSIER_ENFANTS, patient)
    return Accord(accord=True, donnePar=a.get("donne_par", ""), date=a.get("date", "")) if a else Accord(accord=False)


def _essai_suivi(e: Essai) -> EssaiSuivi:
    return EssaiSuivi(heure=e.heure, langue=e.langue, son=e.son, niveau=e.niveau, texte=e.texte,
                      resultat=e.resultat, fautes=e.fautes, entendu=e.entendu,
                      video=e.video.removeprefix("videos/") or None, sons=e.sons, details=e.details)


def _seance_suivi(s: Seance, avec_essais: bool = True) -> SeanceSuivi:
    r = s.resume()
    return SeanceSuivi(seance=s.fichier, debut=s.debut, fin=s.fin, terminee=s.terminee,
                       fermeeAutomatiquement=s.fermee_automatiquement, notes=s.notes, nbEssais=r["essais"],
                       nbReussis=r["reussis"], taux=round(r["taux"], 3), dureeMinutes=r["duree_min"],
                       essais=[_essai_suivi(e) for e in s.essais] if avec_essais else [])


# ============================================================================ côté enfant
@routeur.post("/patients/{patient}/seances", response_model=SeanceCreee, summary="Commencer une séance")
def commencer(patient: str) -> SeanceCreee:
    """Une séance précédente restée ouverte est clôturée automatiquement."""
    sv = _suivi(patient)
    s = sv.nouvelle_seance()
    sv.sauver(s)
    return SeanceCreee(patient=patient, seance=s.fichier, debut=s.debut)


@routeur.post("/patients/{patient}/seances/{seance}/essais", response_model=ReponseEssai,
              summary="Envoyer un essai : analyse + enregistrement dans le suivi (+ vidéo de la bouche)")
async def envoyer_essai(patient: str, seance: str,
                        audio: UploadFile = File(..., description="voix de l'enfant (wav, webm, ogg ou mp4)"),
                        video: UploadFile | None = File(None, description="vidéo de la bouche (webm), si accord"),
                        langue: str = Form(...), mots: str = Form(..., description='liste JSON, ex. ["chat"]'),
                        son: str = Form("", description="son travaillé (API), ex. « ʃ »"),
                        niveau: str = Form("mot", description="syllabe | mot | phrase"),
                        texte: str = Form("", description="texte affiché (par défaut : les mots)")) -> ReponseEssai:
    langue_valide(langue)
    sv = _suivi(patient)
    s = _seance(sv, seance)
    if s.terminee:
        raise HTTPException(409, "séance terminée : commencez-en une nouvelle")
    contenu = await audio.read()
    if len(contenu) > config.TAILLE_MAX_AUDIO:
        raise HTTPException(413, "audio trop gros")
    liste = moteur.liste_mots(mots)
    numero = len(s.essais) + 1
    reponse, resultat, mots_api = moteur.analyser_audio(contenu, langue, liste, numero)

    # la vidéo de la bouche : seulement avec l'accord écrit du parent
    nom_video, enregistree, raison = "", False, ""
    if video is not None:
        octets = await video.read()
        if not octets:
            raison = "vidéo vide"
        elif len(octets) > config.TAILLE_MAX_VIDEO:
            raison = "vidéo trop grosse : non gardée"
        elif not camera.accord(config.DOSSIER_ENFANTS, patient):
            raison = "pas d'accord du parent pour filmer : vidéo non gardée"
        else:
            nom_video = camera.sauver_video(config.DOSSIER_ENFANTS, patient, s.fichier,
                                            camera.Enregistrement(b"", octets, video.content_type or "video/webm"))
            enregistree = bool(nom_video)

    # l'essai dans le suivi : sons de la phrase et chaque faute à sa place (bilan des lettres)
    sons, det = [], []
    for m, attendu in zip(resultat.mots, mots_api):
        brut = [x for x in attendu["api"] if normaliser(x, langue)]
        if m.statut == "mot_saute":
            det.append({"position": len(sons), "longueur": len(brut), "operation": "saute", "mot": m.mot,
                        "attendu": None, "entendu": None, "type": "mot sauté"})
        else:
            det += details_fautes(m.fautes, len(sons), m.mot)
        sons += brut
    fautes = [f.type_erreur for m in resultat.mots for f in m.fautes] + \
             ["mot sauté" for m in resultat.mots if m.statut == "mot_saute"]
    resultat_essai = "reussi" if not reponse.erreurDetectee else ("faute" if fautes else "doute")
    sv.ajouter_essai(s, Essai(maintenant(), langue, son, niveau, texte or " ".join(liste), resultat_essai, fautes,
                              " · ".join(" ".join(m.entendu) for m in resultat.mots), nom_video, sons, det))
    return ReponseEssai(**reponse.model_dump(), seance=s.fichier, essai=numero,
                        videoEnregistree=enregistree, raisonVideo=raison)


@routeur.post("/patients/{patient}/seances/{seance}/terminer", response_model=ResumeSeance,
              summary="Terminer la séance (bouton « Terminer la séance »)")
def terminer(patient: str, seance: str) -> ResumeSeance:
    sv = _suivi(patient)
    s = _seance(sv, seance)
    r = sv.terminer(s)
    if not s.essais:                                   # une séance vide n'est pas gardée
        (sv.dossier / s.fichier).unlink(missing_ok=True)
    return ResumeSeance(seance=s.fichier, nbEssais=r["essais"], nbReussis=r["reussis"], taux=round(r["taux"], 3),
                        dureeMinutes=r["duree_min"], erreursFrequentes=r["erreurs_frequentes"])


@routeur.get("/patients/{patient}/accord-video", response_model=Accord,
             summary="Le parent a-t-il donné son accord pour filmer la bouche ?")
def lire_accord(patient: str) -> Accord:
    return _accord(patient_valide(patient))


# ============================================================================ côté orthophoniste
@routeur.get("/patients", response_model=list[PatientResume], dependencies=ORTHO, summary="Liste des patients")
def patients() -> list[PatientResume]:
    sortie = []
    if config.DOSSIER_ENFANTS.exists():
        for d in sorted(config.DOSSIER_ENFANTS.glob("*_suivi")):
            nom = d.name.removesuffix("_suivi")
            seances = [s for s in Suivi(config.DOSSIER_ENFANTS, nom).seances() if s.essais]
            sortie.append(PatientResume(patient=nom, nbSeances=len(seances),
                                        derniereVisite=seances[-1].debut if seances else None,
                                        accordVideo=_accord(nom).accord))
    return sortie


@routeur.get("/patients/{patient}/seances", response_model=list[SeanceSuivi], dependencies=ORTHO,
             summary="Toutes les séances du patient, avec leurs essais")
def seances(patient: str, avecEssais: bool = True) -> list[SeanceSuivi]:
    return [_seance_suivi(s, avecEssais) for s in _suivi(patient).seances() if s.essais or not s.terminee]


@routeur.put("/patients/{patient}/seances/{seance}/notes", response_model=SeanceSuivi, dependencies=ORTHO,
             summary="Notes de l'orthophoniste sur une séance")
def notes(patient: str, seance: str, corps: Notes) -> SeanceSuivi:
    sv = _suivi(patient)
    s = _seance(sv, seance)
    s.notes = corps.notes
    sv.sauver(s)
    return _seance_suivi(s)


@routeur.get("/patients/{patient}/bilan", response_model=Bilan, dependencies=ORTHO,
             summary="Progrès, lettres difficiles et fautes les plus fréquentes")
def bilan(patient: str) -> Bilan:
    sv = _suivi(patient)
    toutes = [s for s in sv.seances() if s.essais]
    essais = [e for s in toutes for e in s.essais]
    lettres = [LettreBilan(langue=b["langue"], son=b["son"], lettre=nom_du_son(b["son"], b["langue"]),
                           dite=b["essais"], fausse=b["fautes"], reussite=b["reussite"],
                           aLaPlace=[{"son": x, "lettre": nom_du_son(x, b["langue"]), "fois": n} for x, n in b["a_la_place"]],
                           oubliee=b["oublis"], mots=b["mots"], debut=b["debut"], fin=b["fin"], nbSeances=b["nb_seances"])
               for b in bilan_des_lettres(toutes)]
    fautes = [FauteFrequente(langue=c["langue"], son=c["attendu"], sonDit=c["entendu"], operation=c["operation"] or "",
                             lettre=nom_du_son(c["attendu"], c["langue"]) if c["attendu"] else None,
                             lettreDite=nom_du_son(c["entendu"], c["langue"]) if c["entendu"] else None,
                             typeErreur=c["type"] or "", fois=c["fois"], mots=c["mots"])
              for c in fautes_frequentes(toutes)]
    return Bilan(patient=patient, nbSeances=len(toutes), nbEssais=len(essais),
                 tauxGlobal=round(sum(e.resultat == "reussi" for e in essais) / len(essais), 3) if essais else 0.0,
                 lettresDifficiles=lettres, fautesFrequentes=fautes,
                 progression=[PointProgression(**p) for p in sv.progression()])


@routeur.post("/patients/{patient}/accord-video", response_model=Accord, dependencies=ORTHO,
              summary="Enregistrer l'accord écrit du parent pour filmer la bouche")
def donner_accord(patient: str, corps: DemandeAccord) -> Accord:
    if not corps.accordEcrit:
        raise HTTPException(422, "l'accord écrit du parent ou tuteur est obligatoire")
    camera.donner_accord(config.DOSSIER_ENFANTS, patient_valide(patient), corps.donnePar)
    return _accord(patient)


@routeur.delete("/patients/{patient}/accord-video", response_model=Accord, dependencies=ORTHO,
                summary="Retirer l'accord (les vidéos déjà faites restent jusqu'à leur suppression)")
def retirer_accord(patient: str) -> Accord:
    camera.retirer_accord(config.DOSSIER_ENFANTS, patient_valide(patient))
    return _accord(patient)


@routeur.get("/patients/{patient}/videos/{nom}", dependencies=ORTHO, summary="Revoir la vidéo de la bouche d'un essai",
             responses={200: {"content": {"video/webm": {}}}})
def video(patient: str, nom: str) -> FileResponse:
    chemin = camera.chemin_video(config.DOSSIER_ENFANTS, patient_valide(patient), "videos/" + video_valide(nom))
    if chemin is None:
        raise HTTPException(404, "vidéo introuvable")
    return FileResponse(chemin, media_type="video/mp4" if chemin.suffix == ".mp4" else "video/webm",
                        headers={"Cache-Control": "no-store"})


@routeur.delete("/patients/{patient}/videos", dependencies=ORTHO,
                summary="Supprimer toutes les vidéos de la bouche du patient")
def supprimer_videos(patient: str) -> dict:
    return {"supprimees": camera.supprimer_videos(config.DOSSIER_ENFANTS, patient_valide(patient))}


@routeur.put("/videos-youtube", dependencies=ORTHO, summary="Choisir la vidéo YouTube d'un son (ou d'une erreur précise)")
def choisir_video(corps: ChoixVideo) -> dict:
    if not youtube.enregistrer(corps.langue, corps.son, corps.url, corps.titre, entendu=corps.sonDit):
        raise HTTPException(422, "ce lien n'est pas un lien YouTube")
    return {"enregistre": True}


@routeur.delete("/videos-youtube", dependencies=ORTHO, summary="Revenir à la vidéo proposée par défaut")
def retirer_video(langue: str, son: str, sonDit: str | None = None) -> dict:
    langue_valide(langue)
    youtube.retirer(langue, son, entendu=sonDit)
    return {"retire": True}
