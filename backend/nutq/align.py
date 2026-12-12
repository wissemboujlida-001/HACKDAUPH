"""Alignement de deux suites de sons (attendue / entendue).

Algorithme de Needleman-Wunsch : on cherche l'alignement de coût minimal,
où une substitution coûte selon la distance articulatoire entre les deux sons,
un oubli coûte COUT_INDEL et un ajout COUT_AJOUT.
"""
from __future__ import annotations

from dataclasses import dataclass

from .phonetics import cout_substitution

COUT_INDEL = 0.7
COUT_AJOUT = 0.69      # à égalité, « son ajouté puis son juste » est préféré à « son oublié » (tamar / tamr)
MAX_RECUL = 2


@dataclass
class Paire:
    attendu: str | None   # None = son ajouté par l'enfant
    entendu: str | None   # None = son oublié par l'enfant
    i_attendu: int | None = None
    i_entendu: int | None = None
    hors_mot: bool = False

    @property
    def operation(self) -> str:
        if self.hors_mot:
            return "hors_mot"
        if self.attendu is None:
            return "ajout"
        if self.entendu is None:
            return "oubli"
        return "correct" if self.attendu == self.entendu else "substitution"


def aligner(attendu: list[str], entendu: list[str], semi_global: bool = False) -> list[Paire]:
    """semi_global=True : les sons entendus AVANT et APRÈS le mot attendu (bruit,
    autres voix, « euh ») sont ignorés gratuitement ; on cherche où le mot se trouve."""
    n, m = len(attendu), len(entendu)
    cout = [[0.0] * (m + 1) for _ in range(n + 1)]
    trace = [[""] * (m + 1) for _ in range(n + 1)]
    for i in range(1, n + 1):
        cout[i][0] = i * COUT_INDEL
        trace[i][0] = "haut"
    for j in range(1, m + 1):
        cout[0][j] = 0.0 if semi_global else j * COUT_AJOUT
        trace[0][j] = "gauche"
    for i in range(1, n + 1):
        for j in range(1, m + 1):
            options = [
                (cout[i - 1][j - 1] + cout_substitution(attendu[i - 1], entendu[j - 1]), "diag"),
                (cout[i - 1][j] + COUT_INDEL, "haut"),      # son attendu oublié
                (cout[i][j - 1] + COUT_AJOUT, "gauche"),    # son ajouté
            ]
            cout[i][j], trace[i][j] = min(options, key=lambda o: o[0])

    paires: list[Paire] = []
    i, j = n, m
    fin_libre: list[Paire] = []
    if semi_global and n > 0 and m > 0:
        # on termine là où l'alignement du mot complet est le moins coûteux
        j = min(range(m + 1), key=lambda k: cout[n][k])
        fin_libre = [Paire(None, entendu[k], None, k) for k in range(j, m)]
    while i > 0 or j > 0:
        direction = trace[i][j]
        if direction == "diag":
            paires.append(Paire(attendu[i - 1], entendu[j - 1], i - 1, j - 1))
            i, j = i - 1, j - 1
        elif direction == "haut":
            paires.append(Paire(attendu[i - 1], None, i - 1, None))
            i -= 1
        else:
            paires.append(Paire(None, entendu[j - 1], None, j - 1))
            j -= 1
    paires.reverse()
    if semi_global:
        # les sons hors du mot sont marqués « hors_mot » (pas des erreurs de l'enfant)
        for p in paires:              # sons entendus AVANT le début du mot
            if p.attendu is not None:
                break
            p.hors_mot = True
        for p in fin_libre:
            p.hors_mot = True
        return _recoller_fin(_recoller_debut(paires), fin_libre)
    return paires


def _recoller_debut(paires: list[Paire]) -> list[Paire]:
    """« choix » pour « chat » (ʃ w a / ʃ a) : ignorer le « ʃ » puis remplacer ʃ par w coûte
    moins cher que d'ajouter un w. Si le premier son attendu a été bien dit juste avant
    (MAX_RECUL sons au plus), on le garde et les sons entre les deux sont des ajouts."""
    k = next((i for i, p in enumerate(paires) if p.attendu is not None), None)
    if k is None or paires[k].operation == "correct":
        return paires
    premier = paires[k]
    for recul in range(1, min(MAX_RECUL, k) + 1):
        if paires[k - recul].entendu == premier.attendu:
            bon = Paire(premier.attendu, premier.attendu, premier.i_attendu, paires[k - recul].i_entendu)
            ajouts = [Paire(None, p.entendu, None, p.i_entendu)
                      for p in paires[k - recul + 1:k + 1] if p.entendu is not None]
            return paires[:k - recul] + [bon] + ajouts + paires[k + 1:]
    return paires


def _recoller_fin(paires: list[Paire], apres: list[Paire]) -> list[Paire]:
    """Même chose à la fin : « kaldb » pour « kalb », c'est un « d » ajouté, pas un « b » remplacé."""
    if not paires or paires[-1].attendu is None or paires[-1].operation == "correct":
        return paires + apres
    dernier = paires[-1]
    for k, p in enumerate(apres[:MAX_RECUL]):
        if p.entendu == dernier.attendu:
            ajouts = [Paire(None, q.entendu, None, q.i_entendu)
                      for q in [dernier] + apres[:k] if q.entendu is not None]
            bon = Paire(dernier.attendu, p.entendu, dernier.i_attendu, p.i_entendu)
            return paires[:-1] + ajouts + [bon] + apres[k + 1:]
    return paires + apres
