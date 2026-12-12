package tn.nutq.web.service;

import tn.nutq.web.model.Avis;
import tn.nutq.web.model.Compte;

import java.util.List;
import java.util.Optional;

/**
 * À fournir par le back-end : avis des parents sur les orthophonistes.
 * AvisController a déjà vérifié que le parent a un enfant suivi par cet orthophoniste.
 */
public interface AvisService {

    /** Du plus récent au plus ancien. Liste vide s'il n'y en a pas. */
    List<Avis> avis(String orthophonisteId);

    /** L'avis déjà donné par ce parent à cet orthophoniste. */
    Optional<Avis> avisDe(Compte parent, String orthophonisteId);

    /**
     * Un seul avis par parent et par orthophoniste : le nouveau remplace l'ancien.
     * La réponse de l'orthophoniste est alors effacée, car elle concernait l'ancien avis.
     * La saisie a déjà été vérifiée par LecteurAvis.
     */
    void enregistrer(Compte parent, String orthophonisteId, int note, String commentaire);

    /** Ne fait rien si ce parent n'a pas donné d'avis. */
    void supprimer(Compte parent, String orthophonisteId);

    /** Une réponse vide efface la réponse. Ne fait rien si l'avis n'existe pas chez cet orthophoniste. */
    void repondre(String orthophonisteId, String avisId, String reponse);
}
