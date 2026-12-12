package tn.nutq.web.service;

import tn.nutq.web.model.Compte;

import java.util.Optional;

/** À fournir par le back-end : comptes des parents et des orthophonistes. */
public interface CompteService {

    /**
     * Vérifie un identifiant et un mot de passe.
     *
     * @return le compte, ou vide si l'un des deux est faux (sans préciser lequel)
     */
    Optional<Compte> verifier(String identifiant, String motDePasse);

    /**
     * Crée un compte avec le rôle PARENT. La saisie a déjà été vérifiée par LecteurCompte.
     * Le mot de passe doit être haché avant d'être enregistré.
     *
     * @throws IllegalArgumentException avec un message affichable si l'identifiant est déjà pris (sans tenir compte des majuscules)
     */
    Compte creerParent(String nom, String identifiant, String motDePasse);

    /**
     * Comme creerParent, avec le rôle ORTHOPHONISTE. Le compte n'a encore ni profil ni patient.
     * N'importe qui peut remplir ce formulaire : le métier doit être contrôlé avant de lui confier de vrais enfants.
     */
    Compte creerOrthophoniste(String nom, String identifiant, String motDePasse);
}
