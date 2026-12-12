package tn.nutq.web.model;

/**
 * Orthophoniste proposé aux parents. id n'est pas son identifiant de connexion.
 * verifie : son diplôme a été contrôlé par une personne, pas seulement déclaré.
 */
public record Orthophoniste(String id, String nom, ProfilOrthophoniste profil, boolean verifie) {
}
