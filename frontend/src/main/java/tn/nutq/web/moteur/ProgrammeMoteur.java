package tn.nutq.web.moteur;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import tn.nutq.web.model.Programme;
import tn.nutq.web.service.ProgrammeService;

import java.util.List;

/**
 * Les mots de chaque séance : ceux choisis par l'orthophoniste s'il y en a, sinon le niveau actuel du parcours.
 * Un parcours indisponible reste vide jusqu'à ce que le moteur fournisse les exercices.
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
        if (!parcours.suit(patientId, langue)) {
            return origine().programme(patientId, langue);
        }
        return parcours.programme(patientId, langue).orElseGet(() -> {
            Parcours.Etat etat = parcours.etat(patientId, langue);
            return new Programme(etat.langue(), etat.son(), "", List.of());
        });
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
