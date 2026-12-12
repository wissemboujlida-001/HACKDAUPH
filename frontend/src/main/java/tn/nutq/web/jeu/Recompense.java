package tn.nutq.web.jeu;

import java.io.Serializable;
import java.util.List;

/** Ce que l'enfant gagne à la fin d'une séance. */
public record Recompense(int etoiles, int maximum, List<Badge> nouveauxBadges, boolean niveauGagne) implements Serializable {

    public Coffre getCoffre() {
        return Coffre.pour(etoiles, maximum);
    }

    public int getCoupes() {
        return Coffre.coupes(etoiles, maximum);
    }
}
