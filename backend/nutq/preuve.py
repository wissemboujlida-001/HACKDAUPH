"""La preuve d'une faute : le modèle préfère-t-il VRAIMENT la version fausse ?

Toutes les 20 ms, le modèle donne la probabilité de chaque son. Si on entend « chateau » pour
« chapeau », on compare deux versions sur le même enregistrement :

    A = ch a t eau   (ce qui a été entendu)        B = ch a p eau   (la même chose, corrigée)

preuve = logarithme de  P(enregistrement | A) / P(enregistrement | B)

0 : les deux se valent ; 2 : A est 7 fois plus probable ; 3 : 20 fois ; 5 : 150 fois.
Mesuré sur 750 mots de test, c'est plus fiable que la seule certitude du son entendu.
"""
from __future__ import annotations

import math

import numpy as np

from .phonetics import DIPHTONGUES, TILDE, normaliser

SILENCE = 0      # première colonne : aucun son
NEZ = "~"        # voyelle nasale = la voyelle puis ce signe : « an » s'écrit a ~


class Ecoute(list):
    """Les sons entendus (liste de SonEntendu) avec les probabilités du modèle, trame par trame."""

    def __init__(self, sons, probas: np.ndarray, id_vers_son: dict, id_blanc: int, speciaux: set, duree_trame: float):
        super().__init__(sons)
        self.probas, self.id_vers_son = probas, id_vers_son
        self.id_blanc, self.speciaux, self.duree_trame = id_blanc, speciaux, duree_trame
        self._par_langue: dict[str, tuple[dict, np.ndarray]] = {}

    def _regrouper(self, langue: str) -> tuple[dict, np.ndarray]:
        """Additionne les symboles qui comptent comme le même son (r, ʀ, ʁ...) ; résultat en logarithmes."""
        if langue not in self._par_langue:
            colonne: dict[str, int] = {}
            liens = []
            for i, symbole in self.id_vers_son.items():
                if i >= self.probas.shape[1]:
                    continue
                if i == self.id_blanc or symbole in self.speciaux:
                    liens.append((i, SILENCE))
                    continue
                for morceau in DIPHTONGUES.get(symbole, symbole).split():
                    son = NEZ if symbole == TILDE and langue == "fr" else normaliser(morceau, langue)
                    if son:
                        liens.append((i, colonne.setdefault(son, len(colonne) + 1)))
            passage = np.zeros((self.probas.shape[1], len(colonne) + 1))
            for i, c in liens:
                passage[i, c] = 1
            self._par_langue[langue] = colonne, np.log(np.maximum(self.probas @ passage, 1e-7))
        return self._par_langue[langue]

    def preuve(self, entendu: list[str], corrige: list[str], debut: float, fin: float, langue: str) -> float:
        """Combien la version entendue est plus probable que la version corrigée, entre `debut` et `fin` (s)."""
        colonne, logs = self._regrouper(langue)
        a = max(0, int(round(debut / self.duree_trame)))
        b = max(a + 2, int(round(fin / self.duree_trame)) + 1)
        zone = logs[a:b]
        if any(s not in colonne for s in corrige):     # son inconnu du modèle : impossible de comparer
            return 0.0
        return _log_proba(zone, [colonne[s] for s in entendu]) - _log_proba(zone, [colonne[s] for s in corrige])


    def sons_connus(self, langue: str) -> set[str]:
        """Les sons que le modèle sait reconnaître (déjà ramenés à leur forme de comparaison)."""
        return set(self._regrouper(langue)[0])

    def comparer(self, versions: dict, debut: float, fin: float, langue: str) -> dict:
        """log P(enregistrement | version) pour chaque version du mot, entre `debut` et `fin` (s).
        Sert à savoir ce que l'enfant a dit À LA PLACE d'un son que le décodage n'a pas écrit."""
        colonne, logs = self._regrouper(langue)
        a = max(0, int(round(debut / self.duree_trame)))
        b = max(a + 2, int(round(fin / self.duree_trame)) + 1)
        zone = logs[a:b]
        return {nom: _log_proba(zone, [colonne[x] for x in suite])
                for nom, suite in versions.items() if all(x in colonne for x in suite)}


def preuve_simple(proba: float) -> float:
    """Sans audio (tests avec des sons simulés) : estimation à partir de la certitude du son."""
    proba = min(max(proba, 0.01), 0.99)
    return math.log(proba / (1 - proba)) + 2.5


def _log_proba(logs: np.ndarray, suite: list[int]) -> float:
    """log P(suite) : somme sur toutes les façons de placer les sons dans le temps (algorithme CTC)."""
    if len(logs) == 0:
        return 0.0
    if not suite:
        return float(logs[:, SILENCE].sum())
    etats = [SILENCE]
    for s in suite:
        etats += [s, SILENCE]                          # un silence est possible entre deux sons
    etats = np.array(etats)
    saut = np.zeros(len(etats), bool)                  # passer d'un son au suivant sans silence,
    saut[2:] = (etats[2:] != SILENCE) & (etats[2:] != etats[:-2])     # sauf entre deux sons identiques
    score = np.full(len(etats), -np.inf)
    score[:2] = logs[0, etats[:2]]
    for t in range(1, len(logs)):
        avance = np.logaddexp(score, np.r_[-np.inf, score[:-1]])
        deux = np.logaddexp(avance, np.r_[-np.inf, -np.inf, score[:-2]])
        score = np.where(saut, deux, avance) + logs[t, etats]
    return float(np.logaddexp(score[-1], score[-2]))
