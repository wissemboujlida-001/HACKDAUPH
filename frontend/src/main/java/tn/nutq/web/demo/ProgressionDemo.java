package tn.nutq.web.demo;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tn.nutq.web.jeu.Badge;
import tn.nutq.web.jeu.Progression;
import tn.nutq.web.sauvegarde.Sauvegardes;
import tn.nutq.web.service.ProgressionService;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Étoiles, coupes et badges de chaque enfant, gardés dans la base de données (Sauvegardes) après chaque séance. */
@Service
@Profile("!backend")
public class ProgressionDemo implements ProgressionService {

    private static final String CLE = "progressions";

    private final Map<String, Progression> progressions = new ConcurrentHashMap<>();
    /** null sans base de données : tout reste en mémoire. */
    private final Sauvegardes sauvegardes;

    @SuppressWarnings("unchecked")
    public ProgressionDemo(ObjectProvider<Sauvegardes> sauvegardes) {
        this.sauvegardes = sauvegardes.getIfAvailable();
        if (this.sauvegardes != null) {
            this.sauvegardes.lire(CLE, HashMap.class).ifPresent(m -> progressions.putAll((Map<String, Progression>) m));
            if (!progressions.isEmpty()) {
                return;
            }
        }
        // Les trois séances inventées dans SuiviDemo
        ajouter(PatientDemo.LINA.id(), 25, 62, List.of(Badge.PREMIERE_SEANCE, Badge.PERSEVERANT));
    }

    @Override
    public Progression progression(String patientId) {
        return progressions.getOrDefault(patientId, new Progression(0, 0, Set.of()));
    }

    @Override
    public synchronized void ajouter(String patientId, int etoiles, int coupes, Collection<Badge> nouveaux) {
        progressions.merge(patientId, new Progression(etoiles, coupes, Set.copyOf(nouveaux)), (avant, gain) -> {
            Set<Badge> badges = new HashSet<>(avant.badges());
            badges.addAll(gain.badges());
            return new Progression(avant.etoiles() + gain.etoiles(), avant.coupes() + gain.coupes(), Set.copyOf(badges));
        });
        if (sauvegardes != null) {
            sauvegardes.ecrire(CLE, new HashMap<>(progressions));
        }
    }
}
