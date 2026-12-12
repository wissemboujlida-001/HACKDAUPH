package tn.nutq.web.service;

import java.util.List;

/** À fournir par le back-end : l'IA propose des mots ou des phrases, l'orthophoniste choisit ensuite. */
public interface PropositionService {

    /**
     * @param langue "fr" ou "ar"
     * @param son    texte libre saisi par l'orthophoniste, par exemple "ch" ou "ش"
     * @param type   "mots" ou "phrases"
     * @return des lignes au format de LecteurProgramme, par exemple "cher/ch(e)" ; liste vide si rien à proposer
     */
    List<String> proposer(String langue, String son, String type);
}
