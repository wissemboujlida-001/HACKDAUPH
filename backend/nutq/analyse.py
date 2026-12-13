"""Analyse d'une production : mot isolé ou phrase.

Entrées :
  - la suite de sons entendus (sortie du modèle de reconnaissance),
  - la prononciation attendue (lexique écrit à la main, en API),
  - le son cible travaillé.
Sortie : un diagnostic explicable (quoi, où, pourquoi, quel conseil).

Règle : on juge le MOT ENTIER. Le son travaillé n'est qu'un son parmi les autres ; il sert
à choisir le conseil et à suivre la progression, pas à décider du « Bravo ».
"""
from __future__ import annotations

from dataclasses import dataclass, field

from .align import Paire, aligner
from .phonetics import (ABSENTS_EN_ARABE, ABSENTS_EN_FRANCAIS, NASALES, ORDRE_LIEU, TRAITS, VOYELLES,
                        est_nasale, est_voyelle, normaliser, normaliser_suite)
from .preuve import NEZ, Ecoute, preuve_simple

# Force de la preuve demandée pour annoncer une faute (voir preuve.py). Réglée sur des mots bien
# et mal dits, au calme et dans le bruit : plus haut = moins de fausses alertes, plus de fautes ratées.
PREUVE_REMPLACE = {"fr": 3.0, "ar": 3.0}     # « chateau » pour « chapeau »
PREUVE_OUBLI = {"fr": 4.0, "ar": 5.0}        # « chap » pour « chapeau »
PREUVE_NASALE = 2.5          # « chant » pour « chat », « ballot » pour « ballon » : le modèle l'entend bien
PREUVE_AUTRE_NASALE = 6.0    # « cinq » pour « sac » : dans le bruit, il entend parfois « in » à tort
PREUVE_AJOUT_DEDANS = 1.0    # « choix » pour « chat »
PREUVE_AJOUT_BORD = 2.0      # « chap » pour « chat », « achat » pour « chat »
# Avant d'annoncer « tu as oublié », on réécoute : si une AUTRE consonne explique l'enregistrement presque aussi
# bien que « rien » (au plus MARGE_REMPLACANT d'écart, en log) et nettement mieux que le son attendu,
# l'enfant a dit cette consonne à la place : c'est un remplacement, pas un oubli.
MARGE_REMPLACANT = 1.0
PREUVE_DOUTE = 2.0           # entre ce seuil et la faute : pas sûr, on fait répéter sans accuser
SEUIL_MOT_OUBLIE = 0.6       # part des sons d'un mot absents pour le déclarer « sauté »
SEUIL_CONTEXTE = 0.5         # part minimale des autres sons reconnus pour faire confiance
MAX_SONS_EN_TROP = 8         # au-delà : enregistrement trop bruité
ECART_MAX_AJOUT = 0.28       # secondes : au-delà, le son en plus ne fait pas partie du mot
TANWIN = {"\u064b", "\u064c", "\u064d"}   # ً ٌ ٍ : « n » final non prononcé en parlant
# Voyelles que le modèle confond (attendue puis entendue) : preuve plus forte demandée.
# None = toujours accepté : « é » et « o » n'existent pas en arabe, ce sont des façons de dire a, i, u.
VOYELLES_PROCHES = {"fr": {"ae": 5.0, "oa": 5.0, "oe": 5.0, "uo": 5.0},
                    "ar": {"ae": None, "ie": None, "uo": None, "ia": 4.0, "ua": 4.0}}
# Petits mots et hésitations acceptés devant le mot : « le chat », « un chat », « euh... chat »
DEVANT_ACCEPTE = {"fr": {"l", "l e", "l a", "œ", "y n", "d e", "d y", "e", "m"},
                  "ar": {"a", "e", "i", "o", "u", "a l", "e l", "i l", "l", "ʔ", "ʔ a", "ʔ a l", "w a"}}


@dataclass
class SonEntendu:
    son: str
    proba: float = 1.0
    debut: float = 0.0
    fin: float = 0.0


@dataclass
class Erreur:
    attendu: str | None
    entendu: str | None
    operation: str               # substitution | oubli | ajout
    type_erreur: str             # ex. « antériorisation », « voisement »...
    conseil_fr: str
    conseil_ar: str
    langue_seconde: bool = False  # erreur probablement liée à l'apprentissage de la langue
    # Où dans le mot : indice du son attendu ; pour un ajout, indice du son qui le précède (-1 = début)
    position: int = -1


