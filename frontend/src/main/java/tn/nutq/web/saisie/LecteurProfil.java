package tn.nutq.web.saisie;

import tn.nutq.web.model.ProfilOrthophoniste;

import java.time.Year;
import java.util.List;

/** Vérifie le profil écrit par un orthophoniste. */
public final class LecteurProfil {

    private static final int EXPERIENCE_MAX = 60;

    private LecteurProfil() {
    }

    /** @throws IllegalArgumentException avec un message affichable si la saisie est incorrecte */
    public static ProfilOrthophoniste lire(String ville, int debut, String diplome, List<String> specialites,
                                           List<String> langues, String presentation) {
        int annee = Year.now().getValue();
        if (debut > annee || debut < annee - EXPERIENCE_MAX) {
            throw new IllegalArgumentException("Vérifiez l'année de vos débuts.");
        }
        return new ProfilOrthophoniste(choix(List.of(ville), ProfilOrthophoniste.GOUVERNORATS, "un gouvernorat").get(0), debut, texte(diplome, 120, "le diplôme"),
            choix(specialites, ProfilOrthophoniste.SPECIALITES, "une spécialité"),
            choix(langues, ProfilOrthophoniste.LANGUES, "une langue"),
            texte(presentation, 600, "la présentation"));
    }

    private static String texte(String saisie, int max, String champ) {
        String propre = saisie.replace("\r\n", "\n").strip();
        if (propre.isEmpty() || propre.length() > max) {
            throw new IllegalArgumentException("Vérifiez " + champ + " : entre 1 et " + max + " caractères.");
        }
        return propre;
    }

    /** Garde seulement les valeurs proposées par la page, dans leur ordre. */
    private static List<String> choix(List<String> saisie, List<String> possibles, String champ) {
        List<String> valides = possibles.stream().filter(saisie::contains).toList();
        if (valides.isEmpty()) {
            throw new IllegalArgumentException("Choisissez au moins " + champ + ".");
        }
        return valides;
    }
}
