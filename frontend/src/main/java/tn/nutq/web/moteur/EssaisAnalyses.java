package tn.nutq.web.moteur;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tn.nutq.web.model.DetailMot;
import tn.nutq.web.sauvegarde.Sauvegardes;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/**
 * Le détail lettre par lettre de chaque essai analysé par le moteur IA, pour les statistiques de l'orthophoniste.
 * Seuls les essais assez clairs sont gardés (comme pour les étoiles). Vide tant que le moteur n'est pas branché.
 * Gardé dans la base de données (Sauvegardes), un état par patient : « essais/p2 ».
 */
@Component
public class EssaisAnalyses {

    /** Au-delà, les plus anciens essais sont oubliés. */
    private static final int MAX_PAR_PATIENT = 2000;
    private static final DateTimeFormatter TRI = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    /** debutSeance : début de la séance, pour classer les séances dans l'ordre. */
    public record Essai(String seanceId, LocalDateTime debutSeance, String langue, int etape, List<DetailMot> details)
        implements Serializable {

        /** Clé de séance pour le moteur : triée comme du texte, elle suit l'ordre chronologique. */
        public String cleSeance() {
            return TRI.format(debutSeance) + "|" + seanceId;
        }
    }

    private static final String PREFIXE = "essais/";

    private final Map<String, LinkedList<Essai>> essais = new HashMap<>();
    /** null sans base de données : tout reste en mémoire. */
    private final Sauvegardes sauvegardes;

    @SuppressWarnings("unchecked")
    public EssaisAnalyses(ObjectProvider<Sauvegardes> sauvegardes) {
        this.sauvegardes = sauvegardes.getIfAvailable();
        if (this.sauvegardes != null) {
            this.sauvegardes.lireTout(PREFIXE, ArrayList.class).forEach((cle, liste) ->
                essais.put(cle.substring(PREFIXE.length()), new LinkedList<>((List<Essai>) liste)));
        }
    }

    public synchronized void ajouter(String patientId, Essai essai) {
        if (essai.details() == null || essai.details().isEmpty()) {
            return;
        }
        LinkedList<Essai> liste = essais.computeIfAbsent(patientId, id -> new LinkedList<>());
        liste.addLast(essai);
        if (liste.size() > MAX_PAR_PATIENT) {
            liste.removeFirst();
        }
        if (sauvegardes != null) {
            sauvegardes.ecrire(PREFIXE + patientId, new ArrayList<>(liste));
        }
    }

    /** Du plus ancien au plus récent. */
    public synchronized List<Essai> essais(String patientId) {
        return new ArrayList<>(essais.getOrDefault(patientId, new LinkedList<>()));
    }

    /** Pour POST /bilan du moteur. */
    public List<MoteurClient.EssaiPourBilan> pourLeBilan(String patientId) {
        return essais(patientId).stream()
            .map(e -> new MoteurClient.EssaiPourBilan(e.langue(), e.cleSeance(), e.details()))
            .toList();
    }
}