@dataclass
class ResultatMot:
    mot: str
    cible: str
    statut: str                  # son travaillé : correct | erreur | incertain ; phrase : mot_saute | erreur_lecture
    raison: str = ""             # pourquoi « incertain » : rien_entendu | bruit | mot_non_reconnu | confiance
    erreur_cible: Erreur | None = None
    alignement: list[Paire] = field(default_factory=list)
    fautes: list[Erreur] = field(default_factory=list)  # TOUTES les fautes du mot, dans l'ordre
    doutes: list[Erreur] = field(default_factory=list)  # peut-être des fautes : on fait répéter
    entendu: list[str] = field(default_factory=list)    # le mot tel qu'on l'a compris, après vérification
    autre_mot: bool = False      # plus de la moitié du mot est fausse : l'enfant a dit autre chose

    @property
    def mot_reussi(self) -> bool:
        """Tous les sons du mot sont bien dits, sans oubli ni ajout, et sans doute."""
        return self.statut == "correct" and not self.fautes and not self.doutes


# ---------------------------------------------------------------------------
# Classement d'une erreur à partir des traits articulatoires
# ---------------------------------------------------------------------------
def classer(attendu: str | None, entendu: str | None, langue: str) -> tuple[str, str, str]:
    """Retourne (type_erreur, conseil_fr, conseil_ar)."""
    if entendu is None:
        return ("oubli du son",
                f"Le son « {attendu} » a été oublié. Écoute bien et redis le mot lentement.",
                f"نَسِيتَ الصَّوْتَ « {attendu} ». اِسْتَمِعْ جَيِّدًا وَأَعِدِ الْكَلِمَةَ بِبُطْءٍ.")
    if attendu is None:
        return ("son ajouté", "Un son en trop a été ajouté.", "أَضَفْتَ صَوْتًا زَائِدًا.")

    ta, te = TRAITS.get(attendu), TRAITS.get(entendu)
    if ta is None or te is None:
        return ("substitution",
                f"« {attendu} » a été remplacé par « {entendu} ».",
                f"قُلْتَ « {entendu} » بَدَلَ « {attendu} ».")

    lieu_a, mode_a, voise_a = ta
    lieu_e, mode_e, voise_e = te

    # Remplacements classiques, du plus précis au plus général
    if attendu == "ʃ" and entendu == "s":
        return ("ch → s (langue trop en avant)",
                "Arrondis les lèvres comme pour un bisou et recule un peu la langue : chhhh.",
                "دَوِّرْ شَفَتَيْكَ كَأَنَّكَ تُرْسِلُ قُبْلَةً، وَأَرْجِعْ لِسَانَكَ قَلِيلًا: شْشْشْ.")
    if attendu == "s" and entendu == "ʃ":
        return ("s → ch (langue trop en arrière)",
                "Étire les lèvres en sourire, la langue derrière les dents du haut : sssss.",
                "اِبْتَسِمْ، وَضَعْ لِسَانَكَ خَلْفَ أَسْنَانِكَ الْعُلْيَا: سْسْسْ.")
    if mode_a in ("roulée", "fricative") and attendu in ("ʁ", "r") and entendu == "l":
        return ("r → l",
                "Le « r » ne se fait pas avec le bout de la langue : la pointe reste en bas.",
                "الرَّاءُ: طَرَفُ اللِّسَانِ يَرْتَجِفُ خَلْفَ الْأَسْنَانِ الْعُلْيَا.")
    if attendu == "r" and entendu == "ʁ":
        return ("ر → غ",
                "Fais vibrer le bout de la langue derrière les dents du haut, pas le fond de la gorge.",
                "اِجْعَلْ طَرَفَ لِسَانِكَ يَهْتَزُّ خَلْفَ أَسْنَانِكَ، لَا فِي الْحَلْقِ.")
    if lieu_a == lieu_e and mode_a == mode_e and voise_a != voise_e:
        if voise_a:
            return ("voisement (le son devrait vibrer)",
                    "Mets ta main sur ta gorge : elle doit vibrer quand tu fais ce son.",
                    "ضَعْ يَدَكَ عَلَى حَلْقِكَ: يَجِبُ أَنْ يَهْتَزَّ.")
        return ("voisement (le son ne devrait pas vibrer)",
                "Ce son se fait sans vibrer : chuchote-le d'abord.",
                "هَذَا الصَّوْتُ بِلَا اهْتِزَازٍ: قُلْهُ هَمْسًا أَوَّلًا.")
    if mode_a == "fricative" and mode_e == "occlusive":
        return ("souffle arrêté (fricative → occlusive)",
                "Ne bloque pas l'air : laisse-le sortir longtemps, comme un serpent.",
                "لَا تُوقِفِ الْهَوَاءَ: دَعْهُ يَخْرُجُ طَوِيلًا.")
    if lieu_a in ORDRE_LIEU and lieu_e in ORDRE_LIEU:
        ia, ie = ORDRE_LIEU.index(lieu_a), ORDRE_LIEU.index(lieu_e)
        if ie < ia:
            return ("antériorisation (son fait trop en avant)",
                    "Ce son se fait plus au fond de la bouche : garde la pointe de la langue en bas.",
                    "هَذَا الصَّوْتُ يَخْرُجُ مِنْ آخِرِ الْفَمِ: أَبْقِ طَرَفَ لِسَانِكَ إِلَى الْأَسْفَلِ.")
        if ie > ia:
            return ("postériorisation (son fait trop en arrière)",
                    "Ce son se fait à l'avant de la bouche, avec le bout de la langue ou les lèvres.",
                    "هَذَا الصَّوْتُ يَخْرُجُ مِنْ مُقَدِّمَةِ الْفَمِ.")
    return ("substitution",
            f"« {attendu} » a été remplacé par « {entendu} ». Écoute le modèle et répète.",
            f"قُلْتَ « {entendu} » بَدَلَ « {attendu} ». اِسْتَمِعْ وَأَعِدْ.")


