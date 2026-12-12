package tn.nutq.web.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Résumé des séances d'un patient, montré à l'orthophoniste et aux parents. */
public record Avancement(int seances, List<FeedbackSeance> recentes, List<MotARevoir> motsARevoir) {

    private static final int RECENTES = 5;

    public record MotARevoir(String langue, String mot) {
    }

    /** @param feedbacks du plus récent au plus ancien */
    public static Avancement de(List<FeedbackSeance> feedbacks) {
        List<FeedbackSeance> recentes = feedbacks.stream().limit(RECENTES).toList();
        return new Avancement(feedbacks.size(), recentes, motsARevoir(recentes));
    }

    /** Mots ratés la dernière fois qu'ils ont été lus : un mot réussi depuis disparaît de la liste. */
    private static List<MotARevoir> motsARevoir(List<FeedbackSeance> feedbacks) {
        Set<MotARevoir> dejaVus = new HashSet<>();
        List<MotARevoir> resultat = new ArrayList<>();
        for (FeedbackSeance feedback : feedbacks) {
            Set<MotARevoir> lus = new HashSet<>();
            for (FeedbackSeance.Ligne ligne : feedback.lignes()) {
                if (!ligne.analysee()) {
                    continue;
                }
                ligne.mots().forEach(mot -> lus.add(new MotARevoir(feedback.langue(), mot)));
                for (String mot : ligne.motsARevoir()) {
                    MotARevoir aRevoir = new MotARevoir(feedback.langue(), mot);
                    if (!dejaVus.contains(aRevoir) && !resultat.contains(aRevoir)) {
                        resultat.add(aRevoir);
                    }
                }
            }
            dejaVus.addAll(lus);
        }
        return resultat;
    }
}
