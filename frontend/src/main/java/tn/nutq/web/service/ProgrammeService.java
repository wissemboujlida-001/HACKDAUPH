package tn.nutq.web.service;

import tn.nutq.web.model.Programme;

/** À fournir par le back-end : mots et phrases de chaque patient, choisis par l'orthophoniste, ou proposés par l'IA avec la formule gratuite. */
public interface ProgrammeService {

    /** Programme actuel du patient pour "fr" ou "ar". Toute autre valeur donne le français. Jamais null. */
    Programme programme(String patientId, String langue);

    /** Remplace le programme de ce patient dans sa langue. La saisie a déjà été vérifiée par LecteurProgramme. */
    void enregistrer(String patientId, Programme programme);
}
