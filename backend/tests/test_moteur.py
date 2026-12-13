"""Tests du moteur SANS modèle audio : on simule ce que le modèle aurait entendu.
Lancer :  python -m pytest tests -q   (ou)   python tests/test_moteur.py
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from nutq.analyse import SonEntendu, analyser_mot, analyser_phrase
from nutq.bkt import ModeleEnfant
from nutq.crosscheck import conclure
from nutq.lexique import mots_contenant, phrases_du_son


def entendu(txt, proba=0.9):
    return [SonEntendu(s, proba) for s in txt.split()]


def test_mot_correct():
    r = analyser_mot(entendu("ʃ a"), ["ʃ", "a"], "ʃ", "fr", "chat")
    assert r.statut == "correct"


def test_ch_devient_s():
    r = analyser_mot(entendu("s a"), ["ʃ", "a"], "ʃ", "fr", "chat")
    assert r.statut == "erreur"
    assert r.erreur_cible.entendu == "s"
    assert "ch → s" in r.erreur_cible.type_erreur


def test_k_devient_t():
    r = analyser_mot(entendu("t a f e"), ["k", "a", "f", "e"], "k", "fr", "café")
    assert r.statut == "erreur"
    assert "antériorisation" in r.erreur_cible.type_erreur


def test_r_roule_accepte_en_francais():
    r = analyser_mot(entendu("r a"), ["ʁ", "a"], "ʁ", "fr", "rat")
    assert r.statut == "correct"


def test_r_devient_gh_en_arabe():
    r = analyser_mot(entendu("ʁ a m aː n"), ["r", "u", "m", "aː", "n"], "r", "ar", "رمان")
    assert r.statut == "erreur" and "غ" in r.erreur_cible.type_erreur


def test_voisement_b_p():
    r = analyser_mot(entendu("p ɔ l"), ["b", "ɔ", "l"], "b", "fr", "bol")
    assert r.statut == "erreur"
    assert r.erreur_cible.langue_seconde is False
    assert "voisement" in r.erreur_cible.type_erreur


def test_oubli():
    r = analyser_mot(entendu("a"), ["ʃ", "a"], "ʃ", "fr", "chat")
    assert r.statut == "erreur" and r.erreur_cible.operation == "oubli"


def test_faible_confiance_ne_corrige_pas():
    r = analyser_mot([SonEntendu("s", 0.4), SonEntendu("a", 0.9)], ["ʃ", "a"], "ʃ", "fr", "chat")
    assert r.statut == "incertain" and not r.fautes


def test_jim_tunisien_accepte():
    r = analyser_mot(entendu("ʒ a m a l"), ["dʒ", "a", "m", "a", "l"], "l", "ar", "جمل")
    assert r.statut == "correct"


def test_haraka_de_la_syllabe_arabe():
    from nutq.phonetics import normaliser

    def lecture(sons):
        return analyser_mot(entendu(sons), ["ʃ", "u"], "ʃ", "ar", "شُ")

    assert lecture("ʃ u5").mot_reussi
    assert lecture("ʃ ʊ").mot_reussi
    assert not lecture("ʃ i5").mot_reussi
    assert not lecture("s u5").mot_reussi
    assert not lecture("ʃ u5 l").mot_reussi
    assert lecture("ʃ").statut == "incertain"
    assert normaliser("iɛ5", "ar") == "iɛ5"
    assert normaliser("u5", "fr") == "u5"


def test_contexte_acoustique_des_syllabes_breves():
    import numpy as np
    from nutq.recognizer import pour_le_modele, SR, SR_MICRO

    onde = np.sin(2 * np.pi * 220 * np.arange(SR_MICRO // 2) / SR_MICRO).astype(np.float32)
    brut = pour_le_modele(onde, False)
    for texte in ("شُ", "شَ", "شِ"):
        entree = pour_le_modele(onde, False, langue="ar", texte=texte)
        np.testing.assert_array_equal(entree, np.pad(brut, SR // 5))
    np.testing.assert_array_equal(pour_le_modele(onde, False, langue="ar", texte="شَمْس"), brut)
    assert len(pour_le_modele(onde[:SR_MICRO // 20], False, langue="ar", texte="شُ")) < SR // 10


def test_phrase_son_et_mot_saute():
    ph = phrases_du_son("fr", "ʃ")[0]          # Le chat cherche la vache
    # l'enfant dit « le sa serse vache » en sautant « la »
    r = analyser_phrase(entendu("l ə s a s ɛ ʁ s v a ʃ"), ph["mots"], "ʃ", "fr")
    statuts = {m.mot: m.statut for m in r.mots}
    assert statuts["chat"] == "erreur"
    assert statuts["cherche"] == "erreur"
    assert statuts["vache"] == "correct"
    assert statuts["la"] == "mot_saute"


def test_test_croise():
    assert conclure("ʃ", "fr", "erreur", "correct") == "pas_articulation"
    assert conclure("ʃ", "fr", "erreur", "erreur") == "articulation_probable"
    assert conclure("p", "fr", "erreur", None) == "langue_seconde"
    assert conclure("ʃ", "fr", "erreur", "incertain") == "indetermine"
    assert len(mots_contenant("ar", "ʃ")) >= 3


def test_mot_entier():
    # Le « ch » est bon, mais le mot entier doit l'être aussi
    def fautes(dit, proba=0.9):
        r = analyser_mot(entendu(dit, proba), ["ʃ", "a", "p", "o"], "ʃ", "fr", "chapeau")
        assert proba < 0.55 or r.statut == "correct"
        return [(f.attendu, f.entendu) for f in r.fautes]
    assert fautes("ʃ a p") == [("o", None)]        # « chap »
    assert fautes("ʃ a t o") == [("p", "t")]       # « château »
    assert fautes("ʃ a p i") == [("o", "i")]       # « chapi »
    assert fautes("ʃ a p u") == [("o", "u")]       # « chapou »
    assert fautes("ʃ u t o") == [("a", "u"), ("p", "t")]      # « chouto » : deux erreurs
    assert fautes("ʃ a p o") == []
    assert fautes("ʃ ɛ p o") == []                 # voyelle proche : accent
    assert fautes("ʃ a t o", 0.4) == []            # son peu sûr


def test_doute_sur_un_autre_son():
    # « château » peu sûr : on n'accuse pas, mais on ne dit pas « Bravo » non plus
    r = analyser_mot([SonEntendu(s, 0.4 if s == "t" else 0.9) for s in "ʃ a t o".split()],
                     ["ʃ", "a", "p", "o"], "ʃ", "fr", "chapeau")
    assert not r.fautes and not r.mot_reussi and r.statut == "correct"
    assert [(d.attendu, d.entendu, d.position) for d in r.doutes] == [("p", "t", 2)]


def test_voyelle_nasale():
    r = analyser_mot(entendu("ʃ ɑ̃"), ["ʃ", "a"], "ʃ", "fr", "chat")                        # « chant »
    assert [(f.attendu, f.entendu, f.position) for f in r.fautes] == [("a", "ɑ̃", 1)] and r.entendu == ["ʃ", "ɑ̃"]
    ballon = ["b", "a", "l", "ɔ̃"]
    assert analyser_mot(entendu("b a l ɔ̃"), ballon, "b", "fr", "ballon").mot_reussi
    r = analyser_mot(entendu("b a l o"), ballon, "b", "fr", "ballon")                       # « ballot »
    assert [(f.attendu, f.entendu) for f in r.fautes] == [("ɔ̃", "o")]
    assert analyser_mot(entendu("b ʁ ɛ̃"), ["b", "ʁ", "œ̃"], "b", "fr", "brun").mot_reussi   # « brin » : courant
    assert analyser_mot(entendu("k ɛ̃ l b"), ["k", "a", "l", "b"], "k", "ar", "كلب").mot_reussi


def test_decodage_des_voyelles_nasales():
    import numpy as np
    from nutq.recognizer import decoder_ctc
    vocab = {0: "<pad>", 1: "ʃ", 2: "ɑ", 3: "\u0303", 4: "t"}
    probas = np.eye(5)[[0, 1, 0, 2, 0, 3, 0, 4, 3, 0]]             # ch, a, tilde (= « an »), t, tilde isolé
    sons = decoder_ctc(probas, vocab, 0, {"<pad>"})
    assert [s.son for s in sons] == ["ʃ", "ɑ̃", "t"] and sons[1].fin > sons[1].debut + 0.02


def test_mot_coupe_ou_remplace():
    chapeau = ["ʃ", "a", "p", "o"]
    r = analyser_mot(entendu("ʃ a t"), chapeau, "ʃ", "fr", "chapeau")      # la moitié du mot : on montre l'erreur
    assert [(f.attendu, f.entendu) for f in r.fautes] == [("p", "t"), ("o", None)] and not r.autre_mot
    r = analyser_mot(entendu("b u ʃ"), chapeau, "ʃ", "fr", "chapeau")      # « bouche » : un autre mot
    assert not r.mot_reussi and (r.autre_mot or r.raison == "mot_non_reconnu")


def test_son_travaille_deux_fois_dans_le_mot():
    api = ["k", "ɔ", "k"]
    for dit, position in (("t ɔ k", 0), ("k ɔ t", 2)):
        r = analyser_mot(entendu(dit), api, "k", "fr", "coq")
        assert r.statut == "erreur" and [f.position for f in r.fautes] == [position]
    r = analyser_mot(entendu("t ɔ t"), api, "k", "fr", "coq")
    assert [f.position for f in r.fautes] == [0, 2] and not r.autre_mot      # « tot » : c'est bien le mot « coq »
    assert analyser_mot(entendu("m a t i"), ["ʃ", "a", "p", "o"], "ʃ", "fr", "chapeau").autre_mot


def test_son_ajoute_avant_le_mot():
    def dire(txt):
        sons = [SonEntendu(s, 0.9, 0.1 + 0.1 * k, 0.14 + 0.1 * k) for k, s in enumerate(txt.split())]
        return analyser_mot(sons, ["ʃ", "a"], "ʃ", "fr", "chat")
    r = dire("a ʃ a")                                  # « achat »
    assert [(f.entendu, f.position) for f in r.fautes] == [("a", -1)] and r.entendu == ["a", "ʃ", "a"]
    assert dire("l ə ʃ a").mot_reussi                  # « le chat »


def test_entendu_ne_contredit_pas_le_verdict():
    def dire(*sons):
        return analyser_mot([SonEntendu(s, p) for s, p in sons], ["ʃ", "a"], "ʃ", "fr", "chat")
    r = dire(("ʃ", 0.99), ("w", 0.1), ("a", 0.95))     # « w » trop faible pour compter
    assert r.mot_reussi and r.entendu == ["ʃ", "a"]
    r = dire(("ʃ", 0.99), ("w", 0.9), ("a", 0.95))     # « choix »
    assert not r.mot_reussi and r.entendu == ["ʃ", "w", "a"]


def test_lettres_et_sons():
    from nutq.lettres import decouper
    from nutq.lexique import mots_du_son, sons_disponibles

    def coupe(mot, api, langue="fr"):
        return [g.lettres for g in decouper(mot, tuple(api.split()), langue)]
    assert coupe("chapeau", "ʃ a p o") == ["ch", "a", "p", "eau"]
    assert coupe("chat", "ʃ a") == ["ch", "a", "t"]                    # « t » muet
    for langue in ("fr", "ar"):                                        # tous les mots de l'application
        for son in sons_disponibles(langue):
            from nutq.lexique import phrases_du_son, syllabes_du_son
            tous = (mots_du_son(langue, son) + syllabes_du_son(langue, son)
                    + [x for p in phrases_du_son(langue, son) for x in p["mots"]])
            for m in tous:
                groupes = decouper(m["mot"], tuple(m["api"]), langue)
                assert "".join(g.lettres for g in groupes) == m["mot"]
                assert [k for g in groupes for k in g.sons] == list(range(len(m["api"]))), m["mot"]


def test_erreur_montree_dans_le_mot():
    from nutq.lettres import montrer

    def vue(dit, mot, api, langue="fr", son="ʃ"):
        r = analyser_mot(entendu(dit), api.split(), son, langue, mot)
        return [(m.texte, m.etat) for m in montrer(mot, api.split(), r.fautes, langue, r.doutes)]
    assert vue("ʃ a p o", "chapeau", "ʃ a p o") == [("chapeau", "juste")]
    assert vue("ʃ a t o", "chapeau", "ʃ a p o") == [("cha", "juste"), ("p", "remplace"), ("eau", "juste")]
    assert vue("ʃ a p", "chapeau", "ʃ a p o") == [("chap", "juste"), ("eau", "oublie")]
    assert vue("ʃ ɑ̃ p o", "chapeau", "ʃ a p o") == [("ch", "juste"), ("a", "remplace"), ("peau", "juste")]
    assert vue("ʃ a p", "chat", "ʃ a") == [("chat", "juste"), ("p", "ajoute")]
    assert vue("ʃ w a", "chat", "ʃ a") == [("ch", "juste"), ("w", "ajoute"), ("at", "juste")]
    assert vue("s a m s", "شَمْس", "ʃ a m s", "ar") == [("شَ", "remplace"), ("مْس", "juste")]
    # un « + » au milieu d'un mot arabe ne détache pas les lettres (liant invisible U+200D)
    milieu = vue("k a l d b", "كَلْب", "k a l b", "ar", "k")
    assert milieu == [("كَلْ\u200d", "juste"), ("d", "ajoute"), ("\u200dب", "juste")]


def test_preuve_dans_l_audio():
    import numpy as np
    from nutq.preuve import Ecoute

    def ecoute(p_t, p_p):                              # 12 trames : « a » puis « t » ou « p »
        probas = np.full((12, 4), 0.01)
        probas[:, 0] = 0.97                            # silence
        probas[2] = [0.02, 0.96, 0.01, 0.01]           # « a »
        probas[6] = [1 - p_t - p_p - 0.01, 0.01, p_t, p_p]
        sons = [SonEntendu("a", 0.96, 0.04, 0.06), SonEntendu("t", p_t, 0.12, 0.14)]
        return Ecoute(sons, probas, {0: "<pad>", 1: "a", 2: "t", 3: "p"}, 0, {"<pad>"}, 0.02)
    assert ecoute(0.90, 0.01).preuve(["a", "t"], ["a", "p"], 0, 0.24, "fr") > 3       # vraiment un « t »
    assert abs(ecoute(0.45, 0.45).preuve(["a", "t"], ["a", "p"], 0, 0.24, "fr")) < 0.1     # l'un ou l'autre
    # le même mot jugé avec l'audio : faute prouvée, puis pas de faute
    assert not analyser_mot(ecoute(0.90, 0.01), ["a", "p"], "p", "fr").mot_reussi
    assert analyser_mot(ecoute(0.45, 0.45), ["a", "p"], "p", "fr").mot_reussi


def test_reduction_de_bruit():
    import numpy as np
    from nutq.bruit import reduire_bruit
    sr = 48000
    rng = np.random.default_rng(0)
    t = np.arange(2 * sr) / sr
    parle = (t > 0.7) & (t < 1.3)
    voix = parle * sum(0.1 / h * np.sin(2 * np.pi * 220 * h * t) for h in range(1, 12))
    bruit = 0.004 * rng.standard_normal(len(t))

    def volume(x):
        return 10 * np.log10(np.mean(x ** 2) + 1e-20)
    propre = reduire_bruit((voix + bruit).astype(np.float32), sr)
    assert len(propre) == len(voix)                                                     # même durée
    silence = t < 0.5
    assert 5 < volume(bruit[silence]) - volume(propre[silence]) < 9                     # bruit plus faible
    assert abs(volume(propre[parle]) - volume((voix + bruit)[parle])) < 0.5             # même volume de voix
    assert volume((propre - voix)[parle]) < volume(voix[parle]) - 20                    # voix non déformée
    assert not np.any(reduire_bruit(np.zeros(sr, np.float32), sr))                      # micro coupé


def test_son_ajoute():
    def chat(*sons):   # (son, début, fin)
        r = analyser_mot([SonEntendu(s, 0.9, d, f) for s, d, f in sons], ["ʃ", "a"], "ʃ", "fr", "chat")
        assert r.statut == "correct"
        return [f.entendu for f in r.fautes]
    debut = [("ʃ", 0.1, 0.14), ("a", 0.2, 0.24)]
    assert chat(*debut) == []
    assert chat(*debut, ("p", 0.36, 0.4)) == ["p"]                         # « chap »
    assert chat(*debut, ("t", 0.36, 0.4), ("a", 0.46, 0.5)) == ["t a"]     # « chata »
    assert chat(*debut, ("ə", 0.3, 0.34)) == []                            # « e » final
    assert chat(*debut, ("p", 1.2, 1.24)) == []                            # après une pause : bruit
    assert chat(*debut, ("ʃ", 0.4, 0.44), ("a", 0.5, 0.54)) == []          # « chat chat »
    r = analyser_mot(entendu("ʃ a l p o"), ["ʃ", "a", "p", "o"], "ʃ", "fr", "chapeau")
    assert [f.entendu for f in r.fautes] == ["l"]                          # « chalpeau »


def test_son_ajoute_dans_une_phrase():
    ph = phrases_du_son("fr", "ʃ")[0]          # « Le chap cherche la vache »
    r = analyser_phrase(entendu("l ə ʃ a p ʃ ɛ ʁ ʃ l a v a ʃ"), ph["mots"], "ʃ", "fr")
    assert [m.mot for m in r.mots if not m.mot_reussi] == ["chat"]
    r = analyser_mot(entendu("s u k k a r"), ["s", "u", "k", "a", "r"], "s", "ar", "سُكَّر")
    assert r.mot_reussi


def test_son_ajoute_apres_le_premier_son():
    # « choix » pour « chat » : le « ch » est bon, c'est le « w » qui est en trop
    r = analyser_mot(entendu("ʃ w a"), ["ʃ", "a"], "ʃ", "fr", "chat")
    assert r.statut == "correct" and [f.entendu for f in r.fautes] == ["w"]
    # une vraie erreur sur le premier son reste une erreur
    assert analyser_mot(entendu("w a"), ["ʃ", "a"], "ʃ", "fr", "chat").statut == "erreur"
    assert analyser_mot(entendu("ə s a"), ["ʃ", "a"], "ʃ", "fr", "chat").erreur_cible.entendu == "s"


def test_confiance_selon_le_cas():
    def dire(*sons):
        return analyser_mot([SonEntendu(s, p) for s, p in sons], ["ʃ", "a"], "ʃ", "fr", "chat")
    # « choix » : « w » en trop, compté même entendu avec peu de confiance
    assert [f.entendu for f in dire(("ʃ", 0.99), ("w", 0.3), ("a", 0.95)).fautes] == ["w"]
    assert dire(("ʃ", 0.99), ("w", 0.1), ("a", 0.95)).mot_reussi      # presque rien : bruit
    # son cible reconnu juste : pas de « je n'ai pas bien entendu »
    assert dire(("ʃ", 0.4), ("a", 0.9)).mot_reussi
    # son cible entendu faux mais peu sûr : on fait répéter, on n'accuse pas
    assert dire(("s", 0.4), ("a", 0.9)).statut == "incertain"


def test_e_muet_accepte():
    r = analyser_mot(entendu("ʃ v a l"), ["ʃ", "ə", "v", "a", "l"], "ʃ", "fr", "cheval")
    assert r.mot_reussi


def test_mot_incomplet_en_arabe():
    api = ["k", "a", "l", "b"]
    assert not analyser_mot(entendu("k a l"), api, "k", "ar", "كلب").mot_reussi
    assert analyser_mot(entendu("k ɛ l b"), api, "k", "ar", "كلب").mot_reussi
    assert analyser_mot(entendu("k a l p"), api, "k", "ar", "كلب").mot_reussi   # ب dit « p »
    # tanwin non prononcé : « samīr » pour سَمِيرٌ
    tanwin = ["s", "a", "m", "iː", "r", "u", "n"]
    assert analyser_mot(entendu("s a m iː r"), tanwin, "s", "ar", "سَمِيرٌ").mot_reussi


def test_voix_ou_bruit():
    import numpy as np
    from nutq.recognizer import SR, mesurer_voix, voix_presente
    rng = np.random.default_rng(0)
    salle = rng.standard_normal(2 * SR) * 0.01
    voix = salle.copy()
    voix[SR // 2:SR] += 0.2 * np.sin(2 * np.pi * 200 * np.arange(SR - SR // 2) / SR)
    assert not voix_presente(*mesurer_voix(salle))             # bruit de la salle seul
    assert not voix_presente(*mesurer_voix(np.zeros(SR)))      # micro coupé
    assert voix_presente(*mesurer_voix(voix))
    niveau, contraste = mesurer_voix(voix)
    assert voix_presente(niveau - 8, contraste, niveau)        # l'enfant parle moins fort
    assert not voix_presente(niveau - 20, contraste, niveau)   # quelqu'un au fond de la salle


def test_bkt_progression():
    e = ModeleEnfant("test")
    for _ in range(8):
        e.observer("art:ʃ:ecoute", True)
    assert e.p("art:ʃ:ecoute") > 0.85
    assert e.niveau_actuel("ʃ") == "son"


def test_bruit_autour_du_mot():
    # cas réel : 6 s d'enregistrement avec du bruit autour
    bruit = "a f f a p e d ɪ n d ə b iː d iː s ɔ n h k a s f a n iː s ə ə"
    assert analyser_mot(entendu(bruit), ["ʃ", "a"], "ʃ", "fr", "chat").statut == "incertain"
    assert analyser_mot(entendu("ə m ʃ a d ə"), ["ʃ", "a"], "ʃ", "fr", "chat").statut == "correct"
    r = analyser_mot(entendu("ə m s a d ə"), ["ʃ", "a"], "ʃ", "fr", "chat")
    assert r.statut == "erreur" and r.erreur_cible.entendu == "s"


def test_voyelle_variante():
    # cas réel : le modèle écrit le « a » avec ʌ
    r = analyser_mot(entendu("s ʌ"), ["ʃ", "a"], "ʃ", "fr", "chat")
    assert r.statut == "erreur" and r.erreur_cible.entendu == "s"
    assert analyser_mot(entendu("ʃ ʌ"), ["ʃ", "a"], "ʃ", "fr", "chat").statut == "correct"


def test_jeu_etoiles_coffres():
    from nutq.jeu import EtatJeu
    j = EtatJeu("test")
    assert j.gagner(4, "a") == []
    assert j.gagner(1, "a") == []            # même enregistrement : pas de double récompense
    ouverts = j.gagner(1, "b")               # 5 étoiles -> coffre en bois
    assert [c[0] for c in ouverts] == ["bois"] and j.etoiles == 5
    assert j.gagner(0, "c") == [] and j.etoiles == 5   # une erreur ne retire rien
    j.gagner(10, "d")
    assert "bronze" in j.coffres and j.prochain_coffre()[0] == "argent"


if __name__ == "__main__":
    for nom, f in list(globals().items()):
        if nom.startswith("test_"):
            f()
            print("OK ", nom)


def test_lexique_elargi():
    from nutq.lexique import mots_du_son, phrases_du_son, sons_disponibles, syllabes_du_son
    assert len(sons_disponibles("fr")) >= 11 and len(sons_disponibles("ar")) >= 10
    for langue in ("fr", "ar"):
        for son in sons_disponibles(langue):
            assert len(syllabes_du_son(langue, son)) >= 8, (langue, son)
            assert len(mots_du_son(langue, son)) >= 6, (langue, son)
            assert len(phrases_du_son(langue, son)) >= 2, (langue, son)
            for m in mots_du_son(langue, son):          # le son travaillé est bien dans le mot
                assert m["position"], (langue, son, m["mot"])


def test_suivi_des_seances(tmp_path):
    from nutq.suivi import Essai, Suivi, maintenant
    sv = Suivi(tmp_path, "sami")
    s = sv.nouvelle_seance()
    sv.ajouter_essai(s, Essai(maintenant(), "fr", "ʃ", "mot", "chat", "reussi"))
    sv.ajouter_essai(s, Essai(maintenant(), "fr", "ʃ", "mot", "vache", "faute", ["ch → s"], "v a s"))
    assert len(sv.seances()) == 1 and not sv.seances()[0].terminee      # sauvegardé dès chaque essai
    r = sv.terminer(s)
    assert r["essais"] == 2 and r["reussis"] == 1 and r["erreurs_frequentes"] == [("ch → s", 1)]
    assert sv.derniere_terminee().terminee
    # visite suivante : la séance oubliée ouverte est clôturée automatiquement
    s2 = sv.nouvelle_seance()
    sv.ajouter_essai(s2, Essai(maintenant(), "fr", "s", "syllabe", "sa", "reussi"))
    s3 = sv.nouvelle_seance()                                             # navigateur fermé puis rouvert
    assert all(x.terminee for x in sv.seances())
    assert sv.seances()[-1].fermee_automatiquement
    sv.modifier_notes(sv.seances()[0].fichier, "progrès sur ch")
    assert sv.seances()[0].notes == "progrès sur ch"
    assert {l["son"] for l in sv.progression()} == {"fr:ʃ", "fr:s"}
    assert sv.terminer(s3)["essais"] == 0 and len(sv.seances()) == 2      # séance vide : pas gardée


def test_bouche_animation_et_consignes():
    import re
    from nutq import bouche
    from nutq.lexique import sons_disponibles
    # toutes les formes d'une même partie ont la même structure : l'animation peut passer de l'une à l'autre
    for table in (bouche._LANGUE_D, bouche._LEVRE_HAUT, bouche._LEVRE_BAS):
        assert len({(tuple(re.findall(r"[MCZ]", v)), len(re.findall(r"-?\d+", v))) for v in table.values()}) == 1
    # chaque son travaillé dans l'application a une position de bouche
    for langue in ("fr", "ar"):
        for son in sons_disponibles(langue):
            assert bouche.articulation(son) is not None, (langue, son)
    assert bouche.consignes("ʃ", "s")[0].startswith("Recule")                 # ch dit « s »
    assert any("lèvres" in c for c in bouche.consignes("ʃ", "s"))
    assert bouche.consignes("b", "p") == ["Mets ta main sur ta gorge : elle doit vibrer."]
    assert not any("serpent" in c for c in bouche.consignes("ʁ", "l"))       # l n'arrête pas l'air
    assert bouche.consignes("k", None)                                         # son oublié : on guide quand même
    svg = bouche.svg_bouche("ʃ", "s", ("fait", "cible"))
    assert svg.count("<animate ") >= 3 and "fait" in svg and "cible" in svg
    assert bouche.nom_du_son("ʃ") == "ch" and bouche.nom_du_son("ʃ", "ar") == "ش"



def test_video_youtube(tmp_path):
    from nutq import youtube
    f = tmp_path / "videos.json"
    assert youtube.id_video("https://www.youtube.com/watch?v=abcdefghijk&t=3") == "abcdefghijk"
    assert youtube.id_video("https://youtu.be/abcdefghijk") == "abcdefghijk"
    assert youtube.id_video("https://exemple.com/video") is None
    for sons in youtube.CATALOGUE.values():                           # tous les identifiants sont valides
        for vid, _ in sons.values():
            assert youtube.id_video(vid) == vid

    def video(lg, a, e=None):
        v = youtube.suggestion(lg, a, e, fichier=f)
        return v and v["url"][-11:]
    # la vidéo correspond à l'erreur précise
    assert video("fr", "ʃ", "s") == "nUu2udV0PKU"                    # ch dit s : produire le ch
    assert video("fr", "s", "ʃ") == "s0YmMIhw0pI"                    # s dit ch : confusion CH/S
    assert video("fr", "s", "z") == video("fr", "z", "s") == "qYBM29nyGC4"
    assert video("fr", "f", "v") == "KeFa89XYW4U"
    assert video("fr", "p", "b") == "0EzalkYaiYI"
    assert video("ar", "r", "ʁ") == "AiaqPT1yLI4"                    # ر dit غ
    assert video("ar", "r", "l") == "getsgRV8itg"                    # ر dit ل
    assert video("ar", "k", "t") == video("ar", "k", "w") == "kOsfzERqPyM"   # ك : méthode de la carotte
    assert youtube.suggestion("ar", "r", "l", fichier=f)["precise"]
    # pas de vidéo hors sujet : rien plutôt qu'une vidéo qui parle d'une autre erreur
    assert video("ar", "f", "b") == "AMX_08ffTqI"                    # ف dit ب : sa propre vidéo (pas celle de ف→ش)
    assert video("ar", "l", "n") == "vhCxW3xuZlA"                    # ل dit ن : vidéo générale du ل (pas celle de ل→ي)
    assert video("ar", "ħ", "h") == "2PvxzdIT1LA"                    # ح
    assert video("ar", "ʔ", "a") is None                             # ء : pas de vidéo, on n'en montre pas une autre
    assert video("fr", "l", "j") is None and video("fr", "a", "e") is None
    assert video("ar", "s", "ʃ") == "LthcduB6gt4" and not youtube.suggestion("ar", "s", "ʃ", fichier=f)["precise"]
    # le choix de l'orthophoniste passe avant : d'abord pour l'erreur précise, puis pour le son
    assert not youtube.enregistrer("fr", "ʃ", "pas un lien", fichier=f)
    assert youtube.enregistrer("fr", "ʃ", "https://youtu.be/aaaaaaaaaaa", fichier=f)
    assert youtube.enregistrer("fr", "ʃ", "https://youtu.be/bbbbbbbbbbb", fichier=f, entendu="s")
    assert video("fr", "ʃ", "s") == "bbbbbbbbbbb" and video("fr", "ʃ", "ʒ") == "aaaaaaaaaaa"
    youtube.retirer("fr", "ʃ", fichier=f, entendu="s")
    assert video("fr", "ʃ", "s") == "aaaaaaaaaaa"


def _ecoute_simulee(trames: list[dict], sons_decodes: list[tuple[str, int, int]]):
    """Fausse sortie du modèle : une trame = {son: probabilité} (le reste va au silence)."""
    import numpy as np
    from nutq.analyse import SonEntendu
    from nutq.preuve import Ecoute
    vocab = ["<pad>", "ʃ", "a", "p", "t", "o", "s", "k", "b"]
    probas = np.zeros((len(trames), len(vocab)))
    for t, trame in enumerate(trames):
        for son, pr in trame.items():
            probas[t, vocab.index(son)] = pr
        probas[t, 0] = 1 - sum(trame.values())
    sons = [SonEntendu(s, 0.95, d * 0.02, f * 0.02) for s, d, f in sons_decodes]
    return Ecoute(sons, probas, dict(enumerate(vocab)), 0, set(), 0.02)


def test_un_autre_son_dit_n_est_pas_un_oubli():
    """« chateau » pour « chapeau », mais le décodage n'a pas écrit le « t » : on annonce t à la place de p."""
    from nutq.analyse import analyser_mot
    debut = [{"ʃ": .9}, {"ʃ": .9}, {}, {"a": .9}, {"a": .9}, {}]
    fin = [{}, {"o": .9}, {"o": .9}, {}]
    decodes = [("ʃ", 0, 2), ("a", 3, 5), ("o", 9, 11)]
    # l'enfant a dit « t » : le modèle hésite avec le silence et le décodage le perd, mais « p » est exclu
    dit_t = _ecoute_simulee(debut + [{"t": .4, "p": .005}, {"t": .4, "p": .005}, {}] + fin, decodes)
    res = analyser_mot(dit_t, ["ʃ", "a", "p", "o"], "ʃ", "fr", "chapeau")
    assert [(e.operation, e.attendu, e.entendu) for e in res.fautes] == [("substitution", "p", "t")]
    # vrai oubli : rien n'a été dit entre « a » et « o »
    rien = _ecoute_simulee(debut + [{"t": .005, "p": .005}, {"t": .005, "p": .005}, {}] + fin, decodes)
    res = analyser_mot(rien, ["ʃ", "a", "p", "o"], "ʃ", "fr", "chapeau")
    assert [(e.operation, e.attendu) for e in res.fautes] == [("oubli", "p")]


