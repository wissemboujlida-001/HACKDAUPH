"""Animation 2D de la bouche (vue de profil) et phrases de guidage.

Quand l'enfant prononce mal un son, on montre :
  1. « ce que tu as fait »  : la position de la langue et des lèvres pour le son ENTENDU ;
  2. « ce qu'il faut faire » : la position pour le son ATTENDU ;
et l'animation passe de l'un à l'autre, en boucle.

Chaque son est décrit par 5 réglages simples (lèvres, langue, contact, voix, air).
La phrase de guidage est calculée à partir des réglages qui DIFFÈRENT.
Tout est dessiné en SVG animé (SMIL) : aucune image, aucune bibliothèque, fonctionne hors ligne.
"""
from __future__ import annotations

from dataclasses import dataclass

# ---------------------------------------------------------------------------
# Réglages articulatoires de chaque son
# ---------------------------------------------------------------------------
@dataclass(frozen=True)
class Articulation:
    levres: str      # ouvertes | fermees | arrondies | etirees | dents
    langue: str      # repos | alveolaire | postalveolaire | palatale | velaire | uvulaire | roulee
    contact: str     # ferme (l'air est bloqué) | proche (l'air frotte) | libre
    voix: bool       # la gorge vibre
    air: str         # bouche | nez


A = Articulation
ARTICULATIONS: dict[str, Articulation] = {
    # consonnes
    "p": A("fermees", "repos", "ferme", False, "bouche"),
    "b": A("fermees", "repos", "ferme", True, "bouche"),
    "m": A("fermees", "repos", "ferme", True, "nez"),
    "f": A("dents", "repos", "proche", False, "bouche"),
    "v": A("dents", "repos", "proche", True, "bouche"),
    "t": A("ouvertes", "alveolaire", "ferme", False, "bouche"),
    "d": A("ouvertes", "alveolaire", "ferme", True, "bouche"),
    "n": A("ouvertes", "alveolaire", "ferme", True, "nez"),
    "l": A("ouvertes", "alveolaire", "libre", True, "bouche"),
    "s": A("etirees", "alveolaire", "proche", False, "bouche"),
    "z": A("etirees", "alveolaire", "proche", True, "bouche"),
    "ʃ": A("arrondies", "postalveolaire", "proche", False, "bouche"),
    "ʒ": A("arrondies", "postalveolaire", "proche", True, "bouche"),
    "j": A("etirees", "palatale", "libre", True, "bouche"),
    "k": A("ouvertes", "velaire", "ferme", False, "bouche"),
    "g": A("ouvertes", "velaire", "ferme", True, "bouche"),
    "ʁ": A("ouvertes", "uvulaire", "proche", True, "bouche"),
    "r": A("ouvertes", "roulee", "proche", True, "bouche"),
    "w": A("arrondies", "velaire", "libre", True, "bouche"),
    # voyelles
    "a": A("ouvertes", "repos", "libre", True, "bouche"),
    "e": A("etirees", "palatale", "libre", True, "bouche"),
    "i": A("etirees", "palatale", "libre", True, "bouche"),
    "o": A("arrondies", "repos", "libre", True, "bouche"),
    "u": A("arrondies", "velaire", "libre", True, "bouche"),
    "y": A("arrondies", "palatale", "libre", True, "bouche"),
    "œ": A("arrondies", "repos", "libre", True, "bouche"),
}


def articulation(son: str | None) -> Articulation | None:
    if not son:
        return None
    return ARTICULATIONS.get(son.replace("~", "").replace("ː", ""))


