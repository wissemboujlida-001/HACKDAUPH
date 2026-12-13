package tn.nutq.web.saisie;

import tn.nutq.web.compte.ContactTelephone;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Vérifie le formulaire de création de compte d'un parent ou d'un orthophoniste. */
public final class LecteurCompte {

    /** Une adresse e-mail convient aussi. */
    private static final Pattern IDENTIFIANT = Pattern.compile("[A-Za-z0-9._@+-]{3,60}");
    private static final Set<String> MOTS_PREVISIBLES = Set.of(
        "password", "passwordpassword", "passw0rd", "pssw0rd", "motdepasse", "monmotdepasse", "unbonmotdepasse",
        "changeme", "changemepassword", "administrator", "administrateur", "admin", "letmein", "welcome", "bienvenue",
        "iloveyou", "qwerty", "qwertyuiop", "azerty", "azertyuiop", "qwertyuiopasdfghjkl", "azertyuiopqsdfghjklm",
        "correcthorsebatterystaple", "nutq", "nutqplus", "notq", "exempleorthophoniste", "exempleparent");
    private static final String CROISSANT = "012345678901234567890123456789";
    private static final String DECROISSANT = "987654321098765432109876543210";
    private static final Pattern PONCTUATION = Pattern.compile("[\\p{P}\\p{Z}]+");
    private static final Pattern CHIFFRES_FINAUX = Pattern.compile("[0-9]+$");

    private LecteurCompte() {
    }

    /** @throws IllegalArgumentException avec un message affichable si la saisie est incorrecte */
    public static void verifier(String nom, String identifiant, String motDePasse) {
        LecteurInscription.verifierNom(nom.replace(".", ""), "votre nom"); // « Dr. » est accepté
        String login = ContactTelephone.international(identifiant).orElse(identifiant);
        if (!IDENTIFIANT.matcher(login).matches()) {
            throw new IllegalArgumentException("L'identifiant contient 3 à 60 lettres sans accent, chiffres ou . _ @ + -, sans espace.");
        }
        verifierMotDePasse(login, motDePasse);
    }

    public static void verifierMotDePasse(String identifiant, String motDePasse) {
        String normalise = motDePasse == null || motDePasse.length() > 1024 ? ""
            : Normalizer.normalize(motDePasse, Normalizer.Form.NFC);
        int longueur = normalise.codePointCount(0, normalise.length());
        if (longueur < 15 || longueur > 128) {
            throw new IllegalArgumentException("Choisissez un mot de passe entre 15 et 128 caractères.");
        }
        String simple = normalise.strip().toLowerCase(Locale.ROOT);
        String compact = PONCTUATION.matcher(simple).replaceAll("");
        String racine = CHIFFRES_FINAUX.matcher(compact).replaceFirst("");
        String compte = identifiant.toLowerCase(Locale.ROOT);
        String nomUtilisateur = compte.split("@", 2)[0];
        if (simple.isBlank() || simple.equals(compte) || simple.equals(nomUtilisateur)
                || normalise.codePoints().distinct().limit(2).count() < 2
                || (!compact.isEmpty() && (CROISSANT.contains(compact) || DECROISSANT.contains(compact)))
                || MOTS_PREVISIBLES.contains(racine) || MOTS_PREVISIBLES.contains(compact)) {
            throw new IllegalArgumentException("Ce mot de passe est trop prévisible. Choisissez plusieurs mots sans lien entre eux.");
        }
    }
}