def test_consonne_inconnue_au_bord_du_mot_reste_un_remplacement():
    from nutq.analyse import SonEntendu, analyser_mot
    sons = [SonEntendu(s, 0.95, 0.1 * k, 0.1 * k + 0.08) for k, s in enumerate(["ç", "a"])]
    res = analyser_mot(sons, ["ʃ", "a"], "ʃ", "fr", "cha")
    assert [(e.operation, e.attendu, e.entendu) for e in res.fautes] == [("substitution", "ʃ", "c")]      # ç écrit c (cédille retirée)


def test_son_voisin_etire_reste_un_oubli():
    """« chao » pour « chapeau » : le « o » qui déborde n'est pas un son dit à la place du « p »."""
    from nutq.analyse import analyser_mot
    e = _ecoute_simulee([{"ʃ": .9}, {"ʃ": .9}, {}, {"a": .9}, {"a": .9}, {}, {"o": .45}, {"o": .45}, {}, {"o": .9}, {"o": .9}, {}],
                        [("ʃ", 0, 2), ("a", 3, 5), ("o", 6, 11)])
    res = analyser_mot(e, ["ʃ", "a", "p", "o"], "ʃ", "fr", "chapeau")
    assert all(e.entendu != "o" for e in res.fautes if e.operation == "substitution")


