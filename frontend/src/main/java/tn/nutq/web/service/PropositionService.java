package tn.nutq.web.service;

import java.util.List;

/**
 * À fournir par le back-end : l'IA propose des mots ou des phrases.
 * L'orthophoniste choisit ensuite. Avec la formule gratuite, personne ne les relit avant l'enfant, sauf son parent :
 * elles doivent toutes convenir à un enfant de 6 à 12 ans.
 */
public interface PropositionService {

    /**
     * @param langue "fr" ou "ar"
     * @param son    texte libre de l'orthophoniste, ou son choisi par le parent, par exemple "ch" ou "ش"
     * @param type   "mots" ou "phrases"
     * @return des lignes au format de LecteurProgramme, par exemple "cher/ch(e)" ; liste vide si rien à proposer
     */
    List<String> proposer(String langue, String son, String type);
}
