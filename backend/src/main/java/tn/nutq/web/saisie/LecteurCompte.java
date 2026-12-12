package tn.nutq.web.saisie;

import java.util.regex.Pattern;

/** Vérifie le formulaire de création de compte d'un parent ou d'un orthophoniste. */
public final class LecteurCompte {

    /** Une adresse e-mail convient aussi. */
    private static final Pattern IDENTIFIANT = Pattern.compile("[A-Za-z0-9._@+-]{3,60}");
    private static final int MOT_DE_PASSE_MIN = 8;
    private static final int MOT_DE_PASSE_MAX = 64;

    private LecteurCompte() {
    }

    /** @throws IllegalArgumentException avec un message affichable si la saisie est incorrecte */
    public static void verifier(String nom, String identifiant, String motDePasse) {
        LecteurInscription.verifierNom(nom.replace(".", ""), "votre nom"); // « Dr. » est accepté
        if (!IDENTIFIANT.matcher(identifiant).matches()) {
            throw new IllegalArgumentException("L'identifiant contient 3 à 60 lettres sans accent, chiffres ou . _ @ + -, sans espace.");
        }
        if (motDePasse.length() < MOT_DE_PASSE_MIN || motDePasse.length() > MOT_DE_PASSE_MAX) {
            throw new IllegalArgumentException("Le mot de passe contient entre 8 et 64 caractères.");
        }
        if (motDePasse.equalsIgnoreCase(identifiant)) {
            throw new IllegalArgumentException("Le mot de passe doit être différent de l'identifiant.");
        }
    }
}
