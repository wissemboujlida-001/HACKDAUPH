package tn.nutq.web.model;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * Inscription d'un enfant, déjà vérifiée par LecteurInscription.
 * orthophonisteId peut être vide entre les deux étapes du parent, jamais quand elle arrive à PatientService.
 */
public record Inscription(String prenom, String nom, LocalDate naissance, String orthophonisteId) implements Serializable {
}
