"""Le retour montré à l'enfant après un essai, EXACTEMENT comme la première version (app.py, Streamlit) :
mêmes phrases, mêmes couleurs de lettres, même choix du conseil et de la vidéo YouTube.
app.py dessinait ce retour avec Streamlit ; ici il est renvoyé en JSON, et le site Spring le dessine.

Correspondance avec app.py : lettre, ecrire_sons, mot_en_couleurs (-> morceaux), lettres_attendues,
message_faute, messages_fautes, afficher_retour (-> retour_mot), mot_de_phrase et l'onglet Phrase (-> retour_phrase),
suggerer_youtube (-> choisir_video).
"""
from __future__ import annotations

from nutq import youtube
from nutq.analyse import Erreur, ResultatMot, ResultatPhrase
from nutq.bouche import nom_du_son
from nutq.lettres import lettres_du_son, montrer
from nutq.phonetics import normaliser

from .modeles import Morceau, MotAffiche, Retour, VideoConseil

# Écriture courante des sons, pour ne pas montrer d'alphabet phonétique à l'enfant (copié d'app.py)
LETTRES = {
    "fr": {"ʃ": "ch", "ʒ": "j", "ʁ": "r", "ɲ": "gn", "j": "ill", "w": "ou", "u": "ou", "y": "u", "ø": "eu", "œ": "eu",
           "ɔ": "o", "ɛ": "è", "e": "é", "ə": "e", "ɔ̃": "on", "ɑ̃": "an", "ɛ̃": "in", "œ̃": "un", "ɥ": "u", "tʃ": "tch"},
    "ar": {"ʃ": "ش", "s": "س", "k": "ك", "r": "ر", "l": "ل", "t": "ت", "b": "ب", "m": "م", "n": "ن", "d": "د",
           "f": "ف", "q": "ق", "ʒ": "ج", "z": "ز", "ħ": "ح", "ʕ": "ع", "h": "ه", "x": "خ", "ʁ": "غ", "ʔ": "ء",
           "sˤ": "ص", "tˤ": "ط", "dˤ": "ض", "θ": "ث", "ð": "ذ", "w": "و", "j": "ي",
           "a": "ـَ", "i": "ـِ", "u": "ـُ", "aː": "ا", "iː": "ي", "uː": "و",
           # sons qui n'existent pas en arabe standard : la lettre ou la voyelle la plus proche
           "e": "ـَ", "ɛ": "ـَ", "ə": "ـَ", "o": "ـُ", "ɔ": "ـُ", "y": "ـُ", "œ": "ـُ", "ø": "ـُ",
           "p": "پ", "v": "ڤ", "g": "ڨ", "ɲ": "ن"},
}

SANS_CONSEIL = {"oubli du son", "son ajouté", "substitution"}    # le message dit déjà tout

# Messages quand on n'a pas pu juger le mot (app.py, afficher_retour)
INCERTAIN = {
    "bruit": ("Il y a trop de bruit autour de toi : rapproche-toi du micro et dis seulement le mot.",
              "هُنَاكَ ضَجِيجٌ كَثِيرٌ: اِقْتَرِبْ مِنَ الْمِيكْرُوفُونِ وَقُلِ الْكَلِمَةَ فَقَطْ."),
    "mot_non_reconnu": ("Je n'ai pas reconnu le mot. Écoute-le et redis-le tranquillement.",
                        "لَمْ أَتَعَرَّفْ عَلَى الْكَلِمَةِ. اِسْتَمِعْ وَأَعِدْهَا بِهُدُوءٍ."),
}
PAS_BIEN_ENTENDU = ("Je n'ai pas bien entendu, tu peux répéter ?", "لَمْ أَسْمَعْ جَيِّدًا، أَعِدْ مِنْ فَضْلِكَ.")
# Personne n'a parlé (app.py, ecouter)
RIEN_ENTENDU = ("Je n'ai pas entendu ta voix. Approche-toi du micro, appuie et parle.",
                "لَمْ أَسْمَعْ صَوْتَكَ. اِقْتَرِبْ مِنَ الْمِيكْرُوفُونِ، اِضْغَطْ وَتَكَلَّمْ.")


