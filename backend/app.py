"""Nutq — prototype Streamlit.

Lancer :  streamlit run app.py
Onglets :
  1. Mot      : l'enfant dit un mot, l'application repère l'erreur sur le son cible
  2. Phrase   : l'enfant lit une phrase, chaque mot est coloré
  3. Collecte : l'équipe enregistre des fichiers pour le test de faisabilité
"""
import csv
import hashlib
import re
from pathlib import Path

import streamlit as st

from nutq.analyse import analyser_mot, analyser_phrase
from nutq.bkt import ModeleEnfant
from nutq.jeu import COFFRES, EtatJeu
from nutq.suivi import Essai, Suivi, bilan_des_lettres, details_fautes, fautes_frequentes, maintenant
from nutq import camera, youtube
from nutq.bouche import articulation, consignes, nom_du_son, svg_bouche
from nutq.lettres import lettres_du_son, montrer
from nutq.lexique import charger, mots_du_son, phrases_du_son, sons_disponibles, syllabes_du_son
from nutq.phonetics import normaliser
from nutq.recognizer import (MODELES, ReconnaisseurPhonemes, en_wav, lire_audio, mesurer_voix, nettoyer,
                              pour_le_modele, voix_presente)
from nutq.voix import audio_du_texte

RACINE = Path(__file__).resolve().parent
DOSSIER_ENFANTS = RACINE / "data" / "enfants"
DOSSIER_ENREG = RACINE / "data" / "recordings"
# Chaque état a une couleur ET un soulignement différent, pour les enfants qui distinguent mal les couleurs.
# Ni marge ni bordure autour des lettres : elles couperaient l'écriture arabe attachée.
STYLES = {
    "juste": "color:#1b8a3a",
    "remplace": "color:#d97706;background:#d9770626;text-decoration:underline solid 4px",
    "oublie": "color:#c0262d;background:#c0262d1f;text-decoration:underline dotted 4px",
    "ajoute": "color:#8b5cf6;background:#8b5cf626;font-size:.6em;vertical-align:super",
    "incertain": "color:#7a7a7a;text-decoration:underline dashed 3px",
}

st.set_page_config(page_title="Nutq", page_icon="🗣️", layout="centered")


@st.cache_resource(show_spinner="Chargement du modèle de sons (première fois : téléchargement)…")
def _charger_modele(nom: str):
    """Chargé une seule fois, puis gardé en mémoire pour tous les enregistrements."""
    return ReconnaisseurPhonemes(nom)


def reconnaisseur(lang: str):
    """Chaque langue a son propre modèle (français : modèle spécialisé).
    Si le modèle spécialisé ne se charge pas, on revient au modèle multilingue."""
    nom = MODELES.get(lang, MODELES["ar"])
    try:
        return _charger_modele(nom)
    except Exception as exc:  # noqa: BLE001
        st.warning(f"Modèle {nom} indisponible ({exc.__class__.__name__}) : modèle multilingue utilisé.")
        return _charger_modele(MODELES["ar"])


def empreinte(audio) -> str:
    """Identifiant d'un enregistrement : le même après un redémarrage (contrairement à hash())."""
    return hashlib.sha1(audio.getvalue()).hexdigest()


def enfant(prenom: str) -> ModeleEnfant:
    DOSSIER_ENFANTS.mkdir(parents=True, exist_ok=True)
    chemin = DOSSIER_ENFANTS / f"{prenom}.json"
    return ModeleEnfant.charger(chemin) if chemin.exists() else ModeleEnfant(prenom)


def sauver(e: ModeleEnfant) -> None:
    e.sauver(DOSSIER_ENFANTS / f"{e.prenom}.json")


def jeu(prenom: str) -> EtatJeu:
    DOSSIER_ENFANTS.mkdir(parents=True, exist_ok=True)
    return EtatJeu.charger(DOSSIER_ENFANTS / f"{prenom}_jeu.json", prenom)


def recompenser(j: EtatJeu, n: int, empreinte: str) -> None:
    """Donne n étoiles (une seule fois par enregistrement) et fête les coffres ouverts."""
    nouveaux = j.gagner(n, empreinte)
    j.sauver(DOSSIER_ENFANTS / f"{j.prenom}_jeu.json")
    if n > 0:
        st.toast(f"+{n} ⭐")
    for _cid, nom, _seuil, icone in nouveaux:
        st.balloons()
        st.success(f"{icone} Tu as ouvert le **{nom}** !")


def video_modele(langue: str, son: str) -> None:
    """« Regarde comment on fait » : vidéo du modèle si elle est renseignée dans le lexique."""
    infos = charger(langue)["sons"][son]
    url = infos.get("video")
    if url:
        with st.expander("👀 Regarde comment on fait" if langue == "fr" else "👀 شَاهِدْ كَيْفَ نَقُولُهَا"):
            chemin = RACINE / url
            st.video(str(chemin) if chemin.exists() else url)
            if infos.get("video_source"):
                st.caption(f"Source : {infos['video_source']}")


def texte_dir(texte: str, langue: str, taille: int = 32) -> str:
    sens = "rtl" if langue == "ar" else "ltr"
    return f'<div dir="{sens}" style="font-size:{taille}px;line-height:1.6">{texte}</div>'


def bouton_ecouter(texte: str, langue: str, cle: str) -> None:
    """🔊 Fait lire le texte par la voix de l'application (arabe : voix tunisienne)."""
    if st.button("🔊 Écoute le modèle" if langue == "fr" else "🔊 اِسْتَمِعْ إِلَى النَّمُوذَجِ", key=cle):
        with st.spinner("..."):
            son = audio_du_texte(texte, langue)
        if son:
            st.audio(son, format="audio/mp3", autoplay=True)
        else:
            st.caption("Voix indisponible (vérifiez internet et la bibliothèque edge-tts).")


