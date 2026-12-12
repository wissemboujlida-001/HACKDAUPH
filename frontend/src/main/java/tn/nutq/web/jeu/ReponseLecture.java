package tn.nutq.web.jeu;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import tn.nutq.web.model.ResultatAnalyse;

/** Réponse envoyée à la page : le résultat de l'analyse, plus les étoiles calculées par le jeu. */
public record ReponseLecture(@JsonUnwrapped ResultatAnalyse analyse, int etoiles, int etoilesSeance) {
}
