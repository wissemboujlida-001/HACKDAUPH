package tn.nutq.web.model;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.Period;

/**
 * Enfant inscrit.
 * id : apparaît dans les adresses, ne doit contenir aucune information personnelle.
 * orthophoniste : son nom, ou vide avec la formule gratuite.
 * identifiant : donné à l'inscription, l'enfant l'écrit pour entrer dans son espace.
 */
public record Patient(String id, String identifiant, String prenom, String nom, LocalDate naissance,
                      String orthophoniste, OriginePlus originePlus) implements Serializable {

    /** Origine enregistrée à l'activation de Nutq Plus. Absente avant activation et dans les anciennes fiches. */
    public enum OriginePlus { CABINET, PLATEFORME }

    public Patient(String id, String identifiant, String prenom, String nom, LocalDate naissance, String orthophoniste) {
        this(id, identifiant, prenom, nom, naissance, orthophoniste, null);
    }

    public Patient activerPlus(String nomOrthophoniste, OriginePlus origine) {
        return new Patient(id, identifiant, prenom, nom, naissance, nomOrthophoniste, origine);
    }

    /** Nutq Plus : un orthophoniste suit l'enfant. Sinon, formule gratuite avec l'IA seule. */
    public boolean isSuivi() {
        return !orthophoniste.isEmpty();
    }

    public int getAge() {
        return Period.between(naissance, LocalDate.now()).getYears();
    }
}
