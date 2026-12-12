package tn.nutq.web.model;

import java.util.List;

/** Réponse JSON lue par exercice.js. motsStatuts suit l'ordre des mots de la phrase ("ok" ou "erreur"). */
public record ResultatAnalyse(
        double confiance,
        List<String> motsStatuts,
        String feedbackMessage,
        String astuceTactile,
        boolean erreurDetectee) {
}
