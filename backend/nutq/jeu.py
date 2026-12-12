"""Le jeu : étoiles et coffres.

Règles (simples et jamais punitives) :
  - chaque réponse correcte rapporte 1 étoile ;
  - une erreur ou un résultat incertain ne fait JAMAIS perdre d'étoile ;
  - quand le total d'étoiles atteint un seuil, l'enfant ouvre un coffre.
"""
from __future__ import annotations

import json
from dataclasses import asdict, dataclass, field
from pathlib import Path

# (identifiant, nom affiché, étoiles nécessaires, icône)
COFFRES = [
    ("bois",    "Coffre en bois",    5,  "🪵"),
    ("bronze",  "Coffre de bronze",  15, "🥉"),
    ("argent",  "Coffre d'argent",   30, "🥈"),
    ("or",      "Coffre d'or",       50, "🥇"),
    ("diamant", "Coffre de diamant", 80, "💎"),
]


@dataclass
class EtatJeu:
    prenom: str
    etoiles: int = 0
    coffres: list[str] = field(default_factory=list)   # identifiants des coffres ouverts
    deja_comptes: list[str] = field(default_factory=list)  # empreintes d'enregistrements déjà récompensés

    def gagner(self, n: int, empreinte: str | None = None) -> list[tuple]:
        """Ajoute n étoiles. Retourne les coffres qui viennent de s'ouvrir.
        Si `empreinte` est donnée, un même enregistrement ne rapporte qu'une fois."""
        if n <= 0:
            return []
        if empreinte is not None:
            if empreinte in self.deja_comptes:
                return []
            self.deja_comptes.append(empreinte)
            self.deja_comptes = self.deja_comptes[-200:]
        self.etoiles += n
        nouveaux = []
        for cid, nom, seuil, icone in COFFRES:
            if self.etoiles >= seuil and cid not in self.coffres:
                self.coffres.append(cid)
                nouveaux.append((cid, nom, seuil, icone))
        return nouveaux

    def prochain_coffre(self) -> tuple | None:
        for c in COFFRES:
            if c[0] not in self.coffres:
                return c
        return None

    def progression(self) -> float:
        """Avancement (0 à 1) vers le prochain coffre."""
        suivant = self.prochain_coffre()
        if suivant is None:
            return 1.0
        precedents = [c[2] for c in COFFRES if c[0] in self.coffres]
        depart = max(precedents) if precedents else 0
        return min(1.0, (self.etoiles - depart) / (suivant[2] - depart))

    def sauver(self, chemin: str | Path) -> None:
        Path(chemin).write_text(json.dumps(asdict(self), ensure_ascii=False, indent=2), encoding="utf-8")

    @classmethod
    def charger(cls, chemin: str | Path, prenom: str) -> "EtatJeu":
        p = Path(chemin)
        if p.exists():
            return cls(**json.loads(p.read_text(encoding="utf-8")))
        return cls(prenom)