def _t(langue: str, paire: tuple[str, str]) -> str:
    return paire[0] if langue == "fr" else paire[1]


def lettre(symbole: str, langue: str) -> str:
    table = LETTRES[langue]
    n = normaliser(symbole, langue)
    return table.get(symbole) or table.get(n, n)


def ecrire_sons(sons: list[str], langue: str) -> str:
    """Écrit des sons entendus avec des lettres lisibles par l'enfant."""
    texte = ""
    for s in sons:
        l = lettre(s, langue)
        if langue == "ar" and l.startswith("ـ") and texte and "ء" <= texte[-1] <= "ي":
            l = l[1:]                       # harakat posée sur la lettre précédente
        texte += l
    return texte


def morceaux(mot: str, api: list[str], fautes: list, langue: str, doutes: list = ()) -> list[Morceau]:
    """Le mot avec chaque erreur à sa place (mot_en_couleurs d'app.py) : le site met les couleurs."""
    sortie = []
    for m in montrer(mot, api, fautes, langue, doutes):
        texte = "+" + ecrire_sons(m.texte.split(), langue) if m.etat == "ajoute" else m.texte
        sortie.append(Morceau(etat=m.etat, texte=texte))
    return sortie


def lettres_attendues(f: Erreur, mot: str, api: list[str], langue: str) -> str:
    """En français, les lettres du mot lui-même (« eau ») ; en arabe, la lettre ou sa voyelle."""
    return (langue == "fr" and lettres_du_son(mot, api, f.position, langue)) or lettre(f.attendu, langue)


def message_faute(f: Erreur, mot: str, api: list[str], langue: str) -> str:
    """Une phrase simple : quoi, et où dans le mot."""
    if f.operation == "ajout":
        ajout = ecrire_sons(f.entendu.split(), langue)
        ou = "debut" if f.position < 0 else "fin" if f.position == len(api) - 1 else "milieu"
        if langue == "fr":
            return f"Tu as ajouté « {ajout} » " + {"debut": "au début.", "fin": "à la fin.", "milieu": "dans le mot."}[ou]
        return f"أَضَفْتَ « {ajout} » " + {"debut": "فِي الْأَوَّلِ.", "fin": "فِي الْآخِرِ.", "milieu": "دَاخِلَ الْكَلِمَةِ."}[ou]
    attendu = lettres_attendues(f, mot, api, langue)
    if f.operation == "oubli":
        return f"Tu as oublié « {attendu} »." if langue == "fr" else f"نَسِيتَ « {attendu} »."
    dit = lettre(f.entendu, langue)
    return (f"À la place de « {attendu} », j'ai entendu « {dit} »." if langue == "fr"
            else f"سَمِعْتُ « {dit} » بَدَلَ « {attendu} ».")


def messages_fautes(fautes: list, mot: str, api: list[str], langue: str) -> list[str]:
    """Un message par faute, sans répéter deux fois la même phrase (« cherche » dit « serse »)."""
    return list(dict.fromkeys(message_faute(f, mot, api, langue) for f in fautes))


