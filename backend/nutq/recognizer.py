"""Reconnaissance des SONS (phonèmes), pas des mots.

On utilise un modèle wav2vec2 pré-entraîné qui transcrit directement l'audio
en alphabet phonétique, quelle que soit la langue. Un modèle qui reconnaît des
mots (comme Whisper) « corrigerait » l'erreur de l'enfant ; celui-ci non.

Le premier lancement télécharge le modèle (~1,2 Go) depuis Hugging Face.
"""
from __future__ import annotations

import io
import json

import numpy as np

from .analyse import SonEntendu
from .bruit import reduire_bruit
from .phonetics import DIPHTONGUES, TILDE, est_nasale
from .preuve import Ecoute

MODELE_PAR_DEFAUT = "facebook/wav2vec2-xlsr-53-espeak-cv-ft"   # multilingue (arabe)
# Un modèle par langue : le français a un modèle spécialisé, plus précis et plus léger (378 Mo).
MODELES = {
    "fr": "Cnam-LMSSC/wav2vec2-french-phonemizer",
    "ar": "facebook/wav2vec2-xlsr-53-espeak-cv-ft",
}
SR = 16000            # ce que le modèle attend
SR_MICRO = 48000      # qualité du micro : le bruit est réduit à cette qualité, sans perdre les aigus
DUREE_TRAME = 0.02  # wav2vec2 : une trame toutes les 20 ms


# Quelqu'un a-t-il parlé ? Seuils mesurés sur du bruit seul et sur des mots dits dans le bruit.
CONTRASTE_MIN = 16.0       # dB entre le moment le plus fort et le bruit de fond
NIVEAU_MIN = -55.0         # dB : en dessous, micro coupé ou silence
ECART_VOIX_MAX = 15.0      # dB sous la voix habituelle de l'enfant : voix lointaine


def lire_audio(source, sr: int = SR) -> np.ndarray:
    """`source` : chemin de fichier, bytes ou objet fichier. Signal mono, volume d'origine."""
    import librosa

    if isinstance(source, (bytes, bytearray)):
        source = io.BytesIO(source)
    signal, _ = librosa.load(source, sr=sr, mono=True)
    return signal


def nettoyer(source) -> np.ndarray:
    """L'enregistrement (48 kHz) avec moins de bruit de fond. La voix n'est pas modifiée."""
    return reduire_bruit(lire_audio(source, SR_MICRO), SR_MICRO)


def en_wav(signal: np.ndarray, sr: int = SR_MICRO) -> bytes:
    """Fichier WAV en mémoire, pour réécouter un signal."""
    import soundfile

    tampon = io.BytesIO()
    soundfile.write(tampon, signal, sr, format="WAV", subtype="PCM_16")
    return tampon.getvalue()


