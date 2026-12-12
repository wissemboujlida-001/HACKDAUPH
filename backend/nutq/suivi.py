"""Suivi des patients : une séance = une visite.

- Chaque essai est enregistré AU FUR ET À MESURE (rien n'est perdu si le navigateur est fermé).
- « Terminer la séance » clôt la visite et calcule son résumé.
- Une séance restée ouverte (navigateur fermé sans cliquer) est clôturée automatiquement
  au début de la séance suivante.
- L'orthophoniste relit toutes les séances d'un patient et y ajoute ses notes.

Fichiers : data/enfants/<prenom>_suivi/seance_AAAAMMJJ_HHMMSS.json (sur l'ordinateur uniquement).
"""
from __future__ import annotations

import json
from collections import Counter, defaultdict
from dataclasses import asdict, dataclass, field
from datetime import datetime
from pathlib import Path

FORMAT = "%Y-%m-%dT%H:%M:%S"


def maintenant() -> str:
    return datetime.now().strftime(FORMAT)


@dataclass
class Essai:
    heure: str
    langue: str
    son: str
    niveau: str            # syllabe | mot | phrase
    texte: str
    resultat: str          # reussi | faute | doute
    fautes: list[str] = field(default_factory=list)   # types d'erreur (ex. « ch → s »)
    entendu: str = ""
    video: str = ""        # vidéo de la bouche (« videos/... »), si l'essai a été filmé avec l'accord du parent
    # Pour savoir AVEC QUELLES LETTRES l'enfant a du mal : les sons attendus du mot (ou de la phrase),
    # et chaque faute avec sa place : {"position", "attendu", "entendu", "operation", "type", "mot"}
    sons: list[str] = field(default_factory=list)
    details: list[dict] = field(default_factory=list)


@dataclass
class Seance:
    patient: str
    debut: str
    fin: str = ""
    terminee: bool = False
    fermee_automatiquement: bool = False
    essais: list[Essai] = field(default_factory=list)
    notes: str = ""        # notes de l'orthophoniste
    fichier: str = ""      # nom du fichier (rempli à l'enregistrement)

    # ---------------------------------------------------------------- calculs
    def resume(self) -> dict:
        n = len(self.essais)
        reussis = sum(e.resultat == "reussi" for e in self.essais)
        par_son: dict[str, list[int]] = defaultdict(lambda: [0, 0])
        for e in self.essais:
            cle = f"{e.langue}:{e.son}"
            par_son[cle][1] += 1
            par_son[cle][0] += e.resultat == "reussi"
        erreurs = Counter(f for e in self.essais for f in e.fautes)
        return {
            "essais": n,
            "reussis": reussis,
            "taux": reussis / n if n else 0.0,
            "duree_min": self.duree_minutes(),
            "par_son": {k: {"reussis": r, "essais": t, "taux": r / t} for k, (r, t) in par_son.items()},
            "erreurs_frequentes": erreurs.most_common(5),
        }

    def duree_minutes(self) -> int:
        fin = self.fin or (self.essais[-1].heure if self.essais else self.debut)
        try:
            d = datetime.strptime(fin, FORMAT) - datetime.strptime(self.debut, FORMAT)
            return max(0, round(d.total_seconds() / 60))
        except ValueError:
            return 0

    # ---------------------------------------------------------------- fichiers
    @staticmethod
    def depuis_dict(d: dict) -> "Seance":
        d = dict(d)
        d["essais"] = [Essai(**e) for e in d.get("essais", [])]
        return Seance(**d)


def details_fautes(fautes, decalage: int = 0, mot: str = "") -> list[dict]:
    """Les fautes d'un mot (objets Erreur), en dictionnaires à ranger dans l'essai.
    `decalage` : place du premier son du mot dans la phrase."""
    return [{"position": (f.position + decalage) if f.position >= 0 else (decalage - 1 if decalage else -1),
             "attendu": f.attendu, "entendu": f.entendu, "operation": f.operation, "type": f.type_erreur,
             "mot": mot} for f in fautes]


