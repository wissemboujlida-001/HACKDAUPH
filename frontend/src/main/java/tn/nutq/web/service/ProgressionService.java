package tn.nutq.web.service;

import tn.nutq.web.jeu.Badge;
import tn.nutq.web.jeu.Progression;

import java.util.Collection;

/** À fournir par le back-end : conserve les étoiles, les coupes et les badges de chaque patient. */
public interface ProgressionService {

    /** Jamais null : 0 étoile, 0 coupe et aucun badge pour un nouvel enfant. */
    Progression progression(String patientId);

    /** Appelé une seule fois par séance terminée. Un badge déjà obtenu n'est pas ajouté deux fois. */
    void ajouter(String patientId, int etoiles, int coupes, Collection<Badge> badges);
}
