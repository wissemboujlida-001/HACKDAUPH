package tn.nutq.web.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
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

    /**
     * Formule gratuite : seulement l'endroit de l'erreur, « souligne » ou « neutre ». Ni le type de faute, ni le son
     * entendu. Un son ajouté n'est pas dans le mot : on souligne la lettre d'avant (ou la première du mot).
     */
    public List<MotAffiche> endroitsDesErreurs() {
        return mots.stream().map(m -> {
            List<Morceau> endroits = new ArrayList<>();
            boolean ajoutAuDebut = false;
            for (Morceau p : m.morceaux()) {
                if ("ajoute".equals(p.etat())) {
                    if (endroits.isEmpty()) {
                        ajoutAuDebut = true;
                    } else {
                        Morceau avant = endroits.remove(endroits.size() - 1);
                        couper(endroits, avant, debutDerniereLettre(avant.texte()), false);
                    }
                    continue;
                }
                boolean faux = "remplace".equals(p.etat()) || "oublie".equals(p.etat());
                Morceau endroit = new Morceau(faux ? "souligne" : "neutre", p.texte());
                if (ajoutAuDebut) {
                    couper(endroits, endroit, finPremiereLettre(p.texte()), true);
                } else {
                    endroits.add(endroit);
                }
                ajoutAuDebut = false;
            }
            return new MotAffiche(m.mot(), endroits, "");
        }).toList();
    }

    /** Coupe un morceau en deux et souligne le début ou la fin ; l'autre partie garde son état. */
    private static void couper(List<Morceau> sortie, Morceau p, int ou, boolean debut) {
        String gauche = p.texte().substring(0, ou);
        String droite = p.texte().substring(ou);
        if (!gauche.isEmpty()) {
            sortie.add(new Morceau(debut ? "souligne" : p.etat(), gauche));
        }
        if (!droite.isEmpty()) {
            sortie.add(new Morceau(debut ? p.etat() : "souligne", droite));
        }
    }

    /** Une voyelle arabe (signe au-dessus ou au-dessous) reste avec sa lettre. */
    private static int finPremiereLettre(String texte) {
        int i = Math.min(1, texte.length());
        while (i < texte.length() && !Character.isLetter(texte.charAt(i))) {
            i++;
        }
        return i;
    }

    private static int debutDerniereLettre(String texte) {
        int i = texte.length() - 1;
        while (i > 0 && !Character.isLetter(texte.charAt(i))) {
            i--;
        }
        return Math.max(i, 0);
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