def _est_langue_seconde(attendu: str | None, langue: str) -> bool:
    if attendu is None:
        return False
    return attendu in (ABSENTS_EN_ARABE if langue == "fr" else ABSENTS_EN_FRANCAIS)


# ---------------------------------------------------------------------------
# Tous les sons du mot sont jugés de la même façon
# ---------------------------------------------------------------------------
def _consonne(son: str) -> bool:
    return son in TRAITS and TRAITS[son][1] != "approximante"


GLISSANTES = {"u": "w", "i": "j"}


def _glissantes(dits: list[str], sons: list[SonEntendu]) -> list[str]:
    """Arabe : une syllabe commence toujours par une consonne, et le lexique n'a jamais deux voyelles de suite.
    Le modèle écrit souvent و / ي comme les voyelles u / i : « وَ » entendu « uː a ». Un u / i suivi d'une
    voyelle, au début ou entre deux voyelles (pas juste après une consonne : « كُا »), est donc la consonne."""
    sortie = list(dits)
    for i, son in enumerate(dits[:-1]):
        if son not in GLISSANTES or dits[i + 1] not in VOYELLES:
            continue
        debut = i == 0 or sons[i].debut - sons[i - 1].fin > ECART_MAX_AJOUT
        if debut or dits[i - 1] in VOYELLES:
            sortie[i] = GLISSANTES[son]
    return sortie