# ---------------------------------------------------------------------------
# Phrases de guidage (seulement ce qui change)
# ---------------------------------------------------------------------------
_LEVRES = {
    "fermees": ("Ferme bien tes lèvres, puis ouvre-les d'un coup.",
                "أَغْلِقْ شَفَتَيْكَ جَيِّدًا، ثُمَّ اِفْتَحْهُمَا مَرَّةً وَاحِدَةً."),
    "arrondies": ("Arrondis et avance tes lèvres, comme pour faire un bisou.",
                  "دَوِّرْ شَفَتَيْكَ وَقَدِّمْهُمَا كَأَنَّكَ تُرْسِلُ قُبْلَةً."),
    "etirees": ("Étire tes lèvres, comme pour un grand sourire.",
                "اِبْتَسِمْ وَمُدَّ شَفَتَيْكَ."),
    "dents": ("Pose tes dents du haut sur ta lèvre du bas.",
              "ضَعْ أَسْنَانَكَ الْعُلْيَا عَلَى شَفَتِكَ السُّفْلَى."),
    "ouvertes": ("Ouvre la bouche, les lèvres bien détendues.",
                 "اِفْتَحْ فَمَكَ وَشَفَتَاكَ مُرْتَاحَتَانِ."),
}
_LANGUE = {
    "alveolaire": ("Pose le bout de ta langue juste derrière tes dents du haut.",
                   "ضَعْ طَرَفَ لِسَانِكَ خَلْفَ أَسْنَانِكَ الْعُلْيَا."),
    "postalveolaire": ("Recule un peu le bout de ta langue, derrière la petite bosse du palais.",
                       "أَرْجِعْ طَرَفَ لِسَانِكَ قَلِيلًا إِلَى الْخَلْفِ."),
    "palatale": ("Lève le milieu de ta langue vers le haut de ta bouche.",
                 "اِرْفَعْ وَسَطَ لِسَانِكَ نَحْوَ سَقْفِ فَمِكَ."),
    "velaire": ("Garde le bout de ta langue en bas, et lève l'arrière de ta langue vers le fond de la bouche.",
                "أَبْقِ طَرَفَ لِسَانِكَ إِلَى الْأَسْفَلِ، وَارْفَعْ مُؤَخَّرَتَهُ نَحْوَ آخِرِ الْفَمِ."),
    "uvulaire": ("Le son se fait tout au fond de la bouche : la pointe de ta langue reste en bas.",
                 "الصَّوْتُ يَخْرُجُ مِنْ أَقْصَى الْفَمِ: طَرَفُ لِسَانِكَ يَبْقَى إِلَى الْأَسْفَلِ."),
    "roulee": ("Fais vibrer le bout de ta langue derrière tes dents du haut, comme un petit moteur.",
               "اِجْعَلْ طَرَفَ لِسَانِكَ يَهْتَزُّ خَلْفَ أَسْنَانِكَ الْعُلْيَا كَمُحَرِّكٍ صَغِيرٍ."),
    "repos": ("Laisse ta langue tranquille, bien à plat au fond de ta bouche.",
              "اُتْرُكْ لِسَانَكَ مُسْتَرِيحًا فِي أَسْفَلِ فَمِكَ."),
}


_NOMS_FR = {"ʃ": "ch", "ʒ": "j", "ʁ": "r", "r": "r roulé", "j": "y", "w": "w", "a": "a", "e": "é", "i": "i",
            "o": "o", "u": "ou", "y": "u", "œ": "eu"}
_NOMS_AR = {"ʃ": "ش", "s": "س", "z": "ز", "ʒ": "ج", "k": "ك", "g": "ڨ", "r": "ر", "ʁ": "غ", "l": "ل", "t": "ت",
            "d": "د", "b": "ب", "f": "ف", "m": "م", "n": "ن", "j": "ي", "w": "و", "q": "ق", "h": "ه", "p": "پ",
            "v": "ڤ", "a": "ـَ", "i": "ـِ", "u": "ـُ"}


def nom_du_son(son: str | None, langue: str = "fr") -> str:
    """Le son écrit avec des lettres courantes (jamais l'alphabet phonétique pour l'enfant)."""
    if not son:
        return ""
    s = son.replace("~", "").replace("ː", "")
    return (_NOMS_FR if langue == "fr" else _NOMS_AR).get(s, s)


