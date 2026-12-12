package tn.nutq.web.model;

import java.io.Serializable;

/**
 * Observation affichée aux parents.
 * statut : "acquis" ou "en-progres". La page choisit la couleur du badge.
 */
public record BilanParent(String son, String badge, String statut, String explication, String conseilMaison)
    implements Serializable {
}
