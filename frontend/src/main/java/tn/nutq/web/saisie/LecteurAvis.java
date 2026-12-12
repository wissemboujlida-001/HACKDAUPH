package tn.nutq.web.saisie;

/** Vérifie l'avis d'un parent et la réponse de l'orthophoniste. */
public final class LecteurAvis {

    public static final int LONGUEUR_MAX = 500;

    private LecteurAvis() {
    }

    /** @throws IllegalArgumentException avec un message affichable si la note manque */
    public static int lireNote(int note) {
        if (note < 1 || note > 5) {
            throw new IllegalArgumentException("Choisissez une note de 1 à 5 étoiles.");
        }
        return note;
    }

    /** @throws IllegalArgumentException avec un message affichable si le texte est trop long */
    public static String lireTexte(String texte) {
        // Le navigateur compte un retour à la ligne comme un seul caractère, mais en envoie deux
        String propre = texte.replace("\r\n", "\n").strip();
        if (propre.length() > LONGUEUR_MAX) {
            throw new IllegalArgumentException("Votre texte est trop long : " + LONGUEUR_MAX + " caractères au maximum.");
        }
        return propre;
    }
}
