package tn.nutq.web.sauvegarde;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tn.nutq.web.model.FeedbackSeance;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Les séances commencées mais pas terminées : l'orthophoniste voit chaque exercice dès qu'il est lu.
 * À part des feedbacks (SuiviService) : elles ne comptent ni dans les progrès ni dans les séances à vérifier.
 * Une par enfant et par langue, gardée dans la base sous la clé « encours/p2/fr ». À la fin, le feedback la remplace.
 */
@Component
public class SeancesEnCours {

    private static final String PREFIXE = "encours/";

    private final Map<String, FeedbackSeance> seances = new HashMap<>();
    /** null sans base de données : tout reste en mémoire. */
    private final Sauvegardes sauvegardes;

    public SeancesEnCours(ObjectProvider<Sauvegardes> sauvegardes) {
        this.sauvegardes = sauvegardes.getIfAvailable();
        if (this.sauvegardes != null) {
            seances.putAll(this.sauvegardes.lireTout(PREFIXE, FeedbackSeance.class));
        }
    }

    /** Après chaque lecture. Une nouvelle séance remplace celle que l'enfant a abandonnée. */
    public synchronized void noter(String patientId, FeedbackSeance seance) {
        String cle = cle(patientId, seance.langue());
        seances.put(cle, seance);
        if (sauvegardes != null) {
            sauvegardes.ecrire(cle, seance);
        }
    }

    public synchronized void retirer(String patientId, String langue) {
        String cle = cle(patientId, langue);
        if (seances.remove(cle) != null && sauvegardes != null) {
            sauvegardes.supprimer(cle);
        }
    }

    /** La plus récente d'abord. Liste vide si l'enfant n'a rien commencé. */
    public synchronized List<FeedbackSeance> de(String patientId) {
        return Stream.of("fr", "ar").map(langue -> seances.get(cle(patientId, langue))).filter(Objects::nonNull)
            .sorted(Comparator.comparing(FeedbackSeance::date).reversed()).toList();
    }

    private static String cle(String patientId, String langue) {
        return PREFIXE + patientId + "/" + langue;
    }
}