def test_waw_ecrit_comme_voyelle():
    """كَبْش dit « وَبْش » : le modèle écrit /uː ɐ b ʃ/. C'est ك remplacé par و, pas ك oublié."""
    from nutq.analyse import SonEntendu, analyser_mot

    def sons(liste):
        return [SonEntendu(s, 0.95, 0.1 * k, 0.1 * k + 0.08) for k, s in enumerate(liste)]
    res = analyser_mot(sons(["uː", "ɐ", "b", "ʃ"]), ["k", "a", "b", "ʃ"], "k", "ar", "كَبْش")
    assert [(e.operation, e.attendu, e.entendu) for e in res.fautes] == [("substitution", "k", "w")]
    # ر dit ي entre deux voyelles : « ʃ a i a » pour « ʃ a r a »
    res = analyser_mot(sons(["ʃ", "a", "i", "a"]), ["ʃ", "a", "r", "a"], "r", "ar", "شَرَى")
    assert [(e.operation, e.attendu, e.entendu) for e in res.fautes] == [("substitution", "r", "j")]
    # après une consonne, « u » reste une voyelle (ضَمَّة) : pas de faute inventée
    res = analyser_mot(sons(["k", "a", "b", "ʃ", "u"]), ["k", "a", "b", "ʃ"], "k", "ar", "كَبْش")
    assert res.fautes == []


