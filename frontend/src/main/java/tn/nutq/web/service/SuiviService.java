package tn.nutq.web.service;

import tn.nutq.web.model.BilanParent;
import tn.nutq.web.model.FeedbackSeance;
import tn.nutq.web.model.InfosParents;

import java.util.List;

/** À fournir par le back-end : suivi de chaque patient, partagé par l'orthophoniste et les parents. */
public interface SuiviService {

    /** Appelé une seule fois par séance, quand l'enfant la termine. */
    void envoyerFeedback(String patientId, FeedbackSeance feedback);

    /** Du plus récent au plus ancien. Liste vide si l'enfant n'a pas encore joué. */
    List<FeedbackSeance> feedbacks(String patientId);

    /**
     * Remplace la séance qui a le même id, sans changer sa place dans la liste.
     * L'avis de l'IA (avisIa) doit être conservé à côté de la décision de l'orthophoniste (motsARevoir).
     */
    void enregistrerVerification(String patientId, FeedbackSeance verifiee);

    /** Nombre de feedbacks non lus par l'orthophoniste : ce sont les premiers de la liste. */
    int nonLus(String patientId);

    void marquerLus(String patientId);

    /** Jamais null. */
    InfosParents infosParents(String patientId);

    /** La longueur doit être contrôlée ici : 100 caractères pour le rendez-vous, 1000 pour le message. */
    void modifierInfosParents(String patientId, InfosParents infos);

    /** Observations affichées dans l'espace parents, de la plus récente à la plus ancienne. Liste vide s'il n'y en a pas encore. */
    List<BilanParent> bilansParents(String patientId);

    /**
     * L'orthophoniste écrit une observation de bilan : elle apparaît en premier dans l'espace parents.
     * Les longueurs doivent être contrôlées ici : 80 caractères pour le son, 1000 pour l'explication et le conseil.
     */
    default void ajouterBilanParent(String patientId, BilanParent bilan) {
        throw new UnsupportedOperationException("Observations de bilan non conservées par ce back-end");
    }

    /** Retire l'observation à cette place dans bilansParents. Ne fait rien si elle n'existe pas. */
    default void retirerBilanParent(String patientId, int index) {
        throw new UnsupportedOperationException("Observations de bilan non conservées par ce back-end");
    }
}
