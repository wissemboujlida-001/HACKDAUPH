package tn.nutq.web.saisie;

import tn.nutq.web.model.Inscription;
import tn.nutq.web.model.Orthophoniste;

import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.regex.Pattern;

/** Vérifie le formulaire d'inscription d'un enfant. */
public final class LecteurInscription {

    /** Lettres de toutes les langues, avec voyelles arabes, espaces, apostrophes et tirets. */
    private static final Pattern NOM = Pattern.compile("\\p{L}[\\p{L}\\p{M} '’-]{0,39}");
    /** Nutq est fait pour ces âges. L'âge compte le jour de l'inscription : un enfant déjà inscrit garde son accès après 12 ans. */
    private static final int AGE_MIN = 6;
    private static final int AGE_MAX = 12;

    private LecteurInscription() {
    }

    /**
     * Informations de l'enfant : première étape du parent, ou ajout par l'orthophoniste.
     *
     * @throws IllegalArgumentException avec un message affichable si la saisie est incorrecte
     */
    public static Inscription lireEnfant(String prenom, String nom, String naissance, String orthophonisteId) {
        return new Inscription(verifierNom(prenom, "le prénom"), verifierNom(nom, "le nom"), verifierAge(lireDate(naissance)), orthophonisteId);
    }

    private static LocalDate verifierAge(LocalDate naissance) {
        int age = Period.between(naissance, LocalDate.now()).getYears();
        if (age < AGE_MIN || age > AGE_MAX) {
            throw new IllegalArgumentException("Nutq est fait pour les enfants de " + AGE_MIN + " à " + AGE_MAX + " ans.");
        }
        return naissance;
    }

    /**
     * Nutq Plus : choix de l'orthophoniste et accord.
     *
     * @throws IllegalArgumentException avec un message affichable si l'un des deux manque
     */
    public static Inscription terminer(Inscription enfant, String orthophonisteId, boolean accord, List<Orthophoniste> orthophonistes) {
        verifierChoix(orthophonisteId, accord, orthophonistes);
        return new Inscription(enfant.prenom(), enfant.nom(), enfant.naissance(), orthophonisteId);
    }

    /** Formule gratuite : l'accord suffit, même si un orthophoniste avait été choisi avant de changer d'avis. */
    public static Inscription terminerSansOrthophoniste(Inscription enfant, boolean accord) {
        verifierAccord(accord);
        return new Inscription(enfant.prenom(), enfant.nom(), enfant.naissance(), "");
    }

    public static void verifierChoix(String orthophonisteId, boolean accord, List<Orthophoniste> orthophonistes) {
        if (orthophonistes.stream().noneMatch(o -> o.id().equals(orthophonisteId))) {
            throw new IllegalArgumentException("Choisissez l'orthophoniste qui suivra votre enfant.");
        }
        verifierAccord(accord);
    }

    public static void verifierAccord(boolean accord) {
        if (!accord) {
            throw new IllegalArgumentException("Votre accord est nécessaire pour inscrire votre enfant.");
        }
    }

    static String verifierNom(String saisie, String champ) {
        String propre = saisie.strip();
        if (!NOM.matcher(propre).matches()) {
            throw new IllegalArgumentException("Vérifiez " + champ + " : des lettres seulement, 40 au maximum.");
        }
        return propre;
    }

    public static LocalDate lireDate(String saisie) {
        try {
            LocalDate date = LocalDate.parse(saisie);
            if (!date.isAfter(LocalDate.now())) {
                return date;
            }
        } catch (DateTimeParseException e) {
            // même message que pour une date impossible
        }
        throw new IllegalArgumentException("Vérifiez la date de naissance.");
    }
}