def test_video_de_la_bouche(tmp_path):
    """Accord du parent obligatoire, vidéo rangée avec l'essai, suppression en un clic."""
    from nutq import camera
    from nutq.suivi import Essai, Seance, Suivi
    assert camera.accord(tmp_path, "lina") is None                       # pas d'accord : pas de caméra
    camera.donner_accord(tmp_path, "lina", "Mme Ben Ali")
    assert camera.accord(tmp_path, "lina")["donne_par"] == "Mme Ben Ali"
    enreg = camera.Enregistrement(b"RIFF....WAVE", b"\x1aE\xdf\xa3video", "video/webm")
    assert enreg.getvalue() == b"RIFF....WAVE"                             # se lit comme le micro : le son
    nom = camera.sauver_video(tmp_path, "lina", "seance_20261212_100000.json", enreg)
    assert nom.startswith("videos/seance_20261212_100000_") and nom.endswith(".webm")
    assert camera.chemin_video(tmp_path, "lina", nom).read_bytes() == b"\x1aE\xdf\xa3video"
    sv = Suivi(tmp_path, "lina")
    s = sv.nouvelle_seance()
    sv.ajouter_essai(s, Essai("2026-12-12T10:00:00", "fr", "ʃ", "mot", "chat", "faute", ["ch → s"], "s a", nom))
    assert sv.seances()[0].essais[0].video == nom
    ancien = Seance.depuis_dict({"patient": "x", "debut": "2026-01-01T10:00:00",       # anciennes séances sans vidéo
                                 "essais": [{"heure": "h", "langue": "fr", "son": "ʃ", "niveau": "mot", "texte": "chat",
                                             "resultat": "reussi"}]})
    assert ancien.essais[0].video == ""
    assert camera.supprimer_videos(tmp_path, "lina") == 1
    assert camera.chemin_video(tmp_path, "lina", nom) is None
    camera.retirer_accord(tmp_path, "lina")
    assert camera.accord(tmp_path, "lina") is None


