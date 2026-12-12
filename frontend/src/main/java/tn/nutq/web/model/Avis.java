package tn.nutq.web.model;

import java.time.LocalDate;

/**
 * Avis d'un parent sur un orthophoniste, affiché sans nom : il révélerait qu'un enfant est suivi.
 * note : de 1 à 5. commentaire et reponse peuvent être vides, jamais null.
 */
public record Avis(String id, int note, String commentaire, LocalDate date, String reponse) {
}