def choisir_video(faute: Erreur, langue: str) -> tuple[VideoConseil | None, str]:
    """suggerer_youtube d'app.py : la vidéo qui traite CETTE erreur, et la phrase qui la présente.
    (None, "") s'il n'y a pas de vidéo vraiment adaptée."""
    entendu = faute.entendu if faute.entendu and faute.entendu != "-" else None
    v = youtube.suggestion(langue, faute.attendu, entendu)
    if v is None:
        return None, ""
    fr = langue == "fr"
    a = nom_du_son(faute.attendu, langue)
    e = nom_du_son(entendu, langue) if entendu else None
    if v["precise"] and e:
        intro = (f"📺 Tu as dit « {e} » au lieu de « {a} » : regarde cette vidéo" if fr
                 else f"📺 قُلْتَ « {e} » بَدَلَ « {a} »: شَاهِدْ هَذَا الْفِيدْيُو")
    else:
        intro = f"📺 Regarde comment bien dire « {a} »" if fr else f"📺 شَاهِدْ كَيْفَ تَنْطِقُ « {a} »"
    vid = youtube.id_video(v["url"])
    video = VideoConseil(idYoutube=vid, url=v["url"], urlIntegration=f"https://www.youtube-nocookie.com/embed/{vid}",
                         titre=v["titre"], son=faute.attendu, sonDit=entendu, precise=bool(v["precise"]),
                         choisieParOrthophoniste=bool(v["choisie"]))
    return video, intro


def rien_entendu(langue: str) -> Retour:
    """Personne n'a parlé : le site le montre sans rien compter."""
    return Retour(genre="rien", titre=_t(langue, RIEN_ENTENDU))


def statut_mot(r: ResultatMot) -> str:
    """ok : mot réussi ; erreur : au moins une faute (ou mot sauté) ; doute : on fait répéter, rien n'est compté."""
    if r.mot_reussi:
        return "ok"
    if r.fautes or r.statut == "mot_saute":
        return "erreur"
    return "doute"


def retour_mot(r: ResultatMot, brut: list[str], api: list[str], mot: str, langue: str
               ) -> tuple[Retour, VideoConseil | None]:
    """afficher_retour d'app.py, pour un mot seul (ou une syllabe). brut : les sons entendus avant vérification."""
    fr = langue == "fr"
    entendu = ("Entendu : /" + " ".join(r.entendu) + "/   —   attendu : /" + " ".join(api) + "/"
               + ("" if brut == r.entendu else "   —   brut, avant vérification : /" + " ".join(brut) + "/"))
    if r.mot_reussi:
        return Retour(genre="bravo", entendu=entendu,
                      titre="Bravo ! Tout le mot est bien dit." if fr else "أَحْسَنْتَ! قُلْتَ الْكَلِمَةَ كُلَّهَا جَيِّدًا.",
                      mots=[MotAffiche(mot=mot, morceaux=morceaux(mot, api, [], langue))]), None
    if r.fautes:
        if r.autre_mot:
            return Retour(genre="autre_mot", entendu=entendu,
                          titre="Je n'ai pas reconnu ce mot. Écoute le modèle 🔊, puis redis seulement ce mot, "
                                "près du micro." if fr else
                                "لَمْ أَتَعَرَّفْ عَلَى هَذِهِ الْكَلِمَةِ. اِسْتَمِعْ إِلَى النَّمُوذَجِ 🔊، "
                                "ثُمَّ قُلْ هَذِهِ الْكَلِمَةَ فَقَطْ قُرْبَ الْمِيكْرُوفُونِ.",
                          mots=[MotAffiche(mot=mot, morceaux=[Morceau(etat="neutre", texte=mot)])]), None
        retour = Retour(genre="presque", entendu=entendu,
                        titre="Presque ! Regarde où est l'erreur, puis redis tout le mot." if fr
                        else "اِقْتَرَبْتَ! اُنْظُرْ أَيْنَ الْخَطَأُ، ثُمَّ أَعِدِ الْكَلِمَةَ كُلَّهَا.",
                        mots=[MotAffiche(mot=mot, morceaux=morceaux(mot, api, r.fautes, langue))],
                        messages=messages_fautes(r.fautes, mot, api, langue))
        video = None
        # Un seul conseil à la fois : d'abord le son travaillé, sinon la première erreur
        conseils = sorted((f for f in r.fautes if f.type_erreur not in SANS_CONSEIL), key=lambda f: f is not r.erreur_cible)
        if conseils:
            faute = conseils[0]
            retour.conseil = "💡 " + (faute.conseil_fr if fr else faute.conseil_ar)
            retour.pourOrthophoniste = f"Pour l'orthophoniste : {faute.type_erreur}"
            if faute.attendu:
                video, retour.introVideo = choisir_video(faute, langue)
        else:
            # Pas de conseil écrit (le message dit déjà tout), mais une vidéo peut aider : son travaillé d'abord
            remplaces = sorted((f for f in r.fautes if f.attendu and f.operation != "ajout"),
                               key=lambda f: f is not r.erreur_cible)
            if remplaces:
                video, retour.introVideo = choisir_video(remplaces[0], langue)
        return retour, video
    if r.doutes:
        flou = lettres_attendues(r.doutes[0], mot, api, langue)
        return Retour(genre="doute", entendu=entendu,
                      titre=f"Je ne suis pas sûr d'avoir bien entendu « {flou} ». Redis le mot, s'il te plaît." if fr
                      else f"لَسْتُ مُتَأَكِّدًا مِنْ « {flou} ». أَعِدِ الْكَلِمَةَ مِنْ فَضْلِكَ.",
                      mots=[MotAffiche(mot=mot, morceaux=morceaux(mot, api, [], langue, r.doutes))]), None
    if langue == "ar" and r.raison == "mot_non_reconnu" and len(mot) == 2 and mot[1] in "َُِ":
        titre = f"لَمْ أَسْمَعِ الْمَقْطَعَ بِوُضُوحٍ. أَعِدْ «{mot}» بِصَوْتِ الْحَرْفِ مَعَ الْحَرَكَةِ."
        return Retour(genre="rien", entendu=entendu, titre=titre), None
    return Retour(genre="rien", entendu=entendu, titre=_t(langue, INCERTAIN.get(r.raison, PAS_BIEN_ENTENDU))), None