def test_bilan_des_lettres(tmp_path):
    """L'orthophoniste voit avec quelles lettres l'enfant a du mal, ce qu'il dit à la place, et l'évolution."""
    from nutq.analyse import SonEntendu, analyser_mot
    from nutq.suivi import Essai, Suivi, bilan_des_lettres, details_fautes, fautes_frequentes

    def essai(mot, api, dit):
        r = analyser_mot([SonEntendu(s, 0.95, 0.1 * k, 0.1 * k + 0.08) for k, s in enumerate(dit)], api, api[0], "fr", mot)
        return Essai("2026-12-12T10:00:00", "fr", "ʃ", "mot", mot, "faute" if r.fautes else "reussi",
                     [f.type_erreur for f in r.fautes], " ".join(r.entendu), "", api, details_fautes(r.fautes, 0, mot))
    sv = Suivi(tmp_path, "lina")
    s1 = sv.nouvelle_seance()                       # séance 1 : ch dit s deux fois sur deux
    for e in (essai("chat", ["ʃ", "a"], ["s", "a"]), essai("chou", ["ʃ", "u"], ["s", "u"])):
        sv.ajouter_essai(s1, e)
    sv.terminer(s1)
    s2 = sv.nouvelle_seance()                       # séance 2 : ch réussi une fois sur deux
    for e in (essai("chat", ["ʃ", "a"], ["ʃ", "a"]), essai("chou", ["ʃ", "u"], ["s", "u"])):
        sv.ajouter_essai(s2, e)
    sv.terminer(s2)
    bilan = bilan_des_lettres(sv.seances())
    ch = bilan[0]
    assert (ch["son"], ch["essais"], ch["fautes"], ch["reussite"]) == ("ʃ", 4, 3, 25)
    assert ch["a_la_place"] == [("s", 3)] and (ch["debut"], ch["fin"]) == (0, 50)
    assert next(b for b in bilan if b["son"] == "a")["fautes"] == 0
    c = fautes_frequentes(sv.seances())[0]
    assert (c["attendu"], c["entendu"], c["fois"]) == ("ʃ", "s", 3) and set(c["mots"]) == {"chat", "chou"}


