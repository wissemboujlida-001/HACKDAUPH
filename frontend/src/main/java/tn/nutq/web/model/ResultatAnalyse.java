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

    /**
     * Formule gratuite : juste ou faux, mot par mot, et l'endroit de l'erreur (souligné), avec un message court.
     * Le détail des fautes, le conseil, « Entendu » et la vidéo font partie de Nutq Plus.
     * Le détail reste gardé par le serveur (details), jamais envoyé à la page.
     */
    public ResultatAnalyse vraiOuFaux(String langue) {
        boolean ar = "ar".equals(langue);
        long justes = motsStatuts.stream().filter("ok"::equals).count();
        boolean faux = motsStatuts.contains("erreur");
        String genre;
        String titre;
        if (retour != null && "rien".equals(retour.genre())) {
            genre = "rien";
            titre = retour.titre(); // personne n'a parlé, trop de bruit : à refaire, ce n'est pas un détail
        } else if (motsStatuts.contains("doute")) {
            genre = "doute";
            titre = ar ? "لَمْ أَسْمَعْ جَيِّدًا، أَعِدْ مِنْ فَضْلِكَ." : "Je n'ai pas bien entendu, tu peux répéter ?";
        } else if (motsStatuts.size() > 1) {
            genre = "phrase";
            titre = ar ? justes + "/" + motsStatuts.size() + " كَلِمَاتٌ صَحِيحَةٌ" : justes + "/" + motsStatuts.size() + " mots bien lus";
        } else if (!faux) {
            genre = "bravo";
            titre = ar ? "أَحْسَنْتَ! قُلْتَ الْكَلِمَةَ كُلَّهَا جَيِّدًا." : "Bravo ! Tout le mot est bien dit.";
        } else {
            genre = "presque";
            titre = ar ? "لَيْسَ بَعْدُ. اِسْتَمِعْ إِلَى النَّمُوذَجِ، ثُمَّ أَعِدْ." : "Pas encore. Écoute le modèle, puis réessaie.";
        }
        boolean montrer = faux && retour != null && !"doute".equals(genre) && !"rien".equals(genre);
        Retour simple = new Retour(genre, titre, montrer ? retour.endroitsDesErreurs() : List.of(), List.of(),
            "", "", "", "", "");
        return new ResultatAnalyse(confiance, motsStatuts, titre, "", faux, List.of(), null, details, simple, niveauVoix);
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
