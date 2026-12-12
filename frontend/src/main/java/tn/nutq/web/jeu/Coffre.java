package tn.nutq.web.jeu;

/** Coffre de fin de séance. Plus l'enfant a gagné d'étoiles, plus il contient de coupes. Il n'est jamais vide. */
public enum Coffre {
    BOIS("Coffre en bois"),
    ARGENT("Coffre en argent"),
    OR("Coffre en or");

    private static final int COUPES_MAX = 30;
    private static final int COUPES_MIN = 5;

    private final String nom;

    Coffre(String nom) {
        this.nom = nom;
    }

    /** Or : toutes les étoiles. Argent : au moins 60 %. Bois : en dessous. */
    public static Coffre pour(int etoiles, int maximum) {
        if (etoiles >= maximum) {
            return OR;
        }
        return etoiles * 10 >= maximum * 6 ? ARGENT : BOIS;
    }

    /** En proportion des étoiles : une séance longue ne rapporte pas plus qu'une courte. */
    public static int coupes(int etoiles, int maximum) {
        return Math.max(COUPES_MIN, Math.round((float) COUPES_MAX * etoiles / maximum));
    }

    public String getNom() { return nom; }
}
