package tn.nutq.web.jeu;

/** Badges à collectionner. Ils récompensent l'effort autant que la réussite. */
public enum Badge {
    PREMIERE_SEANCE("🎈", "Première séance", "Tu as terminé ta première séance."),
    PERSEVERANT("💪", "Persévérant", "Tu as réessayé un exercice."),
    TOUTES_LES_ETOILES("🌟", "Toutes les étoiles", "Tu as gagné 3 étoiles à chaque exercice.");

    private final String icone;
    private final String nom;
    private final String description;

    Badge(String icone, String nom, String description) {
        this.icone = icone;
        this.nom = nom;
        this.description = description;
    }

    public String getIcone() { return icone; }
    public String getNom() { return nom; }
    public String getDescription() { return description; }
}
