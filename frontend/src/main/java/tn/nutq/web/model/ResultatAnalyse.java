package tn.nutq.web.model;

import java.util.List;

/**
 * Réponse JSON lue par exercice.js. motsStatuts suit l'ordre des mots de la phrase ("ok" ou "erreur").
 * messagesFautes : chaque faute dite à l'enfant (« Dans « chat », tu as dit « s » au lieu de « ch ». »), toutes formules.
 * videoConseil : Nutq Plus seulement, null sinon ou s'il n'y a pas de vidéo vraiment adaptée.
 */
public record ResultatAnalyse(
        double confiance,
        List<String> motsStatuts,
        String feedbackMessage,
        String astuceTactile,
        boolean erreurDetectee,
        List<String> messagesFautes,
        VideoConseil videoConseil) {

    /** Sans le détail des fautes ni vidéo (démonstration). */
    public ResultatAnalyse(double confiance, List<String> motsStatuts, String feedbackMessage, String astuceTactile,
                           boolean erreurDetectee) {
        this(confiance, motsStatuts, feedbackMessage, astuceTactile, erreurDetectee, List.of(), null);
    }

    /** Le même résultat, sans la vidéo : la formule gratuite n'y a pas droit. */
    public ResultatAnalyse sansVideo() {
        return videoConseil == null ? this
            : new ResultatAnalyse(confiance, motsStatuts, feedbackMessage, astuceTactile, erreurDetectee, messagesFautes, null);
    }
}
