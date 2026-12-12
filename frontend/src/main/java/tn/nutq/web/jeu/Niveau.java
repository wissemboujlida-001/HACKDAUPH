package tn.nutq.web.jeu;

/** Niveaux du jeu : l'arbre grandit avec le total d'étoiles. */
public enum Niveau {
    GRAINE(0, "🌰", "Graine"),
    POUSSE(5, "🌱", "Pousse"),
    PLANTE(20, "🌿", "Plante"),
    ARBUSTE(45, "🪴", "Petit arbre"),
    ARBRE(80, "🌳", "Grand arbre");

    private final int seuil;
    private final String icone;
    private final String nom;

    Niveau(int seuil, String icone, String nom) {
        this.seuil = seuil;
        this.icone = icone;
        this.nom = nom;
    }

    public static Niveau pour(int etoiles) {
        Niveau atteint = GRAINE;
        for (Niveau n : values()) {
            if (etoiles >= n.seuil) {
                atteint = n;
            }
        }
        return atteint;
    }

    /** null au dernier niveau. */
    public Niveau getSuivant() {
        return this == ARBRE ? null : values()[ordinal() + 1];
    }

    public int getSeuil() { return seuil; }
    public String getIcone() { return icone; }
    public String getNom() { return nom; }
}
