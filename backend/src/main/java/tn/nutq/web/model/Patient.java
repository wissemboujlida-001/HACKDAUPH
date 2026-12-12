package tn.nutq.web.model;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.Period;

/**
 * Enfant inscrit.
 * id : apparaît dans les adresses, ne doit contenir aucune information personnelle.
 * identifiant : donné à l'inscription, l'enfant l'écrit pour entrer dans son espace.
 */
public record Patient(String id, String identifiant, String prenom, String nom, LocalDate naissance,
                      String orthophoniste) implements Serializable {

    public int getAge() {
        return Period.between(naissance, LocalDate.now()).getYears();
    }
}