def _api_sans_modele(monkeypatch, dits: list[str]):
    """L'API avec un faux modèle : « l'enfant a dit » la liste `dits` (aucun modèle à charger)."""
    import pytest
    pytest.importorskip("fastapi")
    from fastapi.testclient import TestClient
    from api import moteur
    from api.main import app
    from nutq.analyse import SonEntendu
    monkeypatch.setattr(moteur, "convertir_en_wav", lambda contenu: b"wav")
    monkeypatch.setattr(moteur, "lire_audio", lambda wav: [0.0])
    monkeypatch.setattr(moteur, "mesurer_voix", lambda signal: (1.0, 1.0))
    monkeypatch.setattr(moteur, "voix_presente", lambda *a: True)
    monkeypatch.setattr(moteur, "nettoyer", lambda wav: wav)
    monkeypatch.setattr(moteur, "pour_le_modele", lambda x, **contexte: x)
    monkeypatch.setattr(moteur, "reconnaisseur", lambda langue: type("R", (), {"transcrire": lambda self, x: [
        SonEntendu(s, 0.95, 0.1 * k, 0.1 * k + 0.08) for k, s in enumerate(dits)]})())
    from api import config
    monkeypatch.setattr(config, "CLE_SERVEUR", "serveur-test")
    monkeypatch.setattr(config, "CLE_ORTHOPHONISTE", "cabinet-test")
    return TestClient(app, headers={"X-Cle-Serveur": "serveur-test", "X-Cle-Orthophoniste": "cabinet-test"})


def test_api_details_pour_le_suivi(monkeypatch):
    """/analyser garde ses champs, et ajoute le détail des fautes lettre par lettre et la vidéo conseillée."""
    client = _api_sans_modele(monkeypatch, ["s", "a"])                      # « chat » dit « sat »
    r = client.post("/analyser", files={"audio": ("a.webm", b"x", "audio/webm")},
                    data={"langue": "fr", "mots": '["chat"]', "etape": "1", "essai": "1"})
    assert r.status_code == 200, r.text
    gratuit = r.json()                                                       # offre gratuite : les fautes, pas de vidéo
    assert gratuit["offre"] == "gratuite" and gratuit["videoConseil"] is None
    # Les phrases de la première version (app.py), montrées à l'enfant
    assert gratuit["messagesFautes"] == ["À la place de « ch », j'ai entendu « s »."]
    assert gratuit["retour"]["genre"] == "presque" and gratuit["retour"]["introVideo"] == ""
    r = client.post("/analyser", files={"audio": ("a.webm", b"x", "audio/webm")},
                    data={"langue": "fr", "mots": '["chat"]', "offre": "payante"})
    j = r.json()
    assert j["motsStatuts"] == ["erreur"] and j["erreurDetectee"]          # l'existant ne change pas
    mot = j["details"][0]
    assert mot["mot"] == "chat" and mot["sonsAttendus"] == ["ʃ", "a"] and not mot["motSaute"]
    f = mot["fautes"][0]
    assert (f["son"], f["lettre"], f["sonDit"], f["lettreDite"], f["operation"], f["position"]) == \
        ("ʃ", "ch", "s", "s", "substitution", 0)
    assert j["videoConseil"]["idYoutube"] == "nUu2udV0PKU" and j["videoConseil"]["urlIntegration"].endswith("nUu2udV0PKU")
    # Pour l'orthophoniste (statistiques, vérification) : la faute avec le mot
    assert j["details"][0]["fautes"][0]["message"] == "Dans « chat », tu as dit « s » au lieu de « ch »."
    assert j["retour"]["introVideo"].startswith("📺")
    assert client.post("/analyser", files={"audio": ("a.webm", b"x", "audio/webm")},
                       data={"langue": "fr", "mots": '["chat"]', "offre": "vip"}).status_code == 422