class _Juge:
    """Compare ce qui a été entendu à un mot attendu, et ne retient que les fautes prouvées."""

    def __init__(self, sons: list[SonEntendu], ecoute: list, langue: str):
        self.sons, self.langue = sons, langue
        # ce que le modèle a écrit (sert à réécouter l'enregistrement) ...
        self.dits_modele = [normaliser(s.son, langue) for s in sons]
        # ... et ce que l'enfant a dit : en arabe, « u » / « i » devant une voyelle sont و / ي
        self.dits = _glissantes(self.dits_modele, sons) if langue == "ar" else list(self.dits_modele)
        self.nasales = [est_nasale(s.son, langue) for s in sons]
        self.ecoute = ecoute if isinstance(ecoute, Ecoute) else None

    def nom(self, i: int) -> str:
        """Le son entendu n° i, tel qu'on l'annonce : « an » et « a » ont des noms différents."""
        return NASALES[self.dits[i]] if self.nasales[i] else self.dits[i]

    def _ecrire(self, indices: list[int]) -> list[str]:
        """Les sons entendus, écrits comme le modèle : voyelle nasale = la voyelle puis NEZ."""
        return [x for i in indices for x in [self.dits_modele[i]] + [NEZ] * self.nasales[i]]

    # -------------------------------------------------------------- force de la preuve
    def _zone(self, premier: int, dernier: int) -> tuple[float, float]:
        """Début et fin (s) de ces sons, sans mordre sur les sons voisins."""
        s = self.sons
        debut = (s[premier - 1].fin + s[premier].debut) / 2 if premier else s[premier].debut - 0.24
        fin = (s[dernier].fin + s[dernier + 1].debut) / 2 if dernier + 1 < len(s) else s[dernier].fin + 0.24
        return debut, fin

    def preuve(self, paires: list[Paire], k: int, brut: str = "") -> float:
        """Preuve de la différence n° k : le mot entendu, contre le même mot avec ce son corrigé (`brut`)."""
        p = paires[k]
        if self.ecoute is None:
            return preuve_simple(self.sons[p.i_entendu].proba) if p.i_entendu is not None else 99.0
        avant, apres = ([q.i_entendu for q in cote if q.i_entendu is not None] for cote in (paires[:k], paires[k + 1:]))
        dit = [p.i_entendu] if p.i_entendu is not None else []
        bon = [p.attendu] + [NEZ] * est_nasale(brut, self.langue) if p.attendu is not None else []
        tout = avant + dit + apres
        return self.ecoute.preuve(self._ecrire(tout), self._ecrire(avant) + bon + self._ecrire(apres),
                                  *self._zone(min(tout), max(tout)), self.langue)

    def preuve_bord(self, mot: list[int], ajout: list[int]) -> float:
        """Preuve que les sons `ajout`, collés au début ou à la fin du mot, ont été dits."""
        if self.ecoute is None:
            return min(preuve_simple(self.sons[i].proba) for i in ajout)
        tout = sorted(mot + ajout)
        return self.ecoute.preuve(self._ecrire(tout), self._ecrire(sorted(mot)),
                                  *self._zone(tout[0], tout[-1]), self.langue)

    def remplacant(self, paires: list[Paire], k: int, brut: str, mot: str) -> tuple[Paire, float, float] | None:
        """Pour un son « oublié » : l'enfant a-t-il plutôt dit une autre consonne à cette place ?
        Renvoie (la paire attendu -> son dit, preuve, seuil) ou None si c'est bien un oubli."""
        p = paires[k]
        if self.ecoute is None or p.attendu not in TRAITS or p.attendu == "ʔ":
            return None
        avant, apres = ([q.i_entendu for q in cote if q.i_entendu is not None] for cote in (paires[:k], paires[k + 1:]))
        tout = avant + apres
        if not tout:
            return None
        av, ap = self._ecrire(avant), self._ecrire(apres)
        # pas le son voisin : un son voisin un peu long (« kalb » dit « kab ») n'est pas un autre son dit à la place
        voisins = {self.dits[i] for i in avant[-1:] + apres[:1]}
        candidats = [c for c in self.ecoute.sons_connus(self.langue)
                     if c in TRAITS and c not in (p.attendu, "ʔ") and c not in voisins]
        versions = {"rien": av + ap, "attendu": av + [p.attendu] + ap}
        versions.update({c: av + [c] + ap for c in candidats})
        score = self.ecoute.comparer(versions, *self._zone(min(tout), max(tout)), self.langue)
        if "rien" not in score or "attendu" not in score:
            return None
        meilleur = max((c for c in candidats if c in score), key=score.get, default=None)
        if meilleur is None or score[meilleur] < score["rien"] - MARGE_REMPLACANT:
            return None                                # rien n'a été dit là : c'est bien un oubli
        paire = Paire(p.attendu, meilleur, p.i_attendu, None)
        seuil = self.seuil(paire, brut, mot)
        if seuil is None:
            return None                                # différence acceptée (accent) : on ne l'annonce pas
        return paire, score[meilleur] - score["attendu"], seuil

    # -------------------------------------------------------------- sons remplacés, oubliés, ajoutés dans le mot
    def nasale_fausse(self, p: Paire, brut: str) -> bool:
        """« chant » pour « chat » : la voyelle est dite par le nez alors qu'elle ne devrait pas, ou l'inverse."""
        return (self.langue == "fr" and p.attendu in NASALES and p.entendu in NASALES
                and est_nasale(brut, "fr") != self.nasales[p.i_entendu])

    def seuil(self, p: Paire, brut: str, mot: str) -> float | None:
        """Preuve demandée pour cette différence ; None = différence acceptée."""
        fr = self.langue == "fr"
        if self.nasale_fausse(p, brut):
            return PREUVE_NASALE if p.attendu == p.entendu else PREUVE_AUTRE_NASALE
        if p.operation == "oubli":
            if brut == "ə":
                return None                            # « e » muet : « ch'val »
            if not fr and (not _consonne(p.attendu) or p.attendu == "ʔ" or (p.attendu == "n" and mot[-1:] in TANWIN)):
                return None                            # arabe : voyelles que le modèle perd, hamza, tanwin
            return PREUVE_OUBLI[self.langue]
        paire = p.attendu + p.entendu
        if paire == "bp" and not fr:
            return None                                # « p » n'existe pas en arabe : c'est un ب
        if paire == "œe" and est_nasale(brut, self.langue):
            return None                                # « un » dit « in » : prononciation courante
        return VOYELLES_PROCHES[self.langue].get(paire, PREUVE_REMPLACE[self.langue])

    def dans_le_mot(self, paires: list[Paire], brut: list[str], decalage: int, mot: str,
                    suivant: str) -> list[tuple[Erreur, float, float]]:
        """(erreur, preuve, seuil) pour chaque différence dans le mot."""
        trouves = []
        position = -1
        for k, p in enumerate(paires):
            if p.i_attendu is not None:
                position = p.i_attendu - decalage
            if p.operation == "ajout":
                seuil = PREUVE_AJOUT_DEDANS if self._ajout_compte(p.i_entendu, suivant) else None
            elif p.operation == "oubli" and self.seuil(p, brut[position], mot) is not None and \
                    (autre := self.remplacant(paires, k, brut[position], mot)) is not None:
                paire, preuve, seuil = autre            # un autre son a été dit à la place : remplacement
                erreur = _construire_erreur(paire, self.langue, position)
                erreur.attendu = brut[position]
                trouves.append((erreur, preuve, seuil))
                continue
            elif p.operation != "correct" or self.nasale_fausse(p, brut[position]):
                seuil = self.seuil(p, brut[position], mot)
            else:
                continue
            if seuil is not None:
                erreur = _construire_erreur(p, self.langue, position)
                attendu = ""
                if p.attendu is not None:
                    erreur.attendu = attendu = brut[position]    # symbole du lexique : garde « on », « an »...
                if p.entendu is not None:
                    erreur.entendu = self.nom(p.i_entendu)
                trouves.append((erreur, self.preuve(paires, k, attendu), seuil))
        return trouves

    def _ajout_compte(self, i: int, suivant: str) -> bool:
        son, dits = self.dits[i], self.dits
        if any(0 <= v < len(dits) and dits[v] == son for v in (i - 1, i + 1)):
            return False                               # consonne appuyée (سُكَّر) entendue deux fois
        if self.langue == "ar":
            return _consonne(son) and son != "ʔ"       # les petites voyelles ajoutées sont normales
        if est_voyelle(suivant) and son in ("z", "t", "n"):
            return False                               # liaison dans une phrase
        return self.sons[i].son != "ə"

    # -------------------------------------------------------------- sons collés avant ou après le mot
    def autour(self, mot: list[int], attendus: list[str], avant: bool, apres: bool) -> list[Erreur]:
        erreurs = []
        if avant:
            i = min(mot)
            groupe = self._colles(i, -1)
            texte = " ".join(self.dits[k] for k in groupe)
            hesitation = attendus[:len(groupe)] == [self.dits[k] for k in groupe]      # « cha... chapeau »
            if (groupe and texte not in DEVANT_ACCEPTE[self.langue] and not hesitation
                    and self.preuve_bord(mot, groupe) >= PREUVE_AJOUT_BORD):
                erreurs.append(_construire_erreur(Paire(None, " ".join(map(self.nom, groupe))), self.langue, -1))
        if apres:
            groupe = self._colles(max(mot), 1)
            repete = [self.dits[k] for k in groupe][:len(attendus)] == attendus        # « chat chat »
            compte = [k for k in groupe if self._fin_compte(k, attendus[-1])]
            if compte and not repete and self.preuve_bord(mot, groupe) >= PREUVE_AJOUT_BORD:
                erreurs.append(_construire_erreur(Paire(None, " ".join(map(self.nom, compte))),
                                                  self.langue, len(attendus) - 1))
        return erreurs

    def _colles(self, depart: int, sens: int) -> list[int]:
        """Sons qui suivent (ou précèdent) le mot sans pause. Après une pause : bruit ou autre parole."""
        s, groupe, k = self.sons, [], depart
        while 0 <= k + sens < len(s):
            gauche, droite = sorted((k, k + sens))
            if s[droite].debut - s[gauche].fin > ECART_MAX_AJOUT:
                break
            k += sens
            groupe.append(k)
        return sorted(groupe)

    def _fin_compte(self, k: int, fin_mot: str) -> bool:
        son = self.dits[k]
        if self.langue == "ar":        # voyelle et « n » de terminaison (كَلْبُن), consonne finale répétée
            return _consonne(son) and son not in ("n", "ʔ", fin_mot)
        return son not in ("œ", "j", "w", "ɥ") and self.sons[k].son != "ə"     # « e » final, fin de voyelle


