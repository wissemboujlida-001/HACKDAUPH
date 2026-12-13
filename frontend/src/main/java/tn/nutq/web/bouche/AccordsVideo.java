package tn.nutq.web.bouche;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tn.nutq.web.sauvegarde.Sauvegardes;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Accord écrit du parent pour filmer la bouche de son enfant pendant les exercices (Nutq Plus seulement).
 * Sans cet accord, la caméra ne s'ouvre pas et aucune vidéo n'est gardée.
 * La date de chaque accord est gardée dans la base de données (Sauvegardes) ; le texte accepté est TEXTE.
 */
@Component
public class AccordsVideo {

    /** Texte accepté par le parent, affiché tel quel sur sa page. */
    public static final String TEXTE = "J'accepte que la bouche de mon enfant soit filmée pendant ses exercices. "
        + "La caméra enregistre la zone de la bouche pendant qu'il parle. Mon enfant peut revoir son essai sur l'écran de lecture. "
        + "Seul son orthophoniste peut consulter les vidéos sauvegardées. "
        + "Je peux retirer mon accord à tout moment : les vidéos sont alors supprimées.";

    private static final String CLE = "accords-video";

    private final Map<String, LocalDateTime> accords = new ConcurrentHashMap<>();
    /** null sans base de données : tout reste en mémoire. */
    private final Sauvegardes sauvegardes;

    @SuppressWarnings("unchecked")
    public AccordsVideo(ObjectProvider<Sauvegardes> sauvegardes) {
        this.sauvegardes = sauvegardes.getIfAvailable();
        if (this.sauvegardes != null) {
            this.sauvegardes.lire(CLE, HashMap.class).ifPresent(m -> accords.putAll((Map<String, LocalDateTime>) m));
        }
    }

    public synchronized void donner(String patientId) {
        accords.put(patientId, LocalDateTime.now());
        garder();
    }

    public synchronized void retirer(String patientId) {
        accords.remove(patientId);
        garder();
    }

    private void garder() {
        if (sauvegardes != null) {
            sauvegardes.ecrire(CLE, new HashMap<>(accords));
        }
    }

    public boolean donne(String patientId) {
        return accords.containsKey(patientId);
    }

    /** Date de l'accord, vide s'il n'a pas été donné. */
    public Optional<LocalDateTime> date(String patientId) {
        return Optional.ofNullable(accords.get(patientId));
    }
}
