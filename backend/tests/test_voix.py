import hashlib

from nutq import voix


def test_reference_chou_remplace_uniquement_la_synthese_tunisienne_en_cache(monkeypatch, tmp_path):
    monkeypatch.setattr(voix, "DOSSIER_CACHE", tmp_path)
    for nom, texte, langue in [
        (voix.VOIX["ar"], "شُ", "ar"),
        ("ar-TN-HediNeural", "شُ", "ar"),
        (voix.VOIX["ar"], "شُو", "ar"),
        (voix.VOIX["fr"], "chou", "fr"),
    ]:
        cle = hashlib.sha1(f"{nom}|{voix.VITESSE}|{texte}".encode()).hexdigest()[:16]
        (tmp_path / f"{cle}.mp3").write_bytes(b"ancienne synthese")
        audio = voix.audio_du_texte(texte, langue, nom)
        if nom == voix.VOIX["ar"] and texte == "شُ":
            assert audio == voix.REFERENCE_CHOU.read_bytes()
            assert len(audio) > 1000
        else:
            assert audio == b"ancienne synthese"