def mesurer_voix(signal: np.ndarray) -> tuple[float, float]:
    """(niveau, contraste) en dB : volume des 100 ms les plus fortes, et écart avec le bruit de fond."""
    if len(signal) < SR * 0.2:
        return -120.0, 0.0
    energie = np.concatenate([[0.0], np.cumsum(signal.astype(np.float64) ** 2)])

    def volumes(duree: float) -> np.ndarray:
        n = int(duree * SR)
        debuts = np.arange(0, len(signal) - n + 1, SR // 100)
        return 10 * np.log10(np.maximum(energie[debuts + n] - energie[debuts], 0) / n + 1e-12)

    niveau = float(volumes(0.1).max())
    return niveau, niveau - float(np.percentile(volumes(0.025), 15))


def voix_presente(niveau: float, contraste: float, niveau_habituel: float | None = None) -> bool:
    """Faux s'il n'y a que du bruit. À vérifier AVANT d'amplifier le signal : sinon le bruit
    de la salle devient aussi fort qu'une voix et le modèle y « entend » des sons."""
    if niveau < NIVEAU_MIN or contraste < CONTRASTE_MIN:
        return False
    return niveau_habituel is None or niveau >= niveau_habituel - ECART_VOIX_MAX


def charger_audio(source, couper_silences: bool = True) -> np.ndarray:
    """Toute la chaîne de l'application : lecture, réduction de bruit, puis préparation pour le modèle."""
    return pour_le_modele(nettoyer(source), couper_silences)


def pour_le_modele(propre: np.ndarray, couper_silences: bool = True, *, langue: str = "", texte: str = "") -> np.ndarray:
    """Passe un enregistrement nettoyé (48 kHz) au format du modèle (16 kHz)."""
    import librosa

    signal = preparer(librosa.resample(propre, orig_sr=SR_MICRO, target_sr=SR), couper_silences)
    if langue == "ar" and texte in {"شَ", "شِ", "شُ"} and SR // 10 <= len(signal) <= SR:
        # Sur ces syllabes brèves le modèle multilingue perd des phonèmes en bord de fenêtre.
        # Donner le même contexte silencieux aux trois lectures, avant tout décodage.
        signal = np.pad(signal, SR // 5)
    return signal


def preparer(signal: np.ndarray, couper_silences: bool = True) -> np.ndarray:
    """Garde la parole et met le volume au même niveau pour tous les enregistrements."""
    if couper_silences and len(signal):
        signal = isoler_parole(signal)
    if len(signal) and np.max(np.abs(signal)) > 0:
        signal = signal / np.max(np.abs(signal)) * 0.9
    return signal.astype(np.float32)


def isoler_parole(signal: np.ndarray, top_db: float = 30, ratio: float = 0.25,
                  marge: float = 0.15) -> np.ndarray:
    """Garde la zone de parole principale : les morceaux dont l'énergie atteint au moins
    `ratio` de celle du morceau le plus fort. Le bruit de fond et les voix lointaines,
    plus faibles, sont retirés."""
    import librosa

    morceaux = librosa.effects.split(signal, top_db=top_db)
    if len(morceaux) == 0:
        return signal
    energies = [float(np.sqrt(np.mean(signal[a:b] ** 2))) for a, b in morceaux]
    seuil = max(energies) * ratio
    gardes = [m for m, e in zip(morceaux, energies) if e >= seuil]
    debut = max(0, gardes[0][0] - int(marge * SR))
    fin = min(len(signal), gardes[-1][1] + int(marge * SR))
    return signal[debut:fin]


class ReconnaisseurPhonemes:
    def __init__(self, modele: str = MODELE_PAR_DEFAUT, device: str | None = None):
        import torch
        from huggingface_hub import hf_hub_download
        from transformers import Wav2Vec2FeatureExtractor, Wav2Vec2ForCTC

        self.torch = torch
        self.device = device or ("cuda" if torch.cuda.is_available() else "cpu")
        self.extracteur = Wav2Vec2FeatureExtractor.from_pretrained(modele)
        self.modele = Wav2Vec2ForCTC.from_pretrained(modele).to(self.device).eval()
        # On lit le vocabulaire directement (évite la dépendance à eSpeak sous Windows)
        with open(hf_hub_download(modele, "vocab.json"), encoding="utf-8") as f:
            vocab = json.load(f)
        self.nom = modele
        self.id_vers_son = {i: s for s, i in vocab.items()}
        pad = getattr(self.modele.config, "pad_token_id", None)
        self.id_blanc = pad if pad is not None else vocab.get("<pad>", 0)
        self.speciaux = {s for s in vocab if s.startswith("<") and s.endswith(">")} | {"|", " "}

    def transcrire(self, signal: np.ndarray) -> list[SonEntendu]:
        """Les sons entendus, avec leur probabilité et leur instant, et de quoi vérifier chaque faute."""
        if len(signal) < SR * 0.1:
            return []
        entree = self.extracteur(signal, sampling_rate=SR, return_tensors="pt").input_values.to(self.device)
        with self.torch.no_grad():
            logits = self.modele(entree).logits[0]
        probas = self.torch.softmax(logits, dim=-1).cpu().numpy()
        sons = decoder_ctc(probas, self.id_vers_son, self.id_blanc, self.speciaux)
        return Ecoute(sons, probas, self.id_vers_son, self.id_blanc, self.speciaux, DUREE_TRAME)


def decoder_ctc(probas: np.ndarray, id_vers_son: dict, id_blanc: int, speciaux: set) -> list[SonEntendu]:
    """Décodage CTC glouton : fusionne les trames répétées, retire les blancs,
    et garde pour chaque son sa probabilité moyenne et ses instants."""
    ids = probas.argmax(axis=-1)
    sons: list[SonEntendu] = []
    precedent = None
    debut, accumul = 0, []
    for t, i in enumerate(list(ids) + [-1]):          # -1 = sentinelle de fin
        if i != precedent:
            if precedent is not None and precedent != id_blanc:
                symbole = id_vers_son.get(int(precedent), "")
                if symbole == TILDE:                      # « an », « on », « in » : fait partie de la voyelle d'avant
                    if sons and est_nasale(sons[-1].son + TILDE, "fr"):
                        sons[-1].son, sons[-1].fin = sons[-1].son + TILDE, t * DUREE_TRAME
                elif symbole and symbole not in speciaux:
                    for son in DIPHTONGUES.get(symbole, symbole).split():
                        sons.append(SonEntendu(son, float(np.mean(accumul)), debut * DUREE_TRAME, t * DUREE_TRAME))
            debut, accumul = t, []
        if i != -1:
            accumul.append(probas[t, i])
        precedent = i
    return sons