def _juger(res: ResultatMot, juge: _Juge, paires: list[Paire], brut: list[str], decalage: int,
           avant: bool = True, apres: bool = True, suivant: str = "") -> None:
    """Remplit les fautes et le statut d'un mot."""
    attendus = normaliser_suite(brut, juge.langue)
    differences = juge.dans_le_mot(paires, brut, decalage, res.mot, suivant)
    fautes = [e for e, preuve, seuil in differences if preuve >= seuil]
    res.doutes = [e for e, preuve, seuil in differences if PREUVE_DOUTE <= preuve < seuil]
    dits = [p.i_entendu for p in paires if p.attendu is not None and p.i_entendu is not None]
    if dits:
        fautes += juge.autour(dits, attendus, avant, apres)
    res.fautes = sorted(fautes, key=lambda e: e.position)
    res.entendu = _version_retenue(brut, res.fautes + res.doutes)

    def cible(e: Erreur) -> bool:
        return e.operation != "ajout" and attendus[e.position] == res.cible
    res.erreur_cible = next((e for e in res.fautes if cible(e)), None)
    if res.erreur_cible:
        res.statut = "erreur"
    elif any(cible(e) for e in res.doutes):
        res.statut, res.raison = "incertain", "confiance"
    # Autre mot : plus de la moitié est fausse, et pas seulement à cause du son travaillé (« coq » dit « tot »)
    faux = [e for e in res.fautes if e.operation != "ajout"]
    ailleurs = sum(not cible(e) for e in faux)
    en_trop = sum(len(e.entendu.split()) for e in res.fautes if e.operation == "ajout")
    res.autre_mot = (en_trop > max(3, len(attendus)) or
                     len(faux) > len(attendus) / 2 and ailleurs > sum(a != res.cible for a in attendus) / 2)


