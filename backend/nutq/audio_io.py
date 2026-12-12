"""Conversion d'un audio compressé (webm, mp4, ogg) vers un WAV exploitable par nutq.recognizer.

Le client (serveur Spring Boot, micro du navigateur) envoie du webm/ogg (Opus) ou du mp4 (AAC),
jamais du WAV. On décode avec PyAV (ffmpeg embarqué dans le paquet, aucune installation système
requise) puis on réécrit en WAV mono, le format que lisent déjà nutq.recognizer.lire_audio / nettoyer.
"""
from __future__ import annotations

import io

import numpy as np

SR_SORTIE = 48000   # qualité micro attendue par nutq.recognizer.nettoyer


class AudioIllisible(Exception):
    """L'audio n'a pas pu être décodé, ou ne contient aucun échantillon exploitable."""


def _rechantillonner(resampler, trame) -> list:
    """Compatible avec les deux conventions de PyAV (liste de trames, ou une seule, ou None)."""
    sortie = resampler.resample(trame)
    if sortie is None:
        return []
    return sortie if isinstance(sortie, list) else [sortie]


def convertir_en_wav(contenu: bytes, sr: int = SR_SORTIE) -> bytes:
    """Décode n'importe quel conteneur audio courant et retourne un WAV mono `sr` Hz, 16 bits."""
    import av
    import soundfile

    try:
        conteneur = av.open(io.BytesIO(contenu))
    except Exception as exc:
        raise AudioIllisible(f"décodage impossible : {exc}") from exc

    try:
        flux = next((s for s in conteneur.streams if s.type == "audio"), None)
        if flux is None:
            raise AudioIllisible("aucune piste audio dans le fichier")
        resampler = av.AudioResampler(format="s16", layout="mono", rate=sr)
        morceaux = []
        try:
            for paquet in conteneur.demux(flux):
                for trame in paquet.decode():
                    morceaux += [t.to_ndarray() for t in _rechantillonner(resampler, trame)]
            morceaux += [t.to_ndarray() for t in _rechantillonner(resampler, None)]
        except AudioIllisible:
            raise
        except Exception as exc:
            raise AudioIllisible(f"décodage impossible : {exc}") from exc
    finally:
        conteneur.close()

    if not morceaux:
        raise AudioIllisible("aucun échantillon audio décodé")
    pcm = np.concatenate(morceaux, axis=1)[0].astype(np.float32) / 32768.0
    if pcm.size < int(0.05 * sr):
        raise AudioIllisible("audio trop court ou vide")

    tampon = io.BytesIO()
    soundfile.write(tampon, pcm, sr, format="WAV", subtype="PCM_16")
    return tampon.getvalue()
