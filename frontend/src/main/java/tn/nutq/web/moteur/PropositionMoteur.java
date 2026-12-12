package tn.nutq.web.moteur;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import tn.nutq.web.service.PropositionService;

import java.util.List;
import java.util.Set;

/** Propositions de mots et de phrases tirées du lexique du moteur IA (vérifié à la main). */
@Service
@Primary
@ConditionalOnProperty(name = "nutq.moteur.actif", havingValue = "true")
public class PropositionMoteur implements PropositionService {

    private static final Logger JOURNAL = LoggerFactory.getLogger(PropositionMoteur.class);
    private static final Set<String> TYPES = Set.of("mots", "syllabes", "phrases");

    private final MoteurClient moteur;
    private final EtatMoteur etat;

    public PropositionMoteur(MoteurClient moteur, EtatMoteur etat) {
        this.moteur = moteur;
        this.etat = etat;
    }

    @Override
    public List<String> proposer(String langue, String son, String type) {
        if (!TYPES.contains(type) || son.isBlank() || !etat.disponible()) {
            return List.of(); // la page dit que l'IA n'a rien proposé
        }
        try {
            return moteur.propositions("ar".equals(langue) ? "ar" : "fr", son.strip(), type);
        } catch (MoteurClient.Indisponible e) {
            etat.signalerPanne();
            JOURNAL.warn("Moteur IA indisponible pour les propositions : {}", e.getMessage());
            return List.of(); // la page dit que l'IA n'a rien proposé
        }
    }
}