def micro_sans_traitement() -> None:
    """Demande au navigateur la voix BRUTE : sans réduction de bruit, ni annulation d'écho,
    ni volume automatique (activés par défaut, ils peuvent déformer les « s » et les « ch »)."""
    st.html("""<script>
    (() => {
      const md = navigator.mediaDevices;
      if (!md || md.nutqBrut) return;
      const ouvrir = md.getUserMedia.bind(md);
      md.getUserMedia = (c) => {
        if (!c || !c.audio) return ouvrir(c);
        const audio = typeof c.audio === "object" ? c.audio : {};
        const brut = {...c, audio: {...audio, echoCancellation: false, noiseSuppression: false, autoGainControl: false}};
        // Si le micro refuse la voix brute, on réessaie avec les réglages normaux au lieu d'échouer
        return ouvrir(brut).catch(() => ouvrir(c));
      };
      md.nutqBrut = true;
    })();
    </script>""", unsafe_allow_javascript=True)
    # Le navigateur n'ouvre le micro que sur localhost ou en HTTPS : sinon, « An error has occurred »
    from urllib.parse import urlparse
    url = str(getattr(st.context, "url", "") or "")
    if url.startswith("http://") and urlparse(url).hostname not in ("localhost", "127.0.0.1", "::1"):
        st.warning("🎙️ Le micro ne peut pas s'ouvrir à cette adresse. "
                   "Ouvrez l'application sur http://localhost:8501 puis autorisez le micro.")


def enregistrer(cle: str, max_secondes: int = 8, filmable: bool = True):
    """Micro du navigateur, sinon import de fichier.
    Fréquence native du micro (en général 48 kHz) : pleine qualité, sans forcer une fréquence
    que certains micros refusent (les 16 kHz par défaut coupent les aigus du « s »).
    Avec l'accord du parent et « Filmer la bouche » activé : caméra + micro, seule la bouche est filmée."""
    if filmable and globals().get("filmer"):
        return camera.camera_bouche(f"{cle}_camera", langue, max_secondes)
    if hasattr(st, "audio_input"):
        return st.audio_input("🎙️ Appuie et parle", sample_rate=None, key=cle)
    return st.file_uploader("Fichier audio", type=["wav", "mp3", "m4a", "ogg"], key=cle)


def ecouter(audio, langue: str, prenom: str, texte: str = ""):
    """Réduit le bruit de fond, puis retourne les sons entendus (None si personne n'a parlé)."""
    contenu = audio.getvalue()
    propre = nettoyer(contenu)
    rejouer(contenu, propre, langue)
    sons = []
    # La présence d'une voix se mesure sur l'enregistrement d'origine
    if voix_presente(*mesurer_voix(lire_audio(contenu)), niveau_habituel(prenom)):
        sons = reconnaisseur(langue).transcrire(pour_le_modele(propre, langue=langue, texte=texte))
    if not sons:
        st.info("Je n'ai pas entendu ta voix. Approche-toi du micro, appuie et parle." if langue == "fr"
                else "لَمْ أَسْمَعْ صَوْتَكَ. اِقْتَرِبْ مِنَ الْمِيكْرُوفُونِ، اِضْغَطْ وَتَكَلَّمْ.")
        return None
    return sons