def consignes(attendu: str | None, entendu: str | None, langue: str = "fr") -> list[str]:
    """Une à trois phrases courtes : ce qu'il faut changer pour passer du son entendu au son attendu."""
    cible, fait = articulation(attendu), articulation(entendu)
    if cible is None:
        return []
    k = 0 if langue == "fr" else 1
    phrases: list[str] = []
    if fait is None or fait.langue != cible.langue:
        phrases.append(_LANGUE[cible.langue][k])
    if fait is None or fait.levres != cible.levres:
        phrases.append(_LEVRES[cible.levres][k])
    if fait is not None and fait.contact != cible.contact:
        if cible.contact == "proche" and fait.contact == "ferme":
            phrases.append(("Ne bloque pas l'air : laisse-le sortir longtemps, comme un serpent.",
                            "لَا تُوقِفِ الْهَوَاءَ: دَعْهُ يَخْرُجُ طَوِيلًا كَالثُّعْبَانِ.")[k])
        elif cible.contact == "ferme" and fait.contact == "proche":
            phrases.append(("Bloque l'air un instant, puis relâche-le d'un coup.",
                            "أَوْقِفِ الْهَوَاءَ لَحْظَةً، ثُمَّ أَطْلِقْهُ مَرَّةً وَاحِدَةً.")[k])
    if fait is not None and fait.voix != cible.voix:
        phrases.append(("Mets ta main sur ta gorge : elle doit vibrer.",
                        "ضَعْ يَدَكَ عَلَى حَلْقِكَ: يَجِبُ أَنْ يَهْتَزَّ.")[k] if cible.voix else
                       ("Ce son se fait sans vibrer : chuchote-le d'abord.",
                        "هَذَا الصَّوْتُ بِلَا اهْتِزَازٍ: قُلْهُ هَمْسًا أَوَّلًا.")[k])
    if fait is not None and fait.air != cible.air:
        phrases.append(("Laisse l'air passer par ton nez.", "دَعِ الْهَوَاءَ يَخْرُجُ مِنْ أَنْفِكَ.")[k]
                       if cible.air == "nez" else
                       ("L'air sort par la bouche, pas par le nez.", "الْهَوَاءُ يَخْرُجُ مِنَ الْفَمِ لَا مِنَ الْأَنْفِ.")[k])
    return phrases[:3]


# ---------------------------------------------------------------------------
# Dessin : formes de la langue et des lèvres (même structure de chemin -> animables)
# Vue de profil, visage tourné vers la GAUCHE. Repère 0..320 x 0..260.
# ---------------------------------------------------------------------------
# Langue : M racine  C dos  C corps  C pointe  C dessous  Z
_LANGUE_D = {
    "repos":          "M206 250 C204 215 196 168 176 150 C156 136 116 138 96 144 C88 146 82 148 78 150 C92 166 150 180 206 250 Z",
    "alveolaire":     "M206 250 C204 214 196 168 174 150 C152 136 116 128 98 112 C90 104 84 98 80 95 C86 130 150 178 206 250 Z",
    "alveolaire_proche": "M206 250 C204 214 196 168 174 150 C152 136 116 130 98 116 C90 110 84 104 80 101 C86 132 150 178 206 250 Z",
    "postalveolaire": "M206 250 C204 212 194 164 170 140 C150 122 120 112 104 108 C98 106 94 106 92 106 C98 140 152 180 206 250 Z",
    "palatale":       "M206 250 C204 210 192 150 164 116 C144 96 118 96 100 116 C90 128 82 140 78 146 C92 166 150 180 206 250 Z",
    "velaire":        "M206 250 C206 200 200 120 186 98 C174 88 150 110 120 130 C104 140 88 146 78 150 C92 168 150 180 206 250 Z",
    "uvulaire":       "M206 250 C208 214 206 150 198 130 C188 118 156 128 124 138 C106 144 90 148 78 151 C92 168 150 180 206 250 Z",
    "roulee":         "M206 250 C204 214 196 168 174 150 C152 136 116 130 98 115 C90 108 84 102 81 99 C86 132 150 178 206 250 Z",
}
# Lèvre du haut et lèvre du bas : M coin  C avant  C retour  Z
_LEVRE_HAUT = {
    "ouvertes":  "M66 90 C56 88 42 92 38 104 C46 108 58 106 66 102 Z",
    "fermees":   "M66 90 C54 88 38 100 36 118 C46 121 58 120 66 116 Z",
    "arrondies": "M66 90 C50 86 28 96 26 112 C34 116 52 114 66 108 Z",
    "etirees":   "M66 92 C60 92 52 96 50 102 C56 104 62 103 66 101 Z",
    "dents":     "M66 90 C56 88 42 92 40 100 C48 103 58 102 66 98 Z",
}
_LEVRE_BAS = {
    "ouvertes":  "M66 154 C56 156 40 152 38 140 C46 136 58 136 66 140 Z",
    "fermees":   "M66 148 C54 150 38 140 36 120 C46 117 58 118 66 122 Z",
    "arrondies": "M66 148 C50 152 28 142 26 128 C34 122 52 124 66 130 Z",
    "etirees":   "M66 148 C60 148 52 146 50 140 C56 138 62 138 66 140 Z",
    "dents":     "M66 148 C58 148 50 132 52 114 C58 108 64 108 68 112 Z",
}


