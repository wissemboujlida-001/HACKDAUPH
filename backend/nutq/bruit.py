"""Réduction de bruit DOUCE : on baisse le bruit de fond, on ne refabrique pas la voix.

  1. L'enregistrement est coupé en tranches de 32 ms, et chaque tranche en fréquences.
  2. Avant et après le mot, personne ne parle : ces tranches donnent le « portrait » du bruit.
  3. Là où il n'y a que ce bruit, on baisse le volume, de 8 dB au plus. Là où la voix est
     plus forte que le bruit, on n'y touche pas (filtre de Wiener).

Aucun son n'est ajouté ni remplacé et la durée ne change pas : un mot mal dit reste mal dit.
Un filtre plus fort semble plus propre à l'oreille, mais il abîme les « f », « s », « ch » :
mesuré sur des voix de test, le modèle reconnaît alors moins bien les sons.
"""
from __future__ import annotations

import numpy as np

GAIN_MIN = 0.4          # le bruit baisse de 8 dB au plus : c'est ce qui protège la voix
MARGE_BRUIT = 1.5       # on compte le bruit un peu plus fort que son portrait moyen
LISSAGE = 0.9           # le gain change doucement d'une tranche à l'autre (pas de « glouglou »)
ECART_PAROLE = 25.0     # dB : une tranche à moins de 25 dB du moment le plus fort est de la parole


def reduire_bruit(signal: np.ndarray, sr: int) -> np.ndarray:
    """Même signal, avec un bruit de fond plus faible. Marche à 16 kHz comme à 48 kHz."""
    import librosa

    pas = int(0.008 * sr)
    taille = 4 * pas
    if len(signal) < 2 * taille or not np.any(signal):
        return signal
    spectre = librosa.stft(signal, n_fft=taille, hop_length=pas)
    puissance = np.abs(spectre) ** 2
    rapport = puissance / (_portrait_du_bruit(puissance) * MARGE_BRUIT)
    # Passage dans les deux sens : le début ET la fin de chaque son sont protégés
    gain = np.maximum(_gain(rapport), _gain(rapport[:, ::-1])[:, ::-1])
    propre = librosa.istft(spectre * np.maximum(gain, GAIN_MIN), n_fft=taille, hop_length=pas, length=len(signal))
    return propre.astype(np.float32)


def _portrait_du_bruit(puissance: np.ndarray) -> np.ndarray:
    """Puissance moyenne du bruit dans chaque fréquence, mesurée quand personne ne parle."""
    total = puissance.sum(axis=0)
    niveau = 10 * np.log10(total + 1e-12)
    parole = np.flatnonzero(niveau > niveau.max() - ECART_PAROLE)
    vivantes = total > total.max() * 1e-9                      # ignore les blancs numériques (zéros)
    calmes = vivantes.copy()
    calmes[max(0, parole[0] - 6):parole[-1] + 7] = False       # 50 ms de marge autour de la parole
    if calmes.sum() < 20:                                      # pas de silence : tranches les plus calmes
        calmes = vivantes & (niveau <= np.percentile(niveau[vivantes], 20))
    bruit = puissance[:, calmes].mean(axis=1) + 1e-12
    # Courbe lissée sur les fréquences voisines
    bords = np.pad(np.log(bruit), 2, mode="edge")
    return np.exp(np.convolve(bords, np.ones(5) / 5, mode="valid"))[:, None]


def _gain(rapport: np.ndarray) -> np.ndarray:
    """Filtre de Wiener : proche de 1 quand la voix domine, proche de 0 quand il n'y a que du bruit."""
    gain = np.empty_like(rapport)
    voix = np.zeros(rapport.shape[0])
    for t in range(rapport.shape[1]):
        estime = LISSAGE * voix + (1 - LISSAGE) * np.maximum(rapport[:, t] - 1, 0)
        gain[:, t] = estime / (1 + estime)
        voix = gain[:, t] ** 2 * rapport[:, t]
    return gain
