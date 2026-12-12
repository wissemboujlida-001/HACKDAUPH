package tn.nutq.web.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tn.nutq.web.jeu.Badge;
import tn.nutq.web.jeu.Progression;
import tn.nutq.web.service.ProgressionService;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** DÉMO : gardé en mémoire, les enfants retrouvent leur point de départ au redémarrage. */
@Service
@Profile("!backend")
public class ProgressionDemo implements ProgressionService {

    private final Map<String, Progression> progressions = new ConcurrentHashMap<>();

    public ProgressionDemo() {
        // Les trois séances inventées dans SuiviDemo
        ajouter(PatientDemo.LINA.id(), 25, 62, List.of(Badge.PREMIERE_SEANCE, Badge.PERSEVERANT));
    }

    @Override
    public Progression progression(String patientId) {
        return progressions.getOrDefault(patientId, new Progression(0, 0, Set.of()));
    }

    @Override
    public void ajouter(String patientId, int etoiles, int coupes, Collection<Badge> nouveaux) {
        progressions.merge(patientId, new Progression(etoiles, coupes, Set.copyOf(nouveaux)), (avant, gain) -> {
            Set<Badge> badges = new HashSet<>(avant.badges());
            badges.addAll(gain.badges());
            return new Progression(avant.etoiles() + gain.etoiles(), avant.coupes() + gain.coupes(), Set.copyOf(badges));
        });
    }
}
