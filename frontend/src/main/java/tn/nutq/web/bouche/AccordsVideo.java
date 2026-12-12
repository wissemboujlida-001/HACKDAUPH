package tn.nutq.web.bouche;

import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Accord écrit du parent pour filmer la bouche de son enfant pendant les exercices (Nutq Plus seulement).
 * Sans cet accord, la caméra ne s'ouvre pas et aucune vidéo n'est gardée.
 * DÉMO : gardé en mémoire. Le back-end devra conserver la date et le texte accepté, comme pour l'inscription.
 */
@Component
public class AccordsVideo {

    /** Texte accepté par le parent, affiché tel quel sur sa page. */
    public static final String TEXTE = "J'accepte que la bouche de mon enfant soit filmée pendant ses exercices. "
        + "Seule la zone de la bouche est enregistrée, pendant qu'il parle, et seul son orthophoniste peut voir ces vidéos. "
        + "Je peux retirer mon accord à tout moment : les vidéos sont alors supprimées.";

    private final Map<String, LocalDateTime> accords = new ConcurrentHashMap<>();

    public void donner(String patientId) {
        accords.put(patientId, LocalDateTime.now());
    }

    public void retirer(String patientId) {
        accords.remove(patientId);
    }

    public boolean donne(String patientId) {
        return accords.containsKey(patientId);
    }

    /** Date de l'accord, vide s'il n'a pas été donné. */
    public Optional<LocalDateTime> date(String patientId) {
        return Optional.ofNullable(accords.get(patientId));
    }
}