def _version_retenue(brut: list[str], ecarts: list[Erreur]) -> list[str]:
    """Le mot compris : les sons attendus, avec les fautes et les doutes à leur place.
    Une différence trop faible pour compter n'y est pas : « Entendu » ne contredit jamais le verdict."""
    change = {e.position: e.entendu for e in ecarts if e.operation != "ajout"}
    ajouts = {e.position: e.entendu for e in ecarts if e.operation == "ajout"}
    sons = [ajouts.get(-1)]
    for k, son in enumerate(brut):
        sons += [change.get(k, son), ajouts.get(k)]
    return [s for s in sons if s]


def _construire_erreur(p: Paire, langue: str, position: int) -> Erreur:
    type_e, fr, ar = classer(p.attendu, p.entendu, langue)
    operation = "substitution" if p.operation == "correct" else p.operation      # même voyelle, mais nasale
    return Erreur(p.attendu, p.entendu, operation, type_e, fr, ar,
                  langue_seconde=_est_langue_seconde(p.attendu, langue), position=position)


def _sons_utiles(entendus: list[SonEntendu], langue: str) -> list[SonEntendu]:
    return [s for s in entendus if normaliser(s.son, langue)]


# ---------------------------------------------------------------------------
# Mot isolé
# ---------------------------------------------------------------------------
def analyser_mot(entendus: list[SonEntendu], attendu_api: list[str], cible: str,
                 langue: str, mot: str = "") -> ResultatMot:
    juge = _Juge(_sons_utiles(entendus, langue), entendus, langue)
    brut = [s for s in attendu_api if normaliser(s, langue)]
    attendus = normaliser_suite(brut, langue)
    paires = aligner(attendus, juge.dits, semi_global=True)
    res = ResultatMot(mot=mot, cible=normaliser(cible, langue), statut="correct", alignement=paires,
                      entendu=[s.son for s in juge.sons])
    if not juge.sons:
        res.statut, res.raison = "incertain", "rien_entendu"
    elif len(juge.sons) > len(attendus) + MAX_SONS_EN_TROP:
        res.statut, res.raison = "incertain", "bruit"
    elif (langue == "ar" and len(mot) == 2 and mot[1] in "َُِ" and len(attendus) == 2
          and any(p.i_attendu == 1 and p.operation == "oubli" for p in paires)):
        # شَ, شِ et شُ se distinguent par la voyelle. La consonne seule ne suffit pas.
        res.statut, res.raison = "incertain", "mot_non_reconnu"
    elif not _reconnu(paires, res.cible):
        res.statut, res.raison = "incertain", "mot_non_reconnu"
    else:
        _juger(res, juge, [p for p in paires if not p.hors_mot], brut, 0)
    return res


