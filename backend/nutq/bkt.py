"""Modèle de l'enfant : Bayesian Knowledge Tracing (BKT).

Deux niveaux de compétences :
  - « art:<son>:<niveau> »      articulation, COMMUNE aux deux langues
  - « lec:<langue>:<son> »      lecture, propre à chaque langue
Niveaux de l'escalier : ecoute -> son -> syllabe -> mot -> phrase
"""
from __future__ import annotations

import json
from dataclasses import asdict, dataclass, field
from pathlib import Path

NIVEAUX = ["ecoute", "son", "syllabe", "mot", "phrase"]
SEUIL_MAITRISE = 0.85
SEUIL_FACILE = 0.4


@dataclass
class ParamsBKT:
    p_init: float = 0.2    # P(L0) : sait déjà au départ
    p_learn: float = 0.15  # T : apprend à chaque essai
    p_slip: float = 0.1    # S : se trompe alors qu'il sait
    p_guess: float = 0.2   # G : réussit sans savoir


def mise_a_jour(p_l: float, correct: bool, prm: ParamsBKT) -> float:
    if correct:
        num = p_l * (1 - prm.p_slip)
        den = num + (1 - p_l) * prm.p_guess
    else:
        num = p_l * prm.p_slip
        den = num + (1 - p_l) * (1 - prm.p_guess)
    posterieur = num / den if den > 0 else p_l
    return posterieur + (1 - posterieur) * prm.p_learn


@dataclass
class ModeleEnfant:
    prenom: str
    maitrise: dict[str, float] = field(default_factory=dict)
    historique: list[dict] = field(default_factory=list)
    params: ParamsBKT = field(default_factory=ParamsBKT)

    def p(self, competence: str) -> float:
        return self.maitrise.get(competence, self.params.p_init)

    def observer(self, competence: str, correct: bool) -> float:
        nouveau = mise_a_jour(self.p(competence), correct, self.params)
        self.maitrise[competence] = nouveau
        self.historique.append({"competence": competence, "correct": correct, "p": round(nouveau, 3)})
        return nouveau

    def niveau_actuel(self, son: str) -> str:
        """Premier niveau de l'escalier pas encore maîtrisé pour ce son."""
        for niveau in NIVEAUX:
            if self.p(f"art:{son}:{niveau}") < SEUIL_MAITRISE:
                return niveau
        return "maitrise"

    def sons_a_travailler(self, sons: list[str]) -> list[str]:
        """Sons triés du moins maîtrisé au plus maîtrisé (hors sons acquis)."""
        def score(son: str) -> float:
            return sum(self.p(f"art:{son}:{n}") for n in NIVEAUX) / len(NIVEAUX)
        return sorted([s for s in sons if self.niveau_actuel(s) != "maitrise"], key=score)

    def sauver(self, chemin: str | Path) -> None:
        Path(chemin).write_text(json.dumps(asdict(self), ensure_ascii=False, indent=2), encoding="utf-8")

    @classmethod
    def charger(cls, chemin: str | Path) -> "ModeleEnfant":
        d = json.loads(Path(chemin).read_text(encoding="utf-8"))
        d["params"] = ParamsBKT(**d.get("params", {}))
        return cls(**d)