def niveau_habituel(prenom: str) -> float | None:
    """Volume habituel de la voix de l'enfant, appris sur ses bonnes réponses de la session."""
    niveaux = sorted(st.session_state.get("niveaux_voix", {}).get(prenom, {}).values())
    return niveaux[len(niveaux) // 2] if niveaux else None


def retenir_niveau(prenom: str, audio) -> None:
    niveaux = st.session_state.setdefault("niveaux_voix", {}).setdefault(prenom, {})
    niveaux[empreinte(audio)] = mesurer_voix(lire_audio(audio.getvalue()))[0]


def rejouer(contenu: bytes, propre, langue: str) -> None:
    """La voix de l'enfant : l'enregistrement exact, et la version sans bruit que Nutq analyse."""
    st.caption("🎧 Ta voix (enregistrement original)" if langue == "fr" else "🎧 صَوْتُكَ (التَّسْجِيلُ الْأَصْلِيُّ)")
    st.audio(contenu, format="audio/wav")
    with st.expander("🔇 Ta voix avec moins de bruit (ce que Nutq analyse)" if langue == "fr"
                     else "🔇 صَوْتُكَ بِضَجِيجٍ أَقَلَّ (مَا يُحَلِّلُهُ نُطْق)"):
        st.audio(en_wav(propre), format="audio/wav")


# Écriture courante des sons, pour ne pas montrer d'alphabet phonétique à l'enfant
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


def lettre(symbole: str, langue: str) -> str:
    table = LETTRES[langue]
    n = normaliser(symbole, langue)
    return table.get(symbole) or table.get(n, n)


def ecrire_sons(sons: list[str], langue: str) -> str:
    """Écrit des sons entendus avec des lettres lisibles par l'enfant."""
    texte = ""
    for s in sons:
        l = lettre(s, langue)
        if langue == "ar" and l.startswith("ـ") and texte and "\u0621" <= texte[-1] <= "\u064A":
            l = l[1:]                       # harakat posée sur la lettre précédente
        texte += l
    return texte


def mot_en_couleurs(mot: str, api: list[str], fautes: list, langue: str, doutes: list = ()) -> str:
    """Le mot avec chaque erreur à sa place : lettres fausses, lettres oubliées, son en trop (+p)."""
    html = ""
    for m in montrer(mot, api, fautes, langue, doutes):
        texte = "+" + ecrire_sons(m.texte.split(), langue) if m.etat == "ajoute" else m.texte
        html += f'<span style="{STYLES[m.etat]}">{texte}</span>'
    return f"<b>{html}</b>"


def lettres_attendues(f, mot: str, api: list[str], langue: str) -> str:
    """En français, les lettres du mot lui-même (« eau ») ; en arabe, la lettre ou sa voyelle."""
    return (langue == "fr" and lettres_du_son(mot, api, f.position, langue)) or lettre(f.attendu, langue)


def message_faute(f, mot: str, api: list[str], langue: str) -> str:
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


SANS_CONSEIL = {"oubli du son", "son ajouté", "substitution"}    # le message dit déjà tout


def guider_bouche(faute, langue: str) -> None:
    """Phrase de guidage + animation 2D de la langue et des lèvres :
    de « ce que tu as fait » vers « ce qu'il faut faire »."""
    fr = langue == "fr"
    voulu, dit = nom_du_son(faute.attendu, langue), nom_du_son(faute.entendu, langue)
    if faute.entendu:
        etiquettes = (f"Ce que tu as fait : « {dit} »", f"Ce qu'il faut faire : « {voulu} »") if fr else \
                     (f"مَا قُلْتَهُ: « {dit} »", f"مَا يَجِبُ قَوْلُهُ: « {voulu} »")
    else:                                              # son oublié : on part de la bouche au repos
        etiquettes = ("Ta bouche au repos", f"Ce qu'il faut faire : « {voulu} »") if fr else \
                     ("فَمُكَ مُرْتَاحٌ", f"مَا يَجِبُ قَوْلُهُ: « {voulu} »")
    st.markdown(texte_dir(f"👄 <b>{'Pour bien dire' if fr else 'لِتَنْطِقَ جَيِّدًا'} « {voulu} »</b>", langue, 22),
                unsafe_allow_html=True)
    col_anim, col_texte = st.columns([3, 2])
    with col_anim:
        # SVG produit par notre code (jamais par l'utilisateur) : sûr à afficher dans un cadre
        dessin = (f'<div style="display:flex;justify-content:center">'
                  f'{svg_bouche(faute.attendu, faute.entendu, etiquettes)}</div>')
        if hasattr(st, "iframe"):
            st.iframe(dessin, height=330)
        else:                                          # anciennes versions de Streamlit
            import streamlit.components.v1 as components
            components.html(dessin, height=330)
    with col_texte:
        for i, phrase in enumerate(consignes(faute.attendu, faute.entendu, langue) or
                                   [faute.conseil_fr if fr else faute.conseil_ar], start=1):
            st.markdown(texte_dir(f"{i}. {phrase}", langue, 19), unsafe_allow_html=True)
        st.caption("En rouge : ce que tu as fait. En vert : ce qu'il faut faire. Regarde bien la langue et les lèvres."
                   if fr else "بِالْأَحْمَرِ: مَا قُلْتَهُ. بِالْأَخْضَرِ: مَا يَجِبُ قَوْلُهُ.")


def suggerer_youtube(faute, langue: str) -> bool:
    """📺 Après une erreur : la vidéo YouTube qui traite CETTE erreur, lue directement ici.
    Ne montre rien s'il n'y a pas de vidéo vraiment adaptée (renvoie False)."""
    entendu = faute.entendu if faute.entendu and faute.entendu != "-" else None
    v = youtube.suggestion(langue, faute.attendu, entendu)
    if v is None:
        return False
    fr = langue == "fr"
    a = nom_du_son(faute.attendu, langue)
    e = nom_du_son(entendu, langue) if entendu else None
    if v["precise"] and e:
        titre = (f"#### 📺 Tu as dit « {e} » au lieu de « {a} » : regarde cette vidéo" if fr
                 else f"#### 📺 قُلْتَ « {e} » بَدَلَ « {a} »: شَاهِدْ هَذَا الْفِيدْيُو")
    else:
        titre = f"#### 📺 Regarde comment bien dire « {a} »" if fr else f"#### 📺 شَاهِدْ كَيْفَ تَنْطِقُ « {a} »"
    st.markdown(titre)
    st.video(v["url"])
    st.caption(f"YouTube · {v['titre']}" + (" · choisie par l'orthophoniste" if v["choisie"] else "")
               + (" · à regarder avec un adulte" if fr else ""))
    return True


def afficher_retour(r, sons, mot: dict, langue: str) -> None:
    """Retour sur le mot ENTIER : bravo, « répète », ou les erreurs montrées dans le mot."""
    fr = langue == "fr"
    brut = [s.son for s in sons]
    st.caption("Entendu : /" + " ".join(r.entendu) + "/   —   attendu : /" + " ".join(mot["api"]) + "/"
               + ("" if brut == r.entendu else "   —   brut, avant vérification : /" + " ".join(brut) + "/"))

    if r.mot_reussi:
        st.success("Bravo ! Tout le mot est bien dit." if fr else "أَحْسَنْتَ! قُلْتَ الْكَلِمَةَ كُلَّهَا جَيِّدًا.")
        st.markdown(texte_dir(mot_en_couleurs(mot["mot"], mot["api"], [], langue), langue, 48), unsafe_allow_html=True)
    elif r.fautes:
        if r.autre_mot:
            st.warning("Je n'ai pas reconnu ce mot. Écoute le modèle 🔊, puis redis seulement ce mot, "
                       "près du micro." if fr else
                       "لَمْ أَتَعَرَّفْ عَلَى هَذِهِ الْكَلِمَةِ. اِسْتَمِعْ إِلَى النَّمُوذَجِ 🔊، "
                       "ثُمَّ قُلْ هَذِهِ الْكَلِمَةَ فَقَطْ قُرْبَ الْمِيكْرُوفُونِ.")
            st.markdown(texte_dir(mot["mot"], langue, 48), unsafe_allow_html=True)
            return
        else:
            st.warning("Presque ! Regarde où est l'erreur, puis redis tout le mot." if fr
                       else "اِقْتَرَبْتَ! اُنْظُرْ أَيْنَ الْخَطَأُ، ثُمَّ أَعِدِ الْكَلِمَةَ كُلَّهَا.")
        st.markdown(texte_dir(mot_en_couleurs(mot["mot"], mot["api"], r.fautes, langue), langue, 48),
                    unsafe_allow_html=True)
        for message in messages_fautes(r.fautes, mot["mot"], mot["api"], langue):
            st.markdown(texte_dir(message, langue, 20), unsafe_allow_html=True)
        # Un seul conseil à la fois : d'abord le son travaillé, sinon la première erreur
        conseils = sorted((f for f in r.fautes if f.type_erreur not in SANS_CONSEIL), key=lambda f: f is not r.erreur_cible)
        if conseils and not r.autre_mot:
            faute = conseils[0]
            st.markdown(texte_dir("💡 " + (faute.conseil_fr if fr else faute.conseil_ar), langue, 20),
                        unsafe_allow_html=True)
            if faute.attendu:
                suggerer_youtube(faute, langue)
            st.caption(f"Pour l'orthophoniste : {faute.type_erreur}")
        elif not r.autre_mot:
            # Pas de conseil écrit (le message dit déjà tout), mais une vidéo peut aider : son travaillé d'abord
            remplaces = sorted((f for f in r.fautes if f.attendu and f.operation != "ajout"),
                               key=lambda f: f is not r.erreur_cible)
            if remplaces:
                suggerer_youtube(remplaces[0], langue)
    elif r.doutes:
        flou = lettres_attendues(r.doutes[0], mot["mot"], mot["api"], langue)
        st.info(f"Je ne suis pas sûr d'avoir bien entendu « {flou} ». Redis le mot, s'il te plaît." if fr
                else f"لَسْتُ مُتَأَكِّدًا مِنْ « {flou} ». أَعِدِ الْكَلِمَةَ مِنْ فَضْلِكَ.")
        st.markdown(texte_dir(mot_en_couleurs(mot["mot"], mot["api"], [], langue, r.doutes), langue, 48),
                    unsafe_allow_html=True)
    else:
        messages = {
            "bruit": ("Il y a trop de bruit autour de toi : rapproche-toi du micro et dis seulement le mot.",
                      "هُنَاكَ ضَجِيجٌ كَثِيرٌ: اِقْتَرِبْ مِنَ الْمِيكْرُوفُونِ وَقُلِ الْكَلِمَةَ فَقَطْ."),
            "mot_non_reconnu": ("Je n'ai pas reconnu le mot. Écoute-le et redis-le tranquillement.",
                                "لَمْ أَتَعَرَّفْ عَلَى الْكَلِمَةِ. اِسْتَمِعْ وَأَعِدْهَا بِهُدُوءٍ."),
        }
        fr_msg, ar_msg = messages.get(r.raison, ("Je n'ai pas bien entendu, tu peux répéter ?",
                                                 "لَمْ أَسْمَعْ جَيِّدًا، أَعِدْ مِنْ فَضْلِكَ."))
        st.info(fr_msg if fr else ar_msg)


def mot_de_phrase(m, api: list[str], langue: str) -> tuple[str, str]:
    """(mot en couleurs, explication) pour un mot lu dans une phrase."""
    fr = langue == "fr"
    if m.statut == "mot_saute":
        return f'<b style="{STYLES["oublie"]}">{m.mot}</b>', "mot sauté" if fr else "كَلِمَةٌ مَنْسِيَّةٌ"
    if not m.fautes:
        return mot_en_couleurs(m.mot, api, [], langue, m.doutes), ""
    html = mot_en_couleurs(m.mot, api, m.fautes, langue)
    if m.statut == "erreur_lecture":
        return html, "mot mal lu (lecture)" if fr else "كَلِمَةٌ لَمْ تُقْرَأْ جَيِّدًا"
    return html, " ".join(messages_fautes(m.fautes, m.mot, api, langue))


def noter_essai(cle: str, langue: str, son: str, niveau: str, texte: str,
                resultat: str, fautes: list[str], entendu: str, audio=None,
                sons: list[str] | None = None, details: list[dict] | None = None) -> None:
    """Enregistre l'essai dans la séance en cours (une seule fois par enregistrement),
    avec la vidéo de la bouche s'il a été filmé."""
    notes = st.session_state.setdefault("essais_notes", set())
    if cle in notes:
        return
    notes.add(cle)
    if not seance.fichier:
        suivi.sauver(seance)                  # donne son nom à la séance avant d'y ranger la vidéo
    video = camera.sauver_video(DOSSIER_ENFANTS, prenom, seance.fichier, audio) if hasattr(audio, "video") else ""
    suivi.ajouter_essai(seance, Essai(maintenant(), langue, son, niveau, texte, resultat, fautes, entendu, video,
                                      sons or [], details or []))


def sons_et_details_phrase(r, mots: list[dict], langue: str) -> tuple[list[str], list[dict]]:
    """Les sons de toute la phrase, et chaque faute à sa place dans la phrase (pour le bilan des lettres)."""
    sons, details = [], []
    for m, attendu in zip(r.mots, mots):
        brut = [s for s in attendu["api"] if normaliser(s, langue)]
        if m.statut == "mot_saute":
            details.append({"position": len(sons), "longueur": len(brut), "operation": "saute", "mot": m.mot,
                            "attendu": None, "entendu": None, "type": "mot sauté"})
        else:
            details += details_fautes(m.fautes, len(sons), m.mot)
        sons += brut
    return sons, details


def date_lisible(iso: str) -> str:
    return f"{iso[8:10]}/{iso[5:7]}/{iso[:4]} à {iso[11:16]}" if len(iso) >= 16 else iso


# ---------------------------------------------------------------- barre latérale
filmer = False              # « Filmer la bouche » (barre latérale, avec l'accord du parent)
with st.sidebar:
    st.title("🗣️ Nutq")
    prenom = re.sub(r"[^\w-]+", "_", st.text_input("Prénom (pseudonyme)", "enfant_demo")).strip("_") or "enfant_demo"
    langue = st.radio("Langue", ["fr", "ar"], format_func=lambda l: "Français" if l == "fr" else "العربية")
    noms = {s: charger(langue)["sons"][s]["nom"] for s in sons_disponibles(langue)}
    son = st.selectbox("Son travaillé", list(noms), format_func=lambda s: f"{noms[s]}  /{s}/")
    e = enfant(prenom)
    st.caption(f"Niveau actuel pour /{son}/ : **{e.niveau_actuel(son)}**")

    # --- suivi de la visite (séance)
    suivi = Suivi(DOSSIER_ENFANTS, prenom)
    seances_ouvertes = st.session_state.setdefault("seances", {})
    if prenom not in seances_ouvertes:
        seances_ouvertes[prenom] = suivi.nouvelle_seance()
    seance = seances_ouvertes[prenom]
    derniere = suivi.derniere_terminee()
    if derniere:
        rd = derniere.resume()
        st.caption(f"📅 Dernière visite : {date_lisible(derniere.debut)} — "
                   f"{rd['essais']} essais, {round(100 * rd['taux'])} % réussis")
    st.caption(f"🟢 Séance en cours : {len(seance.essais)} essai(s), enregistrés au fur et à mesure")
    if st.button("🔚 Terminer la séance", type="primary", width="stretch"):
        resume = suivi.terminer(seance)
        del seances_ouvertes[prenom]
        st.session_state["fin_de_seance"] = (prenom, resume)
        st.rerun()
    j = jeu(prenom)
    zone_etoiles = st.empty()   # remplie à la fin, après les récompenses de ce tour

    # --- 🎥 vidéo de la bouche : seulement avec l'accord écrit du parent ou du tuteur
    st.divider()
    st.markdown("**🎥 Vidéo de la bouche**")
    accord_video = camera.accord(DOSSIER_ENFANTS, prenom)
    filmer = False
    if accord_video:
        filmer = st.toggle("Filmer la bouche pendant l'exercice", key=f"filmer_{prenom}")
        st.caption(f"Accord donné par {accord_video['donne_par'] or 'le parent'} le {date_lisible(accord_video['date'])}. "
                   "Seule la bouche est filmée ; les vidéos restent sur cet ordinateur.")
        if st.button("Retirer l'accord", key=f"retirer_accord_{prenom}"):
            camera.retirer_accord(DOSSIER_ENFANTS, prenom)
            st.session_state.pop(f"filmer_{prenom}", None)
            st.rerun()
    else:
        st.caption("Pour que l'orthophoniste revoie le mouvement de la bouche, l'enfant peut être filmé "
                   "(zone de la bouche seulement), avec l'accord écrit du parent ou du tuteur.")
        with st.popover("Enregistrer l'accord du parent"):
            qui = st.text_input("Nom du parent ou tuteur", key=f"accord_qui_{prenom}")
            ok = st.checkbox("Le parent ou tuteur a donné son accord écrit pour filmer la bouche de l'enfant "
                             "pendant les exercices. Les vidéos restent sur cet ordinateur et peuvent être "
                             "supprimées à tout moment.", key=f"accord_ok_{prenom}")
            if st.button("Valider l'accord", disabled=not (ok and qui.strip()), key=f"accord_valider_{prenom}"):
                camera.donner_accord(DOSSIER_ENFANTS, prenom, qui)
                st.rerun()
    st.caption("Données stockées uniquement sur cet ordinateur.")

micro_sans_traitement()
fin = st.session_state.pop("fin_de_seance", None)
if fin:
    qui, rs = fin
    if rs["essais"]:
        sons_vus = ", ".join(f"/{k.split(':', 1)[1]}/ {round(100 * v['taux'])} %" for k, v in rs["par_son"].items())
        st.success(f"✅ Séance de **{qui}** terminée et sauvegardée : {rs['essais']} essais, "
                   f"{round(100 * rs['taux'])} % réussis, {rs['duree_min']} min. Sons : {sons_vus}. "
                   "L'orthophoniste la retrouvera dans l'onglet « Suivi orthophoniste ».")
    else:
        st.info(f"Séance de {qui} fermée : aucun essai, rien n'a été enregistré.")

onglet_mot, onglet_phrase, onglet_tresor, onglet_suivi, onglet_collecte = st.tabs(
    ["Mot", "Phrase", "Mon trésor", "Suivi orthophoniste", "Collecte de tests"])

# ---------------------------------------------------------------- 1. mot
with onglet_mot:
    video_modele(langue, son)
    # Escalier de progression : d'abord les syllabes, puis les mots
    niveau = st.radio("Exercice", ["syllabe", "mot"], horizontal=True, key="niveau_exercice",
                      index=0 if e.niveau_actuel(son) in ("ecoute", "son", "syllabe") else 1,
                      format_func=lambda n: {"syllabe": "Syllabes", "mot": "Mots"}[n] if langue == "fr"
                      else {"syllabe": "مَقَاطِع", "mot": "كَلِمَات"}[n])
    mots = (syllabes_du_son(langue, son) if niveau == "syllabe" else []) or mots_du_son(langue, son)
    POSITIONS = {"debut": "début", "milieu": "milieu", "fin": "fin"}
    mot = st.selectbox("Syllabe" if niveau == "syllabe" else "Mot", mots, key=f"mot_choisi_{niveau}",
                       format_func=lambda m: m["mot"] + (f"   ({', '.join(POSITIONS[p] for p in m['position'])})"
                                                         if m.get("position") and langue == "fr" else ""))
    st.markdown(texte_dir(mot["mot"], langue, 48), unsafe_allow_html=True)
    bouton_ecouter(mot["mot"], langue, "ecouter_mot")
    # Clé propre à chaque mot : sinon l'ancien enregistrement reste et est jugé sur le nouveau mot
    audio = enregistrer(f"audio_mot_{langue}_{son}_{mot['mot']}")
    sons = ecouter(audio, langue, prenom, mot["mot"]) if audio is not None else None
    if sons is not None:
        r = analyser_mot(sons, mot["api"], son, langue, mot["mot"])
        afficher_retour(r, sons, mot, langue)
        noter_essai(f"mot:{empreinte(audio)}", langue, son, niveau, mot["mot"],
                    "reussi" if r.mot_reussi else ("faute" if r.fautes else "doute"),
                    [f.type_erreur for f in r.fautes], " ".join(r.entendu), audio,
                    [s for s in mot["api"] if normaliser(s, langue)], details_fautes(r.fautes, 0, mot["mot"]))

        # On ne met à jour le modèle de l'enfant qu'une fois par enregistrement
        if r.mot_reussi:
            recompenser(j, 1, f"mot:{empreinte(audio)}")
            retenir_niveau(prenom, audio)
        deja_vus = st.session_state.setdefault("deja_vus", set())
        if r.statut in ("correct", "erreur") and empreinte(audio) not in deja_vus:
            deja_vus.add(empreinte(audio))
            e.observer(f"art:{son}:{niveau}", r.statut == "correct")
            if r.mot_reussi or r.fautes:                       # dans le doute, on ne compte rien
                e.observer(f"lec:{langue}:{son}", r.mot_reussi)   # lecture : le mot entier
            sauver(e)

# ---------------------------------------------------------------- 2. phrase
with onglet_phrase:
    phrases = phrases_du_son(langue, son)
    ph = st.selectbox("Phrase", phrases, format_func=lambda p: p["texte"], key="phrase_choisie")
    st.markdown(texte_dir(ph["texte"], langue, 36), unsafe_allow_html=True)
    bouton_ecouter(ph["texte"], langue, "ecouter_phrase")
    audio = enregistrer(f"audio_phrase_{langue}_{son}_{ph['texte']}", max_secondes=20)
    sons = ecouter(audio, langue, prenom) if audio is not None else None
    if sons is not None:
        r = analyser_phrase(sons, ph["mots"], son, langue)
        lus = [mot_de_phrase(m, attendu["api"], langue) for m, attendu in zip(r.mots, ph["mots"])]
        st.markdown(texte_dir(" ".join(html for html, _ in lus), langue, 36), unsafe_allow_html=True)
        st.caption(f"{r.nb_corrects}/{len(r.mots)} mots bien lus")
        if any(m.doutes and not m.fautes for m in r.mots):
            st.caption("En gris : pas sûr d'avoir bien entendu." if langue == "fr"
                       else "بِالرَّمَادِيِّ: لَسْتُ مُتَأَكِّدًا مِمَّا سَمِعْتُ.")
        recompenser(j, r.nb_corrects, f"phrase:{empreinte(audio)}")
        fautes_phrase = [f.type_erreur for m in r.mots for f in m.fautes] + \
                        ["mot sauté" for m in r.mots if m.statut == "mot_saute"]
        noter_essai(f"phrase:{empreinte(audio)}", langue, son, "phrase", ph["texte"],
                    "reussi" if r.nb_corrects == len(r.mots) else ("faute" if fautes_phrase else "doute"),
                    fautes_phrase, " · ".join(" ".join(m.entendu) for m in r.mots), audio,
                    *sons_et_details_phrase(r, ph["mots"], langue))
        for m, (_, explication) in zip(r.mots, lus):
            if explication:
                st.markdown(texte_dir(f"<b>{m.mot}</b> : {explication}", langue, 18), unsafe_allow_html=True)
        st.caption("Entendu : /" + " · ".join(" ".join(m.entendu) or "—" for m in r.mots) + "/")

# ---------------------------------------------------------------- 3. trésor
with onglet_tresor:
    st.markdown(f"## ⭐ {j.etoiles} étoiles")
    colonnes = st.columns(len(COFFRES))
    for col, (cid, nom, seuil, icone) in zip(colonnes, COFFRES):
        with col:
            ouvert = cid in j.coffres
            st.markdown(f"<div style='text-align:center;font-size:48px;"
                        f"{'' if ouvert else 'filter:grayscale(1);opacity:.35'}'>{icone}</div>",
                        unsafe_allow_html=True)
            st.caption(f"{nom}<br>{'✅ ouvert' if ouvert else f'{seuil} ⭐'}", unsafe_allow_html=True)
    st.caption("Chaque bonne réponse rapporte une étoile. On ne perd jamais d'étoile.")

# ---------------------------------------------------------------- 4. suivi orthophoniste
with onglet_suivi:
    import pandas as pd

    patients = sorted({f.name[:-len("_suivi")] for f in DOSSIER_ENFANTS.glob("*_suivi") if f.is_dir()} | {prenom})
    patient = st.selectbox("Patient", patients, index=patients.index(prenom), key="patient_suivi")
    sv = Suivi(DOSSIER_ENFANTS, patient)
    toutes = [x for x in sv.seances() if x.essais]
    if not toutes:
        st.info("Aucune séance enregistrée pour ce patient. Les essais sont enregistrés dès le premier mot.")
    else:
        derniere_s = toutes[-1]
        c1, c2, c3 = st.columns(3)
        c1.metric("Séances", len(toutes))
        c2.metric("Dernière visite", date_lisible(derniere_s.debut)[:10])
        c3.metric("Réussite (dernière)", f"{round(100 * derniere_s.resume()['taux'])} %")

        # --- avec quelles lettres l'enfant a-t-il du mal ?
        def nom_lettre(sym: str | None, lg: str) -> str:
            return "—" if not sym else f"{lettre(sym, lg)} /{sym}/"

        bilan = bilan_des_lettres(toutes)
        if bilan:
            st.markdown("**🔤 Lettres difficiles** (toutes les séances ; une lettre compte chaque fois qu'elle est dans un mot dit)")
            difficiles = [b for b in bilan if b["fautes"]]
            if difficiles:
                st.bar_chart(pd.DataFrame({"lettre": [nom_lettre(b["son"], b["langue"]) for b in difficiles[:12]],
                                           "% de fautes": [100 - b["reussite"] for b in difficiles[:12]]}),
                             x="lettre", y="% de fautes", horizontal=True, sort="-% de fautes")
            st.dataframe(pd.DataFrame([{
                "lettre": nom_lettre(b["son"], b["langue"]), "langue": b["langue"].upper(),
                "dite": b["essais"], "fausse": b["fautes"], "réussite": f"{b['reussite']} %",
                "à la place, l'enfant dit": ", ".join(f"« {lettre(x, b['langue'])} » ×{n}" for x, n in b["a_la_place"][:3])
                                           + (f"{', ' if b['a_la_place'] else ''}oubliée ×{b['oublis']}" if b["oublis"] else ""),
                "mots concernés": ", ".join(b["mots"]),
                "évolution": f"{b['debut']} % → {b['fin']} %" if b["nb_seances"] > 1 else "1 séance",
            } for b in bilan]), hide_index=True, width="stretch")
        confusions = fautes_frequentes(toutes)
        if confusions:
            st.markdown("**❌ Fautes les plus fréquentes**")
            for c in confusions[:6]:
                a, e_ = lettre(c["attendu"], c["langue"]) if c["attendu"] else "", \
                        lettre(c["entendu"], c["langue"]) if c["entendu"] else ""
                quoi = (f"« {a} » oubliée" if c["operation"] == "oubli" else
                        f"« {e_} » ajouté" if c["operation"] == "ajout" else f"« {a} » dit « {e_} »")
                st.markdown(f"- {quoi} — **{c['fois']} fois** ({c['type']}) — mots : {', '.join(c['mots'])}")
        elif not bilan:
            st.caption("Le détail par lettre apparaîtra avec les prochains essais.")

        # progression par son, séance après séance
        def libelle_son(cle: str) -> str:
            """« fr:ʃ » -> « ch /ʃ/ FR » (pas de « : » : les graphiques l'interprètent comme un format)."""
            lg, sn = cle.split(":", 1)
            nom = charger(lg)["sons"].get(sn, {}).get("nom", sn)
            return f"{nom} /{sn}/ {lg.upper()}"

        prog = pd.DataFrame(sv.progression())
        if not prog.empty:
            prog["son"] = prog["son"].map(libelle_son)
        if not prog.empty and prog["seance"].nunique() > 1:
            st.markdown("**Progression par son (% d'essais réussis à chaque séance)**")
            st.line_chart(prog.pivot_table(index="seance", columns="son", values="taux"))

        # maîtrise estimée par le modèle de l'enfant (BKT)
        ep = enfant(patient)
        maitrises = [{"compétence": k, "maîtrise estimée": f"{round(100 * v)} %"}
                     for k, v in sorted(ep.maitrise.items())]
        if maitrises:
            with st.expander("Maîtrise estimée par compétence (modèle de l'enfant)"):
                st.dataframe(pd.DataFrame(maitrises), hide_index=True, width="stretch")

        st.markdown("**Séances** (la plus récente en premier)")
        for x in reversed(toutes):
            rs = x.resume()
            etat = " · fermée sans cliquer « Terminer »" if x.fermee_automatiquement else \
                   ("" if x.terminee else " · en cours")
            with st.expander(f"{date_lisible(x.debut)} — {rs['essais']} essais, "
                             f"{round(100 * rs['taux'])} % réussis, {rs['duree_min']} min{etat}"):
                par_son = pd.DataFrame([{"son": libelle_son(k), "réussis": v["reussis"], "essais": v["essais"],
                                         "taux": f"{round(100 * v['taux'])} %"} for k, v in rs["par_son"].items()])
                st.dataframe(par_son, hide_index=True, width="stretch")
                if rs["erreurs_frequentes"]:
                    st.markdown("Erreurs les plus fréquentes : " +
                                ", ".join(f"{t} ({n})" for t, n in rs["erreurs_frequentes"]))
                st.dataframe(pd.DataFrame([{"heure": es.heure[11:16], "niveau": es.niveau, "texte": es.texte,
                                            "résultat": es.resultat, "fautes": ", ".join(es.fautes),
                                            "entendu": es.entendu, "vidéo": "🎥" if es.video else ""}
                                           for es in x.essais]),
                             hide_index=True, width="stretch")
                filmes = [es for es in x.essais if camera.chemin_video(DOSSIER_ENFANTS, patient, es.video)]
                if filmes:
                    RES = {"reussi": "✅ réussi", "faute": "❌ faute", "doute": "❔ doute"}
                    es = st.selectbox(f"🎥 Revoir la bouche de l'enfant ({len(filmes)} essai(s) filmé(s))", filmes,
                                      key=f"video_{patient}_{x.fichier}",
                                      format_func=lambda v: f"{v.heure[11:16]} · {v.texte} · {RES.get(v.resultat, v.resultat)}"
                                                            + (f" · {', '.join(v.fautes)}" if v.fautes else ""))
                    chemin = camera.chemin_video(DOSSIER_ENFANTS, patient, es.video)
                    st.video(chemin.read_bytes(), format="video/mp4" if chemin.suffix == ".mp4" else "video/webm")
                    st.caption(f"Entendu : /{es.entendu}/")
                notes = st.text_area("Notes de l'orthophoniste", x.notes, key=f"notes_{patient}_{x.fichier}")
                if st.button("💾 Enregistrer les notes", key=f"btn_notes_{patient}_{x.fichier}"):
                    sv.modifier_notes(x.fichier, notes)
                    st.success("Notes enregistrées.")

        def en_texte(cle: str, v):
            """Une case du CSV : les fautes détaillées s'écrivent « ʃ→s (chat) », les listes avec des virgules."""
            if cle == "details":
                return "; ".join(f"{d.get('attendu') or '∅'}→{d.get('entendu') or '∅'} ({d.get('mot', '')})"
                                 if d.get("operation") != "saute" else f"mot sauté ({d.get('mot', '')})" for d in v)
            return " ".join(v) if cle == "sons" else (", ".join(map(str, v)) if isinstance(v, list) else v)

        tous_essais = pd.DataFrame([{"seance": x.debut, **{k: en_texte(k, v) for k, v in vars(es).items()}}
                                    for x in toutes for es in x.essais])
        nb_videos = sum(bool(es.video) for x in toutes for es in x.essais)
        if nb_videos:
            with st.popover(f"🗑️ Supprimer les {nb_videos} vidéo(s) de {patient}"):
                st.write("Les vidéos de la bouche de ce patient seront supprimées de cet ordinateur. "
                         "Les résultats des séances sont gardés.")
                if st.button("Supprimer définitivement", type="primary", key=f"suppr_videos_{patient}"):
                    n = camera.supprimer_videos(DOSSIER_ENFANTS, patient)
                    st.success(f"{n} vidéo(s) supprimée(s).")
        st.download_button("⬇️ Exporter tous les essais (CSV)", tous_essais.to_csv(index=False).encode("utf-8-sig"),
                           file_name=f"suivi_{patient}.csv", mime="text/csv")

    # vidéos YouTube proposées après une erreur : l'orthophoniste choisit et vérifie
    with st.expander("📺 Vidéos YouTube conseillées après une erreur"):
        st.caption("Collez le lien d'une vidéo que vous avez regardée et validée. Elle sera montrée à l'enfant "
                   "quand il fait cette erreur. Elle remplace la vidéo proposée par défaut.")
        cl, cs, ce = st.columns(3)
        lg_v = cl.selectbox("Langue", ["fr", "ar"], key="yt_langue",
                            format_func=lambda x: {"fr": "Français", "ar": "Arabe"}[x])
        sons_v = sons_disponibles(lg_v)
        son_v = cs.selectbox("Son attendu", sons_v, key="yt_son",
                             format_func=lambda x: f"{nom_du_son(x, lg_v)} /{x}/")
        AUTRES = {"fr": ["t", "d", "p", "θ"], "ar": ["w", "j", "ʁ", "θ", "d"]}
        choix_e = [None] + sorted((set(sons_v) | set(AUTRES[lg_v])) - {son_v})
        ent_v = ce.selectbox("Quand l'enfant dit à la place", choix_e, key="yt_entendu",
                             format_func=lambda x: "n'importe quelle erreur" if x is None
                             else f"{nom_du_son(x, lg_v)} /{x}/")
        actuelle = youtube.charger().get(lg_v, {}).get(youtube.cle(son_v, ent_v))
        defaut = youtube.suggestion(lg_v, son_v, ent_v)
        if actuelle:
            st.markdown(f"Vidéo choisie : [{actuelle.get('titre') or actuelle['url']}]({actuelle['url']})")
        elif defaut:
            st.markdown(f"Vidéo proposée par défaut : [{defaut['titre']}]({defaut['url']})")
        else:
            st.markdown("Aucune vidéo pour cette erreur : l'enfant ne verra que le conseil écrit.")
        url_v = st.text_input("Lien YouTube", key="yt_url", placeholder="https://www.youtube.com/watch?v=...")
        titre_v = st.text_input("Titre (facultatif)", key="yt_titre")
        b1, b2 = st.columns(2)
        if b1.button("💾 Enregistrer la vidéo", key="yt_sauver"):
            if youtube.enregistrer(lg_v, son_v, url_v, titre_v, entendu=ent_v):
                st.success("Vidéo enregistrée pour cette erreur.")
            else:
                st.error("Ce lien n'est pas un lien YouTube.")
        if actuelle and b2.button("🗑️ Retirer la vidéo", key="yt_retirer"):
            youtube.retirer(lg_v, son_v, entendu=ent_v)
            st.success("Vidéo retirée.")

# ---------------------------------------------------------------- 5. collecte
with onglet_collecte:
    st.write("Enregistrez des exemples **corrects** et **avec l'erreur imitée** pour le test de faisabilité.")
    textes = ([m["mot"] for m in syllabes_du_son(langue, son)] + [m["mot"] for m in mots_du_son(langue, son)]
              + [p["texte"] for p in phrases_du_son(langue, son)])
    texte = st.selectbox("Texte", textes, key="texte_collecte")
    typ = st.radio("Type", ["correct", "erreur"], horizontal=True)
    imite = st.text_input("Son prononcé à la place (ex. s, ch, t, l, p, d, gh, y, oubli)", "") if typ == "erreur" else ""
    auteur = st.text_input("Votre prénom (pour nommer le fichier)", "equipe")
    audio = enregistrer(f"audio_collecte_{langue}_{son}_{texte}", filmable=False)
    if audio is not None and st.button("💾 Enregistrer ce fichier"):
        DOSSIER_ENREG.mkdir(parents=True, exist_ok=True)
        base = re.sub(r"\W+", "_", f"{langue}_{noms[son]}_{texte}_{typ}_{auteur}", flags=re.UNICODE).strip("_")
        n = len(list(DOSSIER_ENREG.glob(base + "*.wav"))) + 1
        nom = f"{base}_{n}.wav"
        (DOSSIER_ENREG / nom).write_bytes(audio.getvalue())
        manifest = DOSSIER_ENREG / "manifest.csv"
        nouveau = not manifest.exists()
        with open(manifest, "a", newline="", encoding="utf-8") as f:
            w = csv.writer(f)
            if nouveau:
                w.writerow(["fichier", "langue", "son", "texte", "type", "son_imite"])
            w.writerow([nom, langue, son, texte, typ, imite])
        st.success(f"Enregistré : {nom}")


# ---------------------------------------------------------------- compteur d'étoiles (à jour)
with zone_etoiles.container():
    st.markdown(f"### ⭐ {j.etoiles} étoiles")
    suivant = j.prochain_coffre()
    if suivant:
        st.progress(j.progression(), text=f"Prochain : {suivant[3]} {suivant[1]} ({suivant[2]} ⭐)")
    else:
        st.success("Tous les coffres sont ouverts ! 🎉")
