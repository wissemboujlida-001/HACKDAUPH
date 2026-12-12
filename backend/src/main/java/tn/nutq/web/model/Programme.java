package tn.nutq.web.model;

import java.io.Serializable;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Ce que l'orthophoniste donne à travailler dans une langue.
 * texte : la saisie d'origine (un exercice par ligne) ; exercices : les mots prêts à afficher.
 */
public record Programme(String langue, String son, String texte, List<List<Mot>> exercices) implements Serializable {

    public int total() {
        return exercices.size();
    }

    /** Ramène un numéro d'étape reçu du navigateur dans les bornes du programme. */
    public int borner(int etape) {
        return Math.max(1, Math.min(etape, total()));
    }

    public List<Mot> exercice(int etape) {
        return exercices.get(borner(etape) - 1);
    }

    /** Texte simple d'un exercice, sans les repères de syllabes. */
    public String libelle(int etape) {
        return exercice(etape).stream().map(Mot::complet).collect(Collectors.joining(" "));
    }
}
