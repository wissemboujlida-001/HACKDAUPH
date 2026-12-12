"""Vidéo YouTube conseillée après une erreur de prononciation.

La vidéo est lue directement dans l'application (lecteur YouTube, jamais téléchargée, titre affiché).
On cherche la vidéo qui correspond à L'ERREUR PRÉCISE (son attendu -> son dit à la place), dans cet ordre :
1. choix de l'orthophoniste pour cette erreur précise, puis pour ce son ;
2. catalogue : vidéo de cette confusion précise (ex. ch -> s, ر -> غ, f -> v) ;
3. catalogue : vidéo qui apprend à produire le son attendu (seulement si elle porte vraiment sur ce son) ;
4. sinon AUCUNE vidéo : mieux vaut rien qu'une vidéo hors sujet.

Les vidéos choisies sont dans data/videos_youtube.json : {"fr": {"ʃ": {"url", "titre", "chaine"}}, "ar": {...}}.
"""
from __future__ import annotations

import json
import re
from pathlib import Path

from nutq.bouche import nom_du_son

FICHIER = Path(__file__).resolve().parent.parent / "data" / "videos_youtube.json"
_ID = re.compile(r"(?:v=|youtu\.be/|shorts/|embed/)([A-Za-z0-9_-]{11})")


def id_video(url: str) -> str | None:
    """Identifiant YouTube (11 caractères) d'un lien watch?v=, youtu.be/, shorts/ ou embed/."""
    m = _ID.search(url or "")
    if m:
        return m.group(1)
    return url if re.fullmatch(r"[A-Za-z0-9_-]{11}", url or "") else None


def charger(fichier: Path = FICHIER) -> dict:
    try:
        return json.loads(fichier.read_text(encoding="utf-8"))
    except (FileNotFoundError, json.JSONDecodeError):
        return {"fr": {}, "ar": {}}


def cle(son: str, entendu: str | None = None) -> str:
    """« ʃ » pour toutes les erreurs sur ce son, « ʃ>s » pour l'erreur précise ch dit s."""
    return f"{son}>{entendu}" if entendu else son


def enregistrer(langue: str, son: str, url: str, titre: str = "", chaine: str = "",
                fichier: Path = FICHIER, entendu: str | None = None) -> bool:
    """L'orthophoniste associe une vidéo vérifiée à un son (ou à une erreur précise). False si le lien n'est pas YouTube."""
    vid = id_video(url)
    if not vid:
        return False
    donnees = charger(fichier)
    donnees.setdefault(langue, {})[cle(son, entendu)] = {"url": f"https://www.youtube.com/watch?v={vid}",
                                           "titre": titre.strip(), "chaine": chaine.strip()}
    fichier.parent.mkdir(parents=True, exist_ok=True)
    tmp = fichier.with_suffix(".tmp")
    tmp.write_text(json.dumps(donnees, ensure_ascii=False, indent=2), encoding="utf-8")
    tmp.replace(fichier)
    return True


def retirer(langue: str, son: str, fichier: Path = FICHIER, entendu: str | None = None) -> None:
    donnees = charger(fichier)
    if donnees.get(langue, {}).pop(cle(son, entendu), None) is not None:
        fichier.write_text(json.dumps(donnees, ensure_ascii=False, indent=2), encoding="utf-8")