def _mot_de_phrase(m: ResultatMot, api: list[str], langue: str) -> MotAffiche:
    """mot_de_phrase d'app.py : le mot en couleurs, et son explication."""
    fr = langue == "fr"
    if m.statut == "mot_saute":
        return MotAffiche(mot=m.mot, morceaux=[Morceau(etat="oublie", texte=m.mot)],
                          explication="mot sauté" if fr else "كَلِمَةٌ مَنْسِيَّةٌ")
    if not m.fautes:
        return MotAffiche(mot=m.mot, morceaux=morceaux(m.mot, api, [], langue, m.doutes))
    if m.statut == "erreur_lecture":
        return MotAffiche(mot=m.mot, morceaux=morceaux(m.mot, api, m.fautes, langue),
                          explication="mot mal lu (lecture)" if fr else "كَلِمَةٌ لَمْ تُقْرَأْ جَيِّدًا")
    return MotAffiche(mot=m.mot, morceaux=morceaux(m.mot, api, m.fautes, langue),
                      explication=" ".join(messages_fautes(m.fautes, m.mot, api, langue)))


def retour_phrase(r: ResultatPhrase, mots_api: list[dict], langue: str) -> Retour:
    """L'onglet Phrase d'app.py : chaque mot en couleurs, « n/N mots bien lus », une explication par mot fautif.
    (app.py ne proposait pas de vidéo YouTube pour une phrase.)"""
    fr = langue == "fr"
    affiches = [_mot_de_phrase(m, attendu["api"], langue) for m, attendu in zip(r.mots, mots_api)]
    note = ""
    if any(m.doutes and not m.fautes for m in r.mots):
        note = "En gris : pas sûr d'avoir bien entendu." if fr else "بِالرَّمَادِيِّ: لَسْتُ مُتَأَكِّدًا مِمَّا سَمِعْتُ."
    return Retour(genre="phrase", titre=f"{r.nb_corrects}/{len(r.mots)} mots bien lus", mots=affiches,
                  messages=[f"{a.mot} : {a.explication}" for a in affiches if a.explication], noteGris=note,
                  entendu="Entendu : /" + " · ".join(" ".join(m.entendu) or "—" for m in r.mots) + "/")