def _cle_langue(a: "Articulation") -> str:
    if a.contact == "proche" and f"{a.langue}_proche" in _LANGUE_D:
        return f"{a.langue}_proche"
    return a.langue


COULEURS = {"fait": "#e0675f", "cible": "#2e9e5b"}


def _anim(attribut: str, debut: str, fin: str, duree: float = 4.0) -> str:
    """Reste sur « début », glisse vers « fin », reste, puis revient : en boucle."""
    return (f'<animate attributeName="{attribut}" dur="{duree}s" repeatCount="indefinite" '
            f'keyTimes="0;0.25;0.45;0.85;1" values="{debut};{debut};{fin};{fin};{debut}" '
            f'calcMode="spline" keySplines="0 0 1 1;.4 0 .2 1;0 0 1 1;.4 0 .2 1"/>')


def _clignote(visible_debut: bool, duree: float = 4.0) -> str:
    a, b = ("1", "0") if visible_debut else ("0", "1")
    return (f'<animate attributeName="opacity" dur="{duree}s" repeatCount="indefinite" '
            f'keyTimes="0;0.3;0.4;0.88;1" values="{a};{a};{b};{b};{a}"/>')


def svg_bouche(attendu: str, entendu: str | None = None, etiquettes: tuple[str, str] = ("", ""),
               fixe: str | None = None) -> str:
    """SVG animé : de la position du son entendu vers celle du son attendu.
    `fixe` = "fait" ou "cible" : dessine une seule position, sans animation (pour les tests/images)."""
    cible = articulation(attendu)
    fait = articulation(entendu) or articulation("a")      # oubli : on part de la bouche au repos
    if cible is None:
        return ""
    if fixe == "cible":
        fait = cible
    elif fixe == "fait":
        cible = fait

    def forme(table, cle_fait, cle_cible):
        a, b = table[cle_fait], table[cle_cible]
        return f'd="{a}">' + ("" if a == b or fixe else _anim("d", a, b))

    lab_fait, lab_cible = etiquettes
    vibre_cible, vibre_fait = cible.voix, fait.voix
    nez_cible, nez_fait = cible.air == "nez", fait.air == "nez"

    def groupe(dans_fait: bool, dans_cible: bool, contenu: str) -> str:
        if fixe:
            montre = dans_fait if fixe == "fait" else dans_cible
            return f"<g>{contenu}</g>" if montre else ""
        if dans_fait == dans_cible:
            return f"<g>{contenu}</g>" if dans_cible else ""
        return f'<g opacity="{1 if dans_fait else 0}">{_clignote(dans_fait)}{contenu}</g>'

    vibration = ('<g stroke="#7a5cff" stroke-width="2.5" fill="none" stroke-linecap="round">'
                 '<path d="M236 190 q6 -6 0 -12 q-6 -6 0 -12"/><path d="M248 194 q8 -8 0 -16 q-8 -8 0 -16"/>'
                 '<animateTransform attributeName="transform" type="translate" values="0 0;2 0;0 0" dur="0.15s" '
                 'repeatCount="indefinite"/></g>')
    souffle_nez = ('<g stroke="#4a90d9" stroke-width="2.5" fill="none" marker-end="url(#fleche)">'
                   '<path d="M42 74 C30 76 20 78 6 80"/></g>')
    souffle_bouche = ('<g stroke="#4a90d9" stroke-width="2.5" fill="none" marker-end="url(#fleche)">'
                      '<path d="M34 122 C24 122 16 122 4 122"/></g>')

    def titre(texte: str, couleur: str, visible_debut: bool | None) -> str:
        anime = "" if visible_debut is None else _clignote(visible_debut)
        opacite = "" if visible_debut is None else f' opacity="{1 if visible_debut else 0}"'
        return (f'<text x="160" y="22" text-anchor="middle" font-size="15" font-weight="700" '
                f'fill="{couleur}"{opacite}>{anime}{texte}</text>')

    if fixe == "fait":
        titres = titre(lab_fait, COULEURS["fait"], None)
    elif fixe == "cible":
        titres = titre(lab_cible, COULEURS["cible"], None)
    else:
        titres = titre(lab_fait, COULEURS["fait"], True) + titre(lab_cible, COULEURS["cible"], False)

    return f'''<svg viewBox="0 0 320 260" xmlns="http://www.w3.org/2000/svg" role="img"
  aria-label="Position de la langue et des lèvres" style="width:100%;max-width:420px;background:#fffaf5;border-radius:14px;font-family:system-ui,-apple-system,Segoe UI,Arial,sans-serif">
  <defs><marker id="fleche" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" markerHeight="5" orient="auto">
    <path d="M0 0 L10 5 L0 10 z" fill="#4a90d9"/></marker></defs>
  <!-- tête de profil (nez, bouche, menton, cou) -->
  <path d="M100 8 C80 14 68 30 64 46 C56 54 42 62 40 68 C44 74 54 76 60 80 C62 84 66 88 66 92 L66 152 C64 168 72 186 92 196 C118 210 150 222 166 258 L320 258 L320 8 Z"
        fill="#f6d9c4" stroke="#c99a7a" stroke-width="2"/>
  <!-- intérieur de la bouche et de la gorge -->
  <path d="M70 92 C78 84 92 80 104 82 C130 74 160 76 182 86 C198 94 208 112 214 140 L214 258 L198 258 C186 214 150 184 100 172 C84 168 74 162 70 152 Z"
        fill="#7d2e3a" opacity=".85"/>
  <!-- palais, voile du palais, luette -->
  <path d="M70 92 C78 84 92 80 104 82 C130 74 160 76 182 86 C192 92 198 100 202 112 C204 120 202 126 198 128"
        fill="none" stroke="#a0634f" stroke-width="3" stroke-linecap="round"/>
  <!-- dents -->
  <path d="M63 92 L75 92 L73 110 L65 110 Z" fill="#ffffff" stroke="#bbb"/>
  <path d="M63 152 L75 152 L73 136 L65 136 Z" fill="#ffffff" stroke="#bbb"/>
  <!-- langue -->
  <path fill="#ef8e9b" stroke="#c45a6a" stroke-width="2" {forme(_LANGUE_D, _cle_langue(fait), _cle_langue(cible))}</path>
  <!-- lèvres -->
  <path fill="#d8636f" stroke="#a8404c" stroke-width="1.5" {forme(_LEVRE_HAUT, fait.levres, cible.levres)}</path>
  <path fill="#d8636f" stroke="#a8404c" stroke-width="1.5" {forme(_LEVRE_BAS, fait.levres, cible.levres)}</path>
  <!-- voix (gorge qui vibre) et air -->
  {groupe(vibre_fait, vibre_cible, vibration)}
  {groupe(nez_fait, nez_cible, souffle_nez)}
  {groupe(not nez_fait, not nez_cible, souffle_bouche)}
  <text x="228" y="216" font-size="11" fill="#7a5cff">gorge</text>
  <rect x="0" y="0" width="320" height="34" fill="#fffaf5" opacity=".85"/>
  {titres}
</svg>'''

