package tn.nutq.web.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Statistiques des fautes d'un patient, calculées par le moteur IA (POST /bilan) à partir des essais gardés ici.
 * reussite, debut et fin sont des pourcentages ; debut et fin comparent la première et la dernière séance.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StatistiquesFautes(int nbSeances, int nbEssais, List<Lettre> lettresDifficiles, List<Mot> motsDifficiles,
                                 List<FauteFrequente> fautesFrequentes) {

    /** Une lettre (un son) : combien de fois elle a été dite, ratée, oubliée, et ce que l'enfant dit à la place. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Lettre(String langue, String son, String lettre, int dite, int fausse, int reussite,
                         List<Remplacement> aLaPlace, int oubliee, List<String> mots, int debut, int fin, int nbSeances) {
        public boolean isDifficile() {
            return fausse > 0;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Remplacement(String son, String lettre, int fois) {
    }

    /** Un mot : combien de fois il a été lu, raté ou sauté, et les fautes faites dedans. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Mot(String langue, String mot, int dit, int rate, int saute, int reussite, List<FauteDansMot> fautes,
                      int debut, int fin, int nbSeances) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FauteDansMot(String lettre, String lettreDite, String operation, int fois) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FauteFrequente(String langue, String lettre, String lettreDite, String operation, String typeErreur,
                                 int fois, List<String> mots) {
    }
}
