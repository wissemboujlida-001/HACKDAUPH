package tn.nutq.web.model;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * Inscription d'un enfant, déjà vérifiée par LecteurInscription.
 * orthophonisteId est vide avec la formule gratuite, ou tant que le parent n'a pas choisi.
 */
public record Inscription(String prenom, String nom, LocalDate naissance, String orthophonisteId) implements Serializable {
}
