"""Schémas JSON échangés avec le frontend (noms en camelCase, pratiques en JavaScript et en Java)."""
from __future__ import annotations

from typing import Literal

from pydantic import BaseModel, Field


# ----------------------------------------------------------------------------- analyse d'un essai
class FauteDetail(BaseModel):
    """Une faute : quelle lettre, et ce que l'enfant a dit à la place."""
    son: str | None = Field(description="son attendu (API), ex. « ʃ » ; null pour un son ajouté")
    lettre: str | None = Field(description="le même, écrit simplement : « ch » / « ش »")
    sonDit: str | None = Field(description="son dit à la place ; null pour un oubli")
    lettreDite: str | None
    operation: Literal["substitution", "oubli", "ajout"]
    typeErreur: str = Field(description="ex. « ch → s (langue trop en avant) »")
    position: int = Field(description="place du son dans sonsAttendus, -1 = avant le mot")
    message: str = Field(description="la faute dite à l'enfant, dans sa langue : « Dans « chat », tu as dit « s » au lieu de « ch ». »")


class MotDetail(BaseModel):
    mot: str
    statut: Literal["ok", "erreur", "doute"] = Field(description="doute : pas sûr d'avoir bien entendu, on fait répéter")
    motSaute: bool = Field(description="mot non lu : ses lettres ne comptent pas comme fautes de prononciation")
    sonsAttendus: list[str]
    entendu: list[str]
    fautes: list[FauteDetail]


class SonDuParcours(BaseModel):
    langue: Literal["fr", "ar"]
    son: str = Field(description="nom simple du son : « ch », « ش »")


class ProgrammeNiveau(BaseModel):
    """Une séance du parcours : un exercice par ligne, au format du frontend (LecteurProgramme)."""
    langue: Literal["fr", "ar"]
    son: str = Field(description="nom simple du son : « ch », « ش »")
    cle: str = Field(description="le son en API, clé du lexique : « ʃ »")
    niveau: int = Field(description="1 syllabes, 2 mots, 3 phrases")
    niveaux: int
    lignes: list[str]


class DemandeSyllabes(BaseModel):
    langue: Literal["fr", "ar"]
    son: str = Field(max_length=20, description="son travaillé : « ch », « ʃ », « ش »")
    mots: list[str] = Field(max_length=50)


class SyllabesDuMot(BaseModel):
    mot: str
    syllabes: list[str] = Field(description="toutes les syllabes écrites : « cha », « peau »")
    aTravailler: list[str] = Field(description="celles qui contiennent le son travaillé ; vide pour un mot "
                                               "d'une syllabe ou sans ce son")


class VideoConseil(BaseModel):
    """Vidéo YouTube qui explique comment corriger LA faute (à intégrer avec un lecteur YouTube)."""
    idYoutube: str
    url: str
    urlIntegration: str = Field(description="à mettre dans une <iframe>")
    titre: str
    son: str
    sonDit: str | None
    precise: bool = Field(description="vrai : vidéo de cette confusion exacte ; faux : vidéo du son attendu")
    choisieParOrthophoniste: bool


class Morceau(BaseModel):
    """Un morceau du mot affiché : juste | remplace | oublie | ajoute | incertain | neutre (sans couleur)."""
    etat: Literal["juste", "remplace", "oublie", "ajoute", "incertain", "neutre"]
    texte: str


class MotAffiche(BaseModel):
    mot: str
    morceaux: list[Morceau] = []
    explication: str = Field(default="", description="phrase seulement : « mot sauté », les fautes du mot...")


class Retour(BaseModel):
    """Ce que l'enfant voit après un essai, exactement comme la première version (app.py)."""
    genre: Literal["bravo", "presque", "autre_mot", "doute", "rien", "phrase"] = Field(
        description="bravo / presque / autre_mot / doute / rien (mot seul) ; phrase")
    titre: str = Field(description="le message principal")
    mots: list[MotAffiche] = []
    messages: list[str] = Field(default=[], description="une phrase par faute")
    conseil: str = Field(default="", description="💡 un seul conseil, le son travaillé d'abord")
    pourOrthophoniste: str = ""
    introVideo: str = Field(default="", description="la phrase qui présente la vidéo YouTube (offre payante)")
    noteGris: str = Field(default="", description="phrase : « En gris : pas sûr d'avoir bien entendu. »")
    entendu: str = Field(default="", description="« Entendu : /…/ — attendu : /…/ »")