def bilan_des_lettres(seances: list["Seance"], minimum: int = 1) -> list[dict]:
    """Pour l'orthophoniste : chaque lettre (son) travaillée, combien de fois elle a été dite, combien de fois
    elle était fausse, ce que l'enfant dit à la place, et l'évolution entre la première et la dernière séance.
    Seuls les essais enregistrés avec le détail des sons comptent (les anciens n'avaient que le type d'erreur)."""
    par_lettre: dict[tuple, dict] = {}
    for numero, s in enumerate([s for s in seances if s.essais], start=1):
        for e in s.essais:
            if not e.sons:
                continue
            fausses, ignores = {}, set()
            for d in e.details:
                pos = d.get("position", -1)
                if d.get("operation") == "saute":           # mot sauté en lisant : ses lettres ne comptent pas
                    ignores.update(range(pos, pos + d.get("longueur", 1)))
                elif d.get("operation") != "ajout" and 0 <= pos < len(e.sons):
                    fausses[pos] = d
            for pos, son in enumerate(e.sons):
                if pos in ignores:
                    continue
                b = par_lettre.setdefault((e.langue, son), {
                    "langue": e.langue, "son": son, "essais": 0, "fautes": 0, "a_la_place": Counter(),
                    "oublis": 0, "mots": Counter(), "par_seance": defaultdict(lambda: [0, 0])})
                b["essais"] += 1
                b["par_seance"][numero][1] += 1
                if pos in fausses:
                    d = fausses[pos]
                    b["fautes"] += 1
                    b["par_seance"][numero][0] += 1
                    if d.get("operation") == "oubli" or not d.get("entendu"):
                        b["oublis"] += 1
                    else:
                        b["a_la_place"][d["entendu"]] += 1
                    b["mots"][d.get("mot") or e.texte] += 1
    lignes = []
    for b in par_lettre.values():
        if b["essais"] < minimum:
            continue
        seances_vues = sorted(n for n, (_, t) in b["par_seance"].items() if t)
        taux = lambda n: round(100 * (1 - b["par_seance"][n][0] / b["par_seance"][n][1]))
        lignes.append({
            "langue": b["langue"], "son": b["son"], "essais": b["essais"], "fautes": b["fautes"],
            "reussite": round(100 * (1 - b["fautes"] / b["essais"])),
            "a_la_place": b["a_la_place"].most_common(), "oublis": b["oublis"],
            "mots": [m for m, _ in b["mots"].most_common(4)],
            "debut": taux(seances_vues[0]), "fin": taux(seances_vues[-1]), "nb_seances": len(seances_vues),
        })
    return sorted(lignes, key=lambda l: (-l["fautes"], l["reussite"], -l["essais"]))


def fautes_frequentes(seances: list["Seance"]) -> list[dict]:
    """Les confusions les plus fréquentes : « ch » dit « s » 7 fois (mots : chat, chapeau...)."""
    compte: dict[tuple, dict] = {}
    for s in seances:
        for e in s.essais:
            for d in e.details:
                if d.get("operation") == "saute":
                    continue
                cle = (e.langue, d.get("attendu"), d.get("entendu"), d.get("operation"))
                c = compte.setdefault(cle, {"langue": e.langue, "attendu": d.get("attendu"), "entendu": d.get("entendu"),
                                            "operation": d.get("operation"), "type": d.get("type", ""), "fois": 0,
                                            "mots": Counter()})
                c["fois"] += 1
                c["mots"][d.get("mot") or e.texte] += 1
    return sorted(({**c, "mots": [m for m, _ in c["mots"].most_common(4)]} for c in compte.values()),
                  key=lambda c: -c["fois"])


_PONCTUATION = ".,;:!?؟،«»\"'()[]"


def _mot_propre(mot: str) -> str:
    return mot.strip(_PONCTUATION + " ").strip()


