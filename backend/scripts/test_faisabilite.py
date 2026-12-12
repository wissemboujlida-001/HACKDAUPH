"""TEST DE FAISABILITÉ (à lancer cette nuit).

Question : le modèle de phonèmes distingue-t-il le son correct du son erroné
(chat / sat, شَمْس / سَمْس...) sur vos voix ?

1. Enregistrez vos fichiers (.wav, .mp3, .m4a...) dans data/recordings/
   (le plus simple : l'onglet « Collecte de tests » de l'application).
2. Décrivez-les dans data/recordings/manifest.csv :
      fichier,langue,son,texte,type,son_imite
      fr_chat_ok_wissem.wav,fr,ʃ,chat,correct,
      fr_chat_s_wissem.wav,fr,ʃ,chat,erreur,s
      ar_shams_ok.wav,ar,ʃ,شَمْس,correct,
      ar_shams_s.wav,ar,ʃ,شَمْس,erreur,s
   - type = correct ou erreur
   - son_imite = le son prononcé à la place (s, t, l...) ou « oubli »
3. Lancez :  python scripts/test_faisabilite.py
"""
import csv
import sys
from collections import defaultdict
from pathlib import Path

RACINE = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(RACINE))

from nutq.analyse import analyser_mot, analyser_phrase  # noqa: E402
from nutq.lexique import charger  # noqa: E402
from nutq.phonetics import normaliser  # noqa: E402
from nutq.recognizer import MODELES, ReconnaisseurPhonemes, charger_audio  # noqa: E402

DOSSIER = RACINE / "data" / "recordings"

# Ce que l'équipe peut taper dans « son prononcé à la place » -> symbole phonétique
ALIAS = {"ch": "ʃ", "sh": "ʃ", "ش": "ʃ", "gh": "ʁ", "غ": "ʁ", "y": "j", "j": "ʒ",
         "r": "ʁ", "س": "s", "ت": "t", "ك": "k", "ل": "l", "ر": "r", "د": "d", "ب": "b", "ف": "f"}


def trouver(langue, son, texte):
    """Retourne ("mot", api) ou ("phrase", mots) depuis le lexique."""
    lex = charger(langue)["sons"]
    for infos in lex.values():
        for m in infos["mots"] + infos.get("syllabes", []):
            if m["mot"] == texte:
                return "mot", m["api"]
        for ph in infos["phrases"]:
            if ph["texte"] == texte:
                return "phrase", ph["mots"]
    raise KeyError(f"« {texte} » ({langue}) absent du lexique : ajoutez-le dans data/lexique_{langue}.json")


def main():
    manifest = DOSSIER / "manifest.csv"
    lignes = [l for l in csv.DictReader(open(manifest, encoding="utf-8")) if l.get("fichier")]
    if not lignes:
        print("Le manifest est vide : enregistrez d'abord des fichiers.")
        return
    modeles = {}

    def rec_pour(langue):
        if langue not in modeles:
            print(f"Chargement du modèle {MODELES[langue]} (premier lancement : téléchargement)...")
            modeles[langue] = ReconnaisseurPhonemes(MODELES[langue])
        return modeles[langue]

    stats = defaultdict(lambda: defaultdict(int))
    sorties = []
    for l in lignes:
        chemin = DOSSIER / l["fichier"]
        if not chemin.exists():
            print(f"⚠️  fichier manquant : {chemin.name}")
            continue
        langue, son, texte, typ = l["langue"], l["son"], l["texte"], l["type"].strip()
        sons = rec_pour(langue).transcrire(charger_audio(str(chemin)))
        entendu_txt = " ".join(s.son for s in sons)
        genre, attendu = trouver(langue, son, texte)

        # Comme dans l'application : c'est le mot ENTIER qui est jugé, pas seulement le son travaillé
        mots = [analyser_mot(sons, attendu, son, langue, texte)] if genre == "mot" \
            else analyser_phrase(sons, attendu, son, langue).mots
        mauvais = [m for m in mots if m.fautes or m.statut == "mot_saute"]
        statut = "erreur" if mauvais else "correct" if all(m.mot_reussi for m in mots) else "incertain"
        faute = next((m.erreur_cible for m in mauvais if m.erreur_cible), None) \
            or next((m.fautes[0] for m in mauvais if m.fautes), None)
        produit = faute and ("oubli" if faute.operation == "oubli" else faute.entendu)

        s = stats[langue]
        if typ == "correct":
            s["corrects"] += 1
            s["fausses_alertes"] += statut == "erreur"
            s["incertains_sur_corrects"] += statut == "incertain"
            verdict = {"correct": "✅", "erreur": "❌ fausse alerte", "incertain": "🟡 incertain"}[statut]
        else:
            s["erreurs"] += 1
            imite = (l.get("son_imite") or "").strip()
            imite_n = "oubli" if imite == "oubli" else normaliser(ALIAS.get(imite.lower(), imite), langue)
            if langue == "ar" and imite.lower() == "r":
                imite_n = "r"
            detecte = statut == "erreur"
            s["detectees"] += detecte
            s["bon_diagnostic"] += detecte and (not imite or produit == imite_n)
            s["incertains_sur_erreurs"] += statut == "incertain"
            verdict = ("✅ détectée" + (f" ({produit})" if produit else "")) if detecte else \
                      ("🟡 incertain" if statut == "incertain" else "❌ non détectée")
        print(f"{l['fichier']:<32} entendu : {entendu_txt:<28} → {verdict}")
        sorties.append({**l, "entendu": entendu_txt, "statut": statut, "produit": produit or ""})

    print("\n================ RÉSULTATS ================")
    for langue, s in stats.items():
        print(f"\n[{langue.upper()}]")
        if s["corrects"]:
            print(f"  Lectures correctes reconnues      : {s['corrects'] - s['fausses_alertes'] - s['incertains_sur_corrects']}/{s['corrects']}")
            print(f"  Fausses alertes (le plus grave)   : {s['fausses_alertes']}/{s['corrects']}")
        if s["erreurs"]:
            taux = s["detectees"] / s["erreurs"]
            print(f"  Erreurs détectées                 : {s['detectees']}/{s['erreurs']}  ({taux:.0%})")
            print(f"  Bon diagnostic du son produit     : {s['bon_diagnostic']}/{s['erreurs']}")
            ok = taux >= 0.7 and (not s["corrects"] or s["fausses_alertes"] / s["corrects"] <= 0.2)
            print("  VERDICT :", "✅ faisable" if ok else "⚠️  à réduire (garder les sons les mieux reconnus)")

    with open(DOSSIER / "resultats.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(sorties[0].keys()))
        w.writeheader()
        w.writerows(sorties)
    print(f"\nDétail enregistré dans {DOSSIER / 'resultats.csv'}")


if __name__ == "__main__":
    main()