def _reconnu(paires: list[Paire], cible: str) -> bool:
    """Le mot a-t-il vraiment été entendu ? La moitié de ses sons suffit, avec ou sans le son travaillé
    (c'est lui que l'enfant a du mal à dire)."""
    def part(sons: list[Paire]) -> float:
        # une voyelle un peu différente (accent) compte comme reconnue
        bons = sum(p.operation == "correct" or (p.operation == "substitution" and est_voyelle(p.attendu)
                                                and est_voyelle(p.entendu)) for p in sons)
        return bons / len(sons) if sons else 1.0
    attendus = [p for p in paires if p.attendu is not None]
    return max(part(attendus), part([p for p in attendus if p.attendu != cible])) >= SEUIL_CONTEXTE


# ---------------------------------------------------------------------------
# Phrase
# ---------------------------------------------------------------------------
@dataclass
class ResultatPhrase:
    mots: list[ResultatMot]

    @property
    def nb_corrects(self) -> int:
        return sum(1 for m in self.mots if m.mot_reussi)


def analyser_phrase(entendus: list[SonEntendu], mots: list[dict], cible: str,
                    langue: str) -> ResultatPhrase:
    """`mots` : liste de {"mot": "chat", "api": ["ʃ", "a"]} dans l'ordre de la phrase."""
    juge = _Juge(_sons_utiles(entendus, langue), entendus, langue)
    bruts = [[s for s in m["api"] if normaliser(s, langue)] for m in mots]
    index_mot = [k for k, b in enumerate(bruts) for _ in b]
    debuts = [sum(len(b) for b in bruts[:k]) for k in range(len(mots))]
    attendus = [normaliser(s, langue) for b in bruts for s in b]

    # On aligne toute la phrase, puis on répartit l'alignement mot par mot
    par_mot: list[list[Paire]] = [[] for _ in mots]
    actuel = 0
    for p in aligner(attendus, juge.dits, semi_global=True):
        if p.hors_mot:
            continue
        if p.i_attendu is not None:
            actuel = index_mot[p.i_attendu]
        par_mot[actuel].append(p)

    resultats = []
    for k, (m, brut, paires) in enumerate(zip(mots, bruts, par_mot)):
        res = ResultatMot(mot=m["mot"], cible=normaliser(cible, langue), statut="correct", alignement=paires)
        resultats.append(res)
        if brut and sum(p.operation == "oubli" for p in paires) / len(brut) >= SEUIL_MOT_OUBLIE:
            res.statut = "mot_saute"
            continue
        suivant = normaliser(bruts[k + 1][0], langue) if k + 1 < len(mots) and bruts[k + 1] else ""
        _juger(res, juge, paires, brut, debuts[k], avant=k == 0, apres=k == len(mots) - 1, suivant=suivant)
        remplaces = sum(e.operation == "substitution" and e is not res.erreur_cible for e in res.fautes)
        if res.statut == "correct" and remplaces >= 2:
            res.statut = "erreur_lecture"      # plusieurs sons faux : plutôt une erreur de LECTURE du mot
    return ResultatPhrase(resultats)
