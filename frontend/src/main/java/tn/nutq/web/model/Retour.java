package tn.nutq.web.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Ce que l'enfant voit après un essai, calculé par le moteur IA exactement comme la première version (app.py) :
 * le message principal, le mot en couleurs, une phrase par faute, un seul conseil, la ligne « Entendu : /…/ ».
 *
 * genre : bravo, presque, autre_mot, doute, rien (un mot seul) ; phrase (plusieurs mots).
 * Les listes ne sont jamais null après lecture (voir le constructeur).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Retour(String genre, String titre, List<MotAffiche> mots, List<String> messages, String conseil,
                     String pourOrthophoniste, String introVideo, String noteGris, String entendu) {

    /** Un morceau du mot : juste, remplace, oublie, ajoute, incertain ou neutre (sans couleur). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Morceau(String etat, String texte) {
    }

    /** Un mot affiché en couleurs ; explication : seulement dans une phrase (« mot sauté »...). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MotAffiche(String mot, List<Morceau> morceaux, String explication) {
        public MotAffiche {
            morceaux = morceaux == null ? List.of() : List.copyOf(morceaux);
            explication = explication == null ? "" : explication;
        }
    }

    public Retour {
        genre = genre == null ? "rien" : genre;
        titre = titre == null ? "" : titre;
        mots = mots == null ? List.of() : List.copyOf(mots);
        messages = messages == null ? List.of() : List.copyOf(messages);
        conseil = conseil == null ? "" : conseil;
        pourOrthophoniste = pourOrthophoniste == null ? "" : pourOrthophoniste;
        introVideo = introVideo == null ? "" : introVideo;
        noteGris = noteGris == null ? "" : noteGris;
        entendu = entendu == null ? "" : entendu;
    }

    /** Seulement un message (personne n'a parlé...) : rien n'est compté. */
    public static Retour message(String genre, String titre) {
        return new Retour(genre, titre, List.of(), List.of(), "", "", "", "", "");
    }

    /** Le même retour sans la phrase qui présente la vidéo YouTube (formule gratuite). */
    public Retour sansVideo() {
        return introVideo.isEmpty() ? this
            : new Retour(genre, titre, mots, messages, conseil, pourOrthophoniste, "", noteGris, entendu);
    }
}