def test_api_parcours_complet(monkeypatch, tmp_path):
    """Séance -> essai avec vidéo (accord du parent) -> bilan -> vidéo relue -> suppression ; et la sécurité."""
    from api import config
    monkeypatch.setattr(config, "DOSSIER_ENFANTS", tmp_path)
    client = _api_sans_modele(monkeypatch, ["s", "a"])
    s = client.post("/patients/lina/seances").json()["seance"]
    essai = lambda video, offre="payante": client.post(
        f"/patients/lina/seances/{s}/essais",
        files={"audio": ("v.wav", b"x", "audio/wav"),
               **({"video": ("b.webm", b"\x1aE\xdf\xa3video", "video/webm")} if video else {})},
        data={"langue": "fr", "mots": '["chat"]', "son": "ʃ", "offre": offre})
    r = essai(True).json()                                                   # pas encore d'accord : vidéo refusée
    assert r["essai"] == 1 and not r["videoEnregistree"] and "accord" in r["raisonVideo"]
    assert client.post("/patients/lina/accord-video", json={"donnePar": "Mme B.", "accordEcrit": True}).json()["accord"]
    r = essai(True, "gratuite").json()                                      # offre gratuite : jamais de vidéo
    assert r["essai"] == 2 and not r["videoEnregistree"] and "payante" in r["raisonVideo"] and r["videoConseil"] is None
    r = essai(True).json()
    assert r["essai"] == 3 and r["videoEnregistree"] and r["videoConseil"]
    seances = client.get("/patients/lina/seances").json()
    nom = seances[0]["essais"][2]["video"]
    assert client.get(f"/patients/lina/videos/{nom}").content == b"\x1aE\xdf\xa3video"
    bilan = client.get("/patients/lina/bilan").json()
    ch = bilan["lettresDifficiles"][0]
    assert (ch["lettre"], ch["dite"], ch["fausse"], ch["aLaPlace"][0]["lettre"]) == ("ch", 3, 3, "s")
    assert bilan["fautesFrequentes"][0]["fois"] == 3
    chat = bilan["motsDifficiles"][0]
    assert (chat["mot"], chat["dit"], chat["rate"], chat["fautes"][0]["lettre"], chat["fautes"][0]["fois"]) == ("chat", 3, 3, "ch", 3)
    assert client.post(f"/patients/lina/seances/{s}/terminer").json()["nbEssais"] == 3
    assert essai(False).status_code == 409                                  # séance terminée
    assert client.delete("/patients/lina/videos").json()["supprimees"] == 1
    assert client.get(f"/patients/lina/videos/{nom}").status_code == 404
    # sécurité : pseudonymes et noms de fichiers sûrs ; clé de l'orthophoniste
    assert client.post("/patients/..%2Fetc/seances").status_code in (404, 422)
    assert client.get("/patients/lina/videos/..%2F..%2Fsecret.webm").status_code in (404, 422)
    monkeypatch.setattr(config, "CLE_ORTHOPHONISTE", "secret")
    assert client.get("/patients/lina/bilan").status_code == 401
    assert client.get("/patients/lina/bilan", headers={"X-Cle-Orthophoniste": "secret"}).status_code == 200
    assert client.post("/patients/lina/seances").status_code == 200        # côté enfant : sans clé


def test_api_pour_spring_boot(monkeypatch):
    """Routes sans mémoire : propositions pour l'orthophoniste, et bilan à partir des `details` gardés par Spring Boot."""
    client = _api_sans_modele(monkeypatch, ["s", "a"])
    assert "chat" in client.get("/propositions", params={"langue": "fr", "son": "ch"}).json()
    assert client.get("/propositions", params={"langue": "fr", "son": "/ʃ/", "type": "phrases"}).json()
    assert client.get("/propositions", params={"langue": "ar", "son": "ش"}).json()[0] == "شَمْس"
    assert client.get("/propositions", params={"langue": "fr", "son": "θ"}).json() == []
    details = client.post("/analyser", files={"audio": ("a.webm", b"x", "audio/webm")},
                          data={"langue": "fr", "mots": '["chat"]'}).json()["details"]
    essais = [{"langue": "fr", "seance": "2026-12-10", "details": details},
              {"langue": "fr", "seance": "2026-12-12", "details": details}]
    b = client.post("/bilan", json={"essais": essais}).json()
    ch = b["lettresDifficiles"][0]
    assert (b["nbSeances"], ch["lettre"], ch["dite"], ch["fausse"], ch["aLaPlace"][0]["lettre"]) == (2, "ch", 2, 2, "s")
    assert b["fautesFrequentes"][0]["fois"] == 2 and b["fautesFrequentes"][0]["mots"] == ["chat"]
    m = b["motsDifficiles"][0]
    assert (m["mot"], m["dit"], m["rate"], m["reussite"], m["fautes"][0]["lettreDite"]) == ("chat", 2, 2, 0, "s")
    # clé partagée entre Spring Boot et le moteur : sans elle, le navigateur ne peut pas appeler l'API
    from api import config
    monkeypatch.setattr(config, "CLE_SERVEUR", "spring")
    assert client.post("/bilan", json={"essais": essais}).status_code == 401
    assert client.post("/bilan", json={"essais": essais}, headers={"X-Cle-Serveur": "spring"}).status_code == 200
    assert client.get("/sante").status_code == 200


def test_parcours_trois_niveaux(monkeypatch):
    """Parcours d'un son : syllabes, puis mots, puis phrases ; lignes lisibles par le frontend (LecteurProgramme)."""
    client = _api_sans_modele(monkeypatch, [])
    sons = client.get("/parcours/sons").json()
    assert {"langue": "fr", "son": "ch"} in sons and {"langue": "ar", "son": "ش"} in sons
    niveaux = {}
    for niveau in (1, 2, 3):
        r = client.get("/parcours", params={"langue": "fr", "son": "ch", "niveau": niveau, "graine": 4})
        assert r.status_code == 200, r.text
        p = r.json()
        assert (p["son"], p["cle"], p["niveau"], p["niveaux"]) == ("ch", "ʃ", niveau, 3)
        assert 1 <= len(p["lignes"]) <= 8                                    # 8 exercices au plus par séance
        for ligne in p["lignes"]:
            assert ligne and not set("/()") & set(ligne) and len(ligne.split()) <= 10
        niveaux[niveau] = p["lignes"]
    assert all(len(l.split()) == 1 for l in niveaux[1]) and len(niveaux[1]) == 6  # 1 syllabe par exercice
    assert len(niveaux[2]) == 4 and all(len(l.split()) == 1 for l in niveaux[2])
    assert set(niveaux[3]) == {"Le chat cherche la vache", "Le chien mange du chocolat"}
    # Même graine, même séance ; autre graine, autre ordre
    meme = client.get("/parcours", params={"langue": "fr", "son": "ʃ", "niveau": 2, "graine": 4}).json()["lignes"]
    autre = client.get("/parcours", params={"langue": "fr", "son": "ch", "niveau": 2, "graine": 5}).json()["lignes"]
    assert meme == niveaux[2] and autre != niveaux[2]
    ar = client.get("/parcours", params={"langue": "ar", "son": "ش", "niveau": 3}).json()
    assert ar["son"] == "ش" and set(ar["lignes"]) == {"مِشْمِشُ شَادِي", "شَرِبَ شَادِي الشَّايَ"}
    assert client.get("/parcours", params={"langue": "fr", "son": "θ"}).status_code == 404
    assert client.get("/parcours", params={"langue": "fr", "son": "ch", "niveau": 4}).status_code == 422


def _analyser(client, mots: str, langue: str = "fr", **autres):
    r = client.post("/analyser", files={"audio": ("a.wav", b"x", "audio/wav")},
                    data={"langue": langue, "mots": mots, **autres})
    assert r.status_code == 200, r.text
    return r.json()


