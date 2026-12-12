"""Routes sans mémoire pour un serveur qui garde lui-même les données (le Spring Boot du frontend) :
- /propositions : mots, syllabes ou phrases à proposer à l'orthophoniste pour un son ;
- /bilan : lettres difficiles et fautes fréquentes, calculées à partir des essais que le serveur a gardés."""
from __future__ import annotations

from fastapi import APIRouter, HTTPException, Query

from nutq.bouche import nom_du_son
from nutq.lexique import charger
from nutq.suivi import Essai, Seance, bilan_des_lettres, fautes_frequentes

from ..modeles import BilanLettres, DemandeBilan, FauteFrequente, LettreBilan
from ..securite import langue_valide

routeur = APIRouter(tags=["Orthophonie (sans mémoire)"])


def trouver_son(langue: str, saisie: str) -> str | None:
    """Le son tapé par l'orthophoniste : « ch », « ʃ », « ش », « /ʃ/ »... -> clé du lexique (« ʃ »)."""
    texte = saisie.strip().strip("/").strip().lower()
    for son, infos in charger(langue)["sons"].items():
        if texte in {son.lower(), str(infos.get("nom", "")).lower(), nom_du_son(son, langue).lower()}:
            return son
    return None


@routeur.get("/propositions", response_model=list[str],
             summary="Mots, syllabes ou phrases à proposer à l'orthophoniste pour un son")
def propositions(langue: str, son: str = Query(..., description="« ch », « ʃ », « ش »..."),
                 type: str = Query("mots", pattern="^(mots|syllabes|phrases)$"), limite: int = Query(12, ge=1, le=50)
                 ) -> list[str]:
    """Liste vide si le son n'est pas dans le lexique (l'orthophoniste écrit alors ses propres mots)."""
    langue_valide(langue)
    cle = trouver_son(langue, son)
    if cle is None:
        return []
    infos = charger(langue)["sons"][cle]
    if type == "phrases":
        return [p["texte"] for p in infos["phrases"]][:limite]
    return [m["mot"] for m in infos.get(type, [])][:limite]


@routeur.post("/bilan", response_model=BilanLettres,
              summary="Lettres difficiles et fautes fréquentes à partir des essais gardés par le serveur")
def bilan(demande: DemandeBilan) -> BilanLettres:
    """Envoyer, pour chaque essai gardé, le champ `details` reçu de /analyser (+ langue et séance).
    Rien n'est gardé ici : le calcul est fait puis oublié."""
    if len(demande.essais) > 5000:
        raise HTTPException(413, "trop d'essais : envoyer au plus 5000 essais")
    par_seance: dict[str, Seance] = {}
    for e in demande.essais:
        sons, det = [], []
        for m in e.details:
            if m.motSaute:
                det.append({"position": len(sons), "longueur": len(m.sonsAttendus), "operation": "saute",
                            "mot": m.mot, "attendu": None, "entendu": None, "type": "mot sauté"})
            else:
                det += [{"position": len(sons) + f.position if f.position >= 0 else len(sons) - 1,
                         "attendu": f.son, "entendu": f.sonDit, "operation": f.operation, "type": f.typeErreur,
                         "mot": m.mot} for f in m.fautes]
            sons += m.sonsAttendus
        resultat = "reussi" if all(m.statut == "ok" for m in e.details) else "faute"
        s = par_seance.setdefault(e.seance, Seance(patient="", debut=e.seance))
        s.essais.append(Essai(e.seance, e.langue, "", "mot", " ".join(m.mot for m in e.details), resultat,
                              sons=sons, details=det))
    seances = [par_seance[k] for k in sorted(par_seance)]
    lettres = [LettreBilan(langue=b["langue"], son=b["son"], lettre=nom_du_son(b["son"], b["langue"]),
                           dite=b["essais"], fausse=b["fautes"], reussite=b["reussite"],
                           aLaPlace=[{"son": x, "lettre": nom_du_son(x, b["langue"]), "fois": n} for x, n in b["a_la_place"]],
                           oubliee=b["oublis"], mots=b["mots"], debut=b["debut"], fin=b["fin"], nbSeances=b["nb_seances"])
               for b in bilan_des_lettres(seances)]
    fautes = [FauteFrequente(langue=c["langue"], son=c["attendu"], sonDit=c["entendu"], operation=c["operation"] or "",
                             lettre=nom_du_son(c["attendu"], c["langue"]) if c["attendu"] else None,
                             lettreDite=nom_du_son(c["entendu"], c["langue"]) if c["entendu"] else None,
                             typeErreur=c["type"] or "", fois=c["fois"], mots=c["mots"])
              for c in fautes_frequentes(seances)]
    return BilanLettres(nbSeances=len(seances), nbEssais=len(demande.essais), lettresDifficiles=lettres,
                        fautesFrequentes=fautes)