# Catalogue, relevé sur YouTube le 12/12/2026 (titres et descriptions) — à faire valider par l'orthophoniste.
# Clé (son attendu, son dit à la place) ; « * » = vidéo qui apprend à produire le son, pour une erreur sans vidéo précise.
# Une confusion n'a une vidéo QUE si une vidéo traite cette confusion-là.
_V = {
    # français
    "ch_prod":   ("nUu2udV0PKU", "Apprendre à prononcer le son « ch » à son enfant — conseils d'une orthophoniste"),
    "ch_s_conf": ("s0YmMIhw0pI", "Mon enfant articule bien mais se trompe encore entre CH/S et J/Z : comment l'aider ?"),
    "ch_j":      ("76Lg-6AhOkM", "Confusion des sons ch / j : jeu pour ne plus les confondre"),
    "s_prod":    ("zO6axKfRCSg", "Prononciation du son S : aider un enfant avec des difficultés d'articulation"),
    "s_z":       ("qYBM29nyGC4", "Les confusions de sons s / z"),
    "z_prod":    ("33N2hKTyssA", "Apprendre à prononcer le « Z » à son enfant"),
    "k_prod":    ("WHfpK33cwYk", "Apprendre à prononcer le « K » comme dans « café »"),
    "k_g":       ("Bawti5p9lxQ", "Les confusions c / g"),
    "r_prod":    ("JwIgnIglyh0", "Comment aider un enfant à prononcer le son R ? 3 trucs d'orthophoniste"),
    "f_prod":    ("pkMfGH9MTXc", "Orthophonie : comment faire le son F"),
    "v_prod":    ("QlcEE2byAfI", "Orthophonie : comment faire le son V"),
    "f_v":       ("KeFa89XYW4U", "Différence entre deux sons : f et v"),
    "p_b":       ("0EzalkYaiYI", "Confusions de sons p / b"),
    "t_d":       ("rkJQEPGV1As", "Les confusions de sons T / D : les travailler avec les alphas"),
    "b_d":       ("cX7wObHCcRg", "Astuces pour reconnaître le /b/ et le /d/"),
    # arabe
    "ش_prod":    ("7GkL0waniGk", "علاج نطق حرف الشين للأطفال — النطق الصحيح ومخرج الحرف"),
    "س_prod":    ("LthcduB6gt4", "التدريب على تصحيح نطق صوت السين"),
    "س_ث":       ("UA2vX7vrYJw", "علاج حرف السين (قلب السين ثاء) للأطفال"),
    "ر_prod":    ("tFlzE_QB-5o", "علاج اللدغة الرائية عملي — تصحيح نطق حرف الراء"),
    "ر_غ":       ("AiaqPT1yLI4", "علاج لدغة الراء (قلب الراء غين) للأطفال"),
    "ر_و":       ("Z6IRFJq6gpo", "علاج لدغة الراء (قلب الراء واو) للأطفال"),
    "ر_ل":       ("getsgRV8itg", "علاج لدغة الراء (قلب الراء لام) للأطفال"),
    "ر_ي":       ("OAEdpRIuh44", "علاج لدغة الراء (قلب الراء ياء) للأطفال"),
    "ك_prod":    ("j30MmVw0Mc4", "نشاط عملي لتعديل لدغة حرف الكاف"),
    "ك_جزرة":    ("kOsfzERqPyM", "طريقة الجزرة لنطق حرف الكاف"),          # choisie par l'équipe (12/12/2026)
    # 12/12/2026 : une vidéo pour chaque lettre du lexique (séances d'orthophonie / explication de l'articulation)
    "ب_prod":    ("4KI_AQDOnYo", "تعليم نطق حرف الباء مع الكلمات للأطفال"),
    "م_prod":    ("10AMWNsbm48", "حرف الميم — طريقة نطقه والنطق الصحيح بالفصحى"),
    "ل_prod":    ("vhCxW3xuZlA", "انطق حرف اللام بثلاث خطوات سهلة وعملية"),
    "ت_prod":    ("M2Zb2q6s9o4", "تعلم نطق حرف التاء مع الحركات القصيرة"),
    "ف_prod":    ("3cun6cRzxtc", "تعلم نطق حرف الفاء بصورة صحيحة"),
    "ف_ب":       ("AMX_08ffTqI", "علاج حرف الفاء (قلب الفاء باء) للأطفال"),
    "ن_prod":    ("h0R0XLtsBLE", "جلسة تخاطب لنطق حرف النون — شكل الفم وأعضاء النطق"),
    "ي_prod":    ("xE_M4CWdFGQ", "حرف الياء وطريقة لفظه الصحيحة مع الحركات والمدود"),
    "د_prod":    ("D7jn8yaMDXw", "تعلم نطق حرف الدال مع الحركات القصيرة"),
    "و_prod":    ("PykHv8ncsxo", "حرف الواو ونطقه مع الحركات والمدود"),
    "ه_prod":    ("yr-5HpgzhyU", "جلسة تخاطب لنطق حرف الهاء وطريقة تصحيحها"),
    "ق_prod":    ("mZNnOGYE5po", "تعليم الطفل النطق والمخرج الصحيح لحرف القاف"),
    "ع_prod":    ("UMlpNs7psH4", "ساعدي طفلك لنطق حرف العين بثلاث خطوات سهلة"),
    "خ_prod":    ("rGdBMULV_D8", "تخاطب: كيف يجعل الطفل ينطق حرف الخاء"),
    "ح_prod":    ("2PvxzdIT1LA", "تخاطب: كيف يجعل الطفل ينطق حرف الحاء"),
    "غ_prod":    ("X3cw783LEHg", "الفرق بين الخاء والغين — ننطق الحرف بالعربية"),
    "ث_prod":    ("kbF6W-81VF8", "انطقها صح — طريقة نطق حرف الثاء خطوة بخطوة"),
    "ذ_prod":    ("vI2jXfdUiz0", "الحروف اللثوية (ث ذ ظ): طرف اللسان بين الأسنان"),
    "ك_ت":       ("TUlJoEzftNk", "علاج قلب الكاف إلى تاء للأطفال"),
    "ل_ي":       ("hbTmKgbFh8c", "علاج حرف اللام (قلب اللام ياء) للأطفال"),
    "ز_prod":    ("_RwqaK72pfo", "النطق الصحيح لحرف الزاي للأطفال"),
    "ج_prod":    ("j6V8V5nFJgg", "تمارين لعلاج نطق حرف الجيم"),
    "ج_ت_د":     ("Lxp2rZ8E9LA", "علاج قلب حرف الجيم إلى تاء أو دال للأطفال"),
    "ف_ش":       ("k_aAqyLF0EQ", "علاج حرف الفاء (قلب الفاء شين) للأطفال"),
}
CATALOGUE: dict[str, dict[tuple[str, str], tuple[str, str]]] = {
    "fr": {
        ("ʃ", "s"): _V["ch_prod"], ("ʃ", "*"): _V["ch_prod"],
        ("s", "ʃ"): _V["ch_s_conf"], ("z", "ʒ"): _V["ch_s_conf"], ("ʒ", "z"): _V["ch_s_conf"],
        ("ʃ", "ʒ"): _V["ch_j"], ("ʒ", "ʃ"): _V["ch_j"],
        ("s", "z"): _V["s_z"], ("z", "s"): _V["s_z"],
        ("s", "*"): _V["s_prod"], ("z", "*"): _V["z_prod"],
        ("k", "t"): _V["k_prod"], ("k", "*"): _V["k_prod"],
        ("k", "g"): _V["k_g"], ("g", "k"): _V["k_g"],
        ("ʁ", "*"): _V["r_prod"],
        ("f", "v"): _V["f_v"], ("v", "f"): _V["f_v"],
        ("f", "*"): _V["f_prod"], ("v", "*"): _V["v_prod"],
        ("p", "b"): _V["p_b"], ("b", "p"): _V["p_b"],
        ("t", "d"): _V["t_d"], ("d", "t"): _V["t_d"],
        ("b", "d"): _V["b_d"], ("d", "b"): _V["b_d"],
    },
    "ar": {
        ("ʃ", "*"): _V["ش_prod"],
        ("s", "θ"): _V["س_ث"], ("s", "*"): _V["س_prod"],
        ("r", "ʁ"): _V["ر_غ"], ("r", "w"): _V["ر_و"], ("r", "l"): _V["ر_ل"], ("r", "j"): _V["ر_ي"],
        ("r", "*"): _V["ر_prod"],
        ("k", "t"): _V["ك_جزرة"], ("k", "*"): _V["ك_جزرة"],
        ("l", "j"): _V["ل_ي"], ("l", "*"): _V["ل_prod"],
        ("b", "*"): _V["ب_prod"], ("m", "*"): _V["م_prod"], ("t", "*"): _V["ت_prod"], ("n", "*"): _V["ن_prod"],
        ("j", "*"): _V["ي_prod"], ("d", "*"): _V["د_prod"], ("w", "*"): _V["و_prod"], ("h", "*"): _V["ه_prod"],
        ("q", "*"): _V["ق_prod"], ("ʕ", "*"): _V["ع_prod"], ("x", "*"): _V["خ_prod"], ("ħ", "*"): _V["ح_prod"], ("ʁ", "*"): _V["غ_prod"],
        ("θ", "*"): _V["ث_prod"], ("ð", "*"): _V["ذ_prod"],
        ("z", "*"): _V["ز_prod"],
        ("ʒ", "t"): _V["ج_ت_د"], ("ʒ", "d"): _V["ج_ت_د"], ("ʒ", "*"): _V["ج_prod"],
        ("f", "ʃ"): _V["ف_ش"], ("f", "b"): _V["ف_ب"], ("f", "*"): _V["ف_prod"],
    },
}


def suggestion(langue: str, attendu: str, entendu: str | None = None, fichier: Path = FICHIER) -> dict | None:
    """La vidéo qui correspond à l'erreur (attendu -> entendu), ou None s'il n'y en a pas de vraiment adaptée.
    {"url", "titre", "choisie": vidéo de l'orthophoniste, "precise": vidéo de cette confusion exacte}"""
    perso = charger(fichier).get(langue, {})
    for k, precise in ((cle(attendu, entendu), True), (cle(attendu), False)):
        if k in perso and id_video(perso[k].get("url", "")):
            return {"url": perso[k]["url"], "titre": perso[k].get("titre") or "vidéo YouTube",
                    "choisie": True, "precise": precise and bool(entendu)}
    cat = CATALOGUE.get(langue, {})
    for k, precise in (((attendu, entendu), True), ((attendu, "*"), False)):
        if entendu is None and precise:
            continue
        if k in cat:
            vid, titre = cat[k]
            return {"url": f"https://www.youtube.com/watch?v={vid}", "titre": titre,
                    "choisie": False, "precise": precise}
    return None