class ReponseAnalyse(BaseModel):
    offre: Literal["gratuite", "payante"] = Field(description="offre appliquée à cette réponse")
    confiance: float = Field(description="confiance moyenne du modèle dans ce qu'il a entendu (0 à 1)")
    motsStatuts: list[Literal["ok", "erreur", "doute"]] = Field(
        description="doute : rien n'est compté, l'enfant redit le mot (comme la première version)")
    feedbackMessage: str
    astuceTactile: str
    erreurDetectee: bool
    details: list[MotDetail] = []
    messagesFautes: list[str] = Field(default=[], description="les fautes à afficher à l'enfant (toutes offres)")
    videoConseil: VideoConseil | None = Field(default=None, description="offre payante seulement")
    retour: Retour | None = Field(default=None, description="le retour à afficher, comme la première version")
    niveauVoix: float | None = Field(default=None, description="volume de la voix (dB) : le site garde celui des "
                                     "mots réussis et le renvoie en niveauHabituel")


class ReponseEssai(ReponseAnalyse):
    seance: str
    essai: int = Field(description="numéro de l'essai dans la séance (à partir de 1)")
    videoEnregistree: bool
    raisonVideo: str = ""


# ----------------------------------------------------------------------------- suivi
class EssaiSuivi(BaseModel):
    heure: str
    langue: str
    son: str
    niveau: str
    texte: str
    resultat: Literal["reussi", "faute", "doute"]
    fautes: list[str]
    entendu: str
    video: str | None = Field(description="nom du fichier vidéo (GET /patients/{p}/videos/{nom}), ou null")
    sons: list[str]
    details: list[dict]


class SeanceSuivi(BaseModel):
    seance: str
    debut: str
    fin: str
    terminee: bool
    fermeeAutomatiquement: bool
    notes: str
    nbEssais: int
    nbReussis: int
    taux: float
    dureeMinutes: int
    essais: list[EssaiSuivi] = []


class SeanceCreee(BaseModel):
    patient: str
    seance: str
    debut: str


class ResumeSeance(BaseModel):
    seance: str
    nbEssais: int
    nbReussis: int
    taux: float
    dureeMinutes: int
    erreursFrequentes: list[tuple[str, int]]


class LettreBilan(BaseModel):
    langue: str
    son: str
    lettre: str
    dite: int
    fausse: int
    reussite: int = Field(description="pourcentage")
    aLaPlace: list[dict] = Field(description="[{son, lettre, fois}] : ce que l'enfant dit à la place")
    oubliee: int
    mots: list[str]
    debut: int = Field(description="réussite (%) à la première séance où la lettre apparaît")
    fin: int = Field(description="réussite (%) à la dernière séance")
    nbSeances: int


class FauteFrequente(BaseModel):
    langue: str
    son: str | None
    lettre: str | None
    sonDit: str | None
    lettreDite: str | None
    operation: str
    typeErreur: str
    fois: int
    mots: list[str]


class MotBilan(BaseModel):
    """Statistiques d'un mot pour l'orthophoniste : combien de fois dit, raté, et quelles fautes."""
    langue: str
    mot: str
    dit: int
    rate: int
    saute: int = Field(description="fois où le mot a été sauté en lisant une phrase")
    reussite: int = Field(description="pourcentage")
    fautes: list[dict] = Field(description="[{lettre, lettreDite, operation, fois}] : les fautes faites dans ce mot")
    debut: int
    fin: int
    nbSeances: int


class PointProgression(BaseModel):
    seance: str
    son: str
    taux: int
    essais: int


class Bilan(BaseModel):
    patient: str
    nbSeances: int
    nbEssais: int
    tauxGlobal: float
    lettresDifficiles: list[LettreBilan]
    motsDifficiles: list[MotBilan]
    fautesFrequentes: list[FauteFrequente]
    progression: list[PointProgression]


class PatientResume(BaseModel):
    patient: str
    nbSeances: int
    derniereVisite: str | None
    accordVideo: bool


class Accord(BaseModel):
    accord: bool
    donnePar: str = ""
    date: str = ""


class DemandeAccord(BaseModel):
    donnePar: str = Field(min_length=1, description="nom du parent ou tuteur qui a signé l'accord écrit")
    accordEcrit: bool = Field(description="doit être vrai : l'accord écrit a bien été recueilli")


class Notes(BaseModel):
    notes: str


class ChoixVideo(BaseModel):
    langue: Literal["fr", "ar"]
    son: str
    sonDit: str | None = Field(default=None, description="null = pour toutes les erreurs sur ce son")
    url: str
    titre: str = ""


# ----------------------------------------------------------------------------- bilan sans mémoire (Spring Boot)
class EssaiPourBilan(BaseModel):
    """Un essai tel que Spring Boot l'a gardé : la langue, la séance, et le champ `details` renvoyé par /analyser."""
    langue: Literal["fr", "ar"]
    seance: str = Field(description="identifiant ou date de la séance (pour l'évolution d'une séance à l'autre)")
    details: list[MotDetail]


class DemandeBilan(BaseModel):
    essais: list[EssaiPourBilan]


class BilanLettres(BaseModel):
    nbSeances: int
    nbEssais: int
    lettresDifficiles: list[LettreBilan]
    motsDifficiles: list[MotBilan]
    fautesFrequentes: list[FauteFrequente]