def bilan_des_mots(seances: list["Seance"]) -> list[dict]:
    """Pour l'orthophoniste : chaque mot dit, combien de fois il a été raté, quelles fautes l'enfant y fait
    (« ch » dit « s »), combien de fois il a été sauté en lisant, et l'évolution première -> dernière séance."""
    par_mot: dict[tuple, dict] = {}
    for numero, s in enumerate([s for s in seances if s.essais], start=1):
        for e in s.essais:
            mots = [m for m in (_mot_propre(x) for x in e.texte.split()) if m]
            rates: dict[str, list[dict]] = defaultdict(list)
            sautes = set()
            for d in e.details:
                m = _mot_propre(d.get("mot") or "")
                if d.get("operation") == "saute":
                    sautes.add(m)
                elif m:
                    rates[m].append(d)
            for m in dict.fromkeys(mots):                       # chaque mot une fois par essai
                b = par_mot.setdefault((e.langue, m), {"langue": e.langue, "mot": m, "dit": 0, "rate": 0, "saute": 0,
                                                       "confusions": Counter(), "par_seance": defaultdict(lambda: [0, 0])})
                b["dit"] += 1
                b["par_seance"][numero][1] += 1
                if m in sautes:
                    b["saute"] += 1
                if rates.get(m) or m in sautes:
                    b["rate"] += 1
                    b["par_seance"][numero][0] += 1
                for d in rates.get(m, []):
                    b["confusions"][(d.get("attendu"), d.get("entendu"), d.get("operation"))] += 1
    lignes = []
    for b in par_mot.values():
        vues = sorted(n for n, (_, t) in b["par_seance"].items() if t)
        taux = lambda n: round(100 * (1 - b["par_seance"][n][0] / b["par_seance"][n][1]))
        lignes.append({"langue": b["langue"], "mot": b["mot"], "dit": b["dit"], "rate": b["rate"], "saute": b["saute"],
                       "reussite": round(100 * (1 - b["rate"] / b["dit"])),
                       "confusions": [{"attendu": a, "entendu": e, "operation": o, "fois": n}
                                      for (a, e, o), n in b["confusions"].most_common()],
                       "debut": taux(vues[0]), "fin": taux(vues[-1]), "nb_seances": len(vues)})
    return sorted(lignes, key=lambda l: (-l["rate"], l["reussite"], -l["dit"]))


class Suivi:
    """Toutes les séances d'un patient."""

    def __init__(self, dossier_enfants: str | Path, patient: str):
        self.patient = patient
        self.dossier = Path(dossier_enfants) / f"{patient}_suivi"

    # ---------------------------------------------------------------- lecture
    def seances(self) -> list[Seance]:
        if not self.dossier.exists():
            return []
        sortie = []
        for f in sorted(self.dossier.glob("seance_*.json")):
            try:
                s = Seance.depuis_dict(json.loads(f.read_text(encoding="utf-8")))
                s.fichier = f.name
                sortie.append(s)
            except (ValueError, TypeError):
                continue          # fichier abîmé : on l'ignore sans bloquer l'application
        return sortie

    def derniere_terminee(self) -> Seance | None:
        finies = [s for s in self.seances() if s.terminee and s.essais]
        return finies[-1] if finies else None

    # ---------------------------------------------------------------- écriture
    def sauver(self, s: Seance) -> None:
        self.dossier.mkdir(parents=True, exist_ok=True)
        if not s.fichier:
            base = "seance_" + s.debut.replace("-", "").replace(":", "").replace("T", "_")
            nom, k = f"{base}.json", 1
            while (self.dossier / nom).exists():
                k += 1
                nom = f"{base}_{k}.json"
            s.fichier = nom
        donnees = asdict(s)
        donnees["fichier"] = s.fichier
        temporaire = self.dossier / (s.fichier + ".tmp")
        temporaire.write_text(json.dumps(donnees, ensure_ascii=False, indent=1), encoding="utf-8")
        temporaire.replace(self.dossier / s.fichier)       # écriture sûre : jamais de fichier à moitié écrit

    def nouvelle_seance(self) -> Seance:
        """Commence une visite. Une visite précédente restée ouverte est clôturée."""
        for ancienne in self.seances():
            if not ancienne.terminee:
                ancienne.terminee = True
                ancienne.fermee_automatiquement = True
                ancienne.fin = ancienne.essais[-1].heure if ancienne.essais else ancienne.debut
                self.sauver(ancienne)
        return Seance(patient=self.patient, debut=maintenant())

    def ajouter_essai(self, s: Seance, essai: Essai) -> None:
        s.essais.append(essai)
        self.sauver(s)                                     # sauvegarde immédiate

    def terminer(self, s: Seance) -> dict:
        s.terminee = True
        s.fin = maintenant()
        if s.essais:                                       # une séance vide n'est pas gardée
            self.sauver(s)
        return s.resume()

    def modifier_notes(self, fichier: str, notes: str) -> None:
        for s in self.seances():
            if s.fichier == fichier:
                s.notes = notes
                self.sauver(s)
                return

    # ---------------------------------------------------------------- progression
    def progression(self) -> list[dict]:
        """Une ligne par séance terminée et par son : pour la courbe de l'orthophoniste."""
        lignes = []
        numero = 0
        for s in self.seances():
            if not s.essais:
                continue
            numero += 1
            etiquette = f"S{numero:02d} · {s.debut[8:10]}/{s.debut[5:7]} {s.debut[11:16]}"
            for cle, v in s.resume()["par_son"].items():
                lignes.append({"seance": etiquette, "son": cle,
                               "taux": round(100 * v["taux"]), "essais": v["essais"]})
        return lignes
