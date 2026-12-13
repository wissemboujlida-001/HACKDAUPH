package tn.nutq.web.jeu;

import java.io.Serializable;
import java.util.Set;

/** Total de l'enfant, toutes séances confondues. Le niveau s'en déduit. */
public record Progression(int etoiles, int coupes, Set<Badge> badges) implements Serializable {

    public Niveau getNiveau() {
        return Niveau.pour(etoiles);
    }

    /** Étoiles à gagner avant le niveau suivant, 0 au dernier niveau. */
    public int getManquantes() {
        Niveau suivant = getNiveau().getSuivant();
        return suivant == null ? 0 : suivant.getSeuil() - etoiles;
    }

    /** Avancement dans le niveau actuel, de 0 à 100. */
    public int getPourcentage() {
        Niveau niveau = getNiveau();
        Niveau suivant = niveau.getSuivant();
        return suivant == null ? 100
            : 100 * (etoiles - niveau.getSeuil()) / (suivant.getSeuil() - niveau.getSeuil());
    }

    public boolean possede(Badge badge) {
        return badges.contains(badge);
    }
}
