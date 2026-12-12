package tn.nutq.web.model;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;

/**
 * Réponse JSON lue par exercice.js. motsStatuts suit l'ordre des mots de la phrase :
 * "ok", "erreur", ou "doute" (pas sûr d'avoir bien entendu : l'enfant relit, rien n'est compté).
 * messagesFautes : chaque faute dite à l'enfant, toutes formules.
 * videoConseil : Nutq Plus seulement, null sinon ou s'il n'y a pas de vidéo vraiment adaptée.
 * retour : ce que la page affiche, calculé par le moteur IA comme la première version ; null en démonstration.
 * details : le détail lettre par lettre, gardé pour l'orthophoniste et jamais envoyé à la page.
 * niveauVoix : volume de la voix (dB), gardé par le serveur pour reconnaître la voix habituelle de l'enfant.
 */
public record ResultatAnalyse(
        double confiance,
        List<String> motsStatuts,
        String feedbackMessage,
        String astuceTactile,
        boolean erreurDetectee,
        List<String> messagesFautes,
        VideoConseil videoConseil,
        @JsonIgnore List<DetailMot> details,
        Retour retour,
        @JsonIgnore Double niveauVoix) {

    /** Sans le détail des fautes ni vidéo (démonstration). */
    public ResultatAnalyse(double confiance, List<String> motsStatuts, String feedbackMessage, String astuceTactile,
                           boolean erreurDetectee) {
        this(confiance, motsStatuts, feedbackMessage, astuceTactile, erreurDetectee, List.of(), null, List.of(), null, null);
    }

    /** Le même résultat, sans la vidéo : la formule gratuite n'y a pas droit. */
    public ResultatAnalyse sansVideo() {
        Retour r = retour == null ? null : retour.sansVideo();
        return videoConseil == null && r == retour ? this
            : new ResultatAnalyse(confiance, motsStatuts, feedbackMessage, astuceTactile, erreurDetectee, messagesFautes,
                null, details, r, niveauVoix);
    }

    /** Vrai si l'essai compte (étoiles, mots à revoir, statistiques) : jamais quand il y a un doute. */
    @JsonIgnore
    public boolean juge(double confianceMinimale) {
        if (retour != null) {
            return !motsStatuts.isEmpty() && motsStatuts.stream().noneMatch("doute"::equals);
        }
        return confiance >= confianceMinimale; // démonstration
    }
}
