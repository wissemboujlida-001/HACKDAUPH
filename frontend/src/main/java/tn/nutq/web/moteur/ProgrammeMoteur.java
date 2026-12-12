package tn.nutq.web.moteur;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import tn.nutq.web.model.Programme;
import tn.nutq.web.service.ProgrammeService;

/**
 * Les mots de chaque séance : ceux choisis par l'orthophoniste s'il y en a, sinon le niveau actuel du parcours.
 * Garde les programmes choisis dans le service d'origine (démonstration ou back-end), qui sert aussi de secours
 * quand le moteur IA ne répond pas.
 */
@Service
@Primary
@ConditionalOnProperty(name = "nutq.moteur.actif", havingValue = "true")
public class ProgrammeMoteur implements ProgrammeService {

    private final Parcours parcours;
    private final ObjectProvider<ProgrammeService> services;

    public ProgrammeMoteur(Parcours parcours, ObjectProvider<ProgrammeService> services) {
        this.parcours = parcours;
        this.services = services;
    }

    @Override
    public Programme programme(String patientId, String langue) {
        return parcours.programme(patientId, langue).orElseGet(() -> origine().programme(patientId, langue));
    }

    @Override
    public void enregistrer(String patientId, Programme programme) {
        origine().enregistrer(patientId, programme);
        parcours.motsChoisis(patientId, programme.langue());
    }

    /** Le service de programmes remplacé (démonstration ou back-end). */
    private ProgrammeService origine() {
        return services.orderedStream().filter(s -> s != this).findFirst()
            .orElseThrow(() -> new IllegalStateException("aucun service de programmes à compléter"));
    }
}