def test_api_juge_comme_la_premiere_version(monkeypatch):
    """Un mot seul : onglet « Mot » d'app.py (analyser_mot, son travaillé) ; plusieurs mots : onglet « Phrase »."""
    j = _analyser(_api_sans_modele(monkeypatch, ["ʃ", "a"]), '["chat"]', son="ch")
    assert j["motsStatuts"] == ["ok"] and not j["erreurDetectee"]
    r = j["retour"]
    assert (r["genre"], r["titre"]) == ("bravo", "Bravo ! Tout le mot est bien dit.")
    assert r["mots"] == [{"mot": "chat", "morceaux": [{"etat": "juste", "texte": "chat"}], "explication": ""}]
    assert r["entendu"] == "Entendu : /ʃ a/   —   attendu : /ʃ a/" and j["feedbackMessage"] == r["titre"]
    assert isinstance(j["niveauVoix"], float)

    # « chat » dit « sat » : le son travaillé est faux
    j = _analyser(_api_sans_modele(monkeypatch, ["s", "a"]), '["chat"]', son="ch")
    r = j["retour"]
    assert j["motsStatuts"] == ["erreur"] and r["genre"] == "presque"
    assert r["titre"] == "Presque ! Regarde où est l'erreur, puis redis tout le mot."
    assert r["mots"][0]["morceaux"][0] == {"etat": "remplace", "texte": "ch"}
    assert r["messages"] == ["À la place de « ch », j'ai entendu « s »."]
    assert r["conseil"].startswith("💡 ") and r["pourOrthophoniste"].startswith("Pour l'orthophoniste : ")

    # Beaucoup trop de sons : du bruit, rien n'est compté (« doute »)
    j = _analyser(_api_sans_modele(monkeypatch, ["s", "a", "l", "u", "t", "m", "o", "n", "a", "m", "i"]), '["chat"]', son="ch")
    assert j["motsStatuts"] == ["doute"] and j["retour"]["genre"] == "rien"
    assert j["retour"]["titre"] == "Il y a trop de bruit autour de toi : rapproche-toi du micro et dis seulement le mot."

    # Une phrase : chaque mot en couleurs et « n/N mots bien lus »
    j = _analyser(_api_sans_modele(monkeypatch, ["l", "ə", "s", "a"]), '["le","chat"]', son="ch")
    r = j["retour"]
    assert j["motsStatuts"] == ["ok", "erreur"] and r["genre"] == "phrase" and r["titre"] == "1/2 mots bien lus"
    assert r["mots"][1]["explication"] == "À la place de « ch », j'ai entendu « s »."
    assert r["messages"] == ["chat : À la place de « ch », j'ai entendu « s »."]
    assert r["entendu"] == "Entendu : /l e · s a/"


def test_api_volume_habituel_de_l_enfant(monkeypatch):
    """Comme app.py : une voix bien plus faible que d'habitude n'est pas jugée (422)."""
    client = _api_sans_modele(monkeypatch, ["ʃ", "a"])
    from api import moteur
    from nutq.recognizer import voix_presente
    monkeypatch.setattr(moteur, "voix_presente", voix_presente)
    monkeypatch.setattr(moteur, "mesurer_voix", lambda signal: (-20.0, 30.0))
    assert _analyser(client, '["chat"]', niveauHabituel="-21")["motsStatuts"] == ["ok"]
    r = client.post("/analyser", files={"audio": ("a.wav", b"x", "audio/wav")},
                    data={"langue": "fr", "mots": '["chat"]', "niveauHabituel": "5"})
    assert r.status_code == 422


def test_syllabes_pour_aller_droit_a_la_difficulte(monkeypatch):
    """Mots coupés en syllabes écrites ; la syllabe du son travaillé avant le mot ; sa lecture jugée juste."""
    from nutq.syllabes import avec_le_son, syllabes
    coupe = lambda mot, api, langue="fr": "|".join(s.texte for s in syllabes(mot, api, langue))
    assert coupe("chapeau", ["ʃ", "a", "p", "o"]) == "cha|peau"
    assert coupe("chocolat", ["ʃ", "o", "k", "o", "l", "a"]) == "cho|co|lat"
    assert coupe("poisson", ["p", "w", "a", "s", "ɔ̃"]) == "pois|son"
    assert coupe("tableau", ["t", "a", "b", "l", "o"]) == "ta|bleau"
    assert coupe("vache", ["v", "a", "ʃ"]) == "vache"
    assert coupe("فَرَاشَة", ["f", "a", "r", "aː", "ʃ", "a"], "ar") == "فَ|رَا|شَة"
    assert [s.texte for s in avec_le_son("chapeau", ["ʃ", "a", "p", "o"], "ʃ", "fr")] == ["cha"]
    assert avec_le_son("vache", ["v", "a", "ʃ"], "ʃ", "fr") == []          # une syllabe : le mot suffit

    client = _api_sans_modele(monkeypatch, ["ʃ", "a"])
    r = client.post("/syllabes", json={"langue": "fr", "son": "ch", "mots": ["chapeau", "vache", "machine"]})
    assert r.status_code == 200, r.text
    assert [(m["mot"], m["syllabes"], m["aTravailler"]) for m in r.json()] == [
        ("chapeau", ["cha", "peau"], ["cha"]), ("vache", ["vache"], []), ("machine", ["ma", "chine"], ["chine"])]
    # La même graphie dans « maison » et « poisson » : seule la syllabe
    # que le moteur peut juger correctement hors de son contexte est proposée.
    for son, mot, attentes in [("z", "maison", []), ("s", "poisson", ["son"])]:
        r = client.post("/syllabes", json={"langue": "fr", "son": son, "mots": [mot]})
        assert r.json()[0]["aTravailler"] == attentes
    assert client.post("/syllabes", json={"langue": "fr", "son": "θ", "mots": ["x"]}).status_code == 404
    # « cha » lu « cha » : jugé avec la prononciation tirée de « chapeau », pas devinée
    j = _analyser(client, '["cha"]', son="ch")
    assert j["motsStatuts"] == ["ok"] and j["retour"]["entendu"].endswith("attendu : /ʃ a/")


def test_contenu_de_chaque_niveau_dans_les_deux_langues():
    """Chaque niveau puise uniquement dans la liste du lexique correspondant à son type."""
    from api.moteur import api_attendu
    from api.parcours import lignes
    from nutq.lexique import charger
    for langue in ("fr", "ar"):
        for cle, infos in charger(langue)["sons"].items():
            mots = {m["mot"]: m["api"] for m in infos["mots"]}
            syllabes_seules = {s["mot"]: s["api"] for s in infos["syllabes"]}
            phrases = {p["texte"] for p in infos["phrases"]}
            for graine in range(5):
                for niveau, catalogue, nombre in ((1, syllabes_seules, 6), (2, mots, 4)):
                    exercices = lignes(langue, cle, niveau, graine)
                    assert len(exercices) == len(set(exercices)) == nombre
                    for ligne in exercices:
                        assert api_attendu(langue, ligne) == catalogue[ligne]
                exercices = lignes(langue, cle, 3, graine)
                assert len(exercices) == 2 and set(exercices) == phrases
