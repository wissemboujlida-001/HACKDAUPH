package tn.nutq.web.service;

import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Inscription;
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.PaiementPlus;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.ProfilOrthophoniste;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** À fournir par le back-end : inscrit les patients et les relie à leurs parents et à leur orthophoniste. */
public interface PatientService {

    /**
     * Les enfants d'un parent, ou les patients d'un orthophoniste. Liste vide s'il n'y en a pas.
     * Cette liste décide de qui voit quoi : elle ne doit jamais contenir le patient d'un autre.
     */
    List<Patient> patientsDe(Compte compte);

    /** Les paiements simulés attribués au cabinet connecté, du plus récent au plus ancien. */
    List<PaiementPlus> paiementsDe(Compte orthophoniste);

    /**
     * Patient qui a cet identifiant, sans tenir compte des majuscules.
     * Vide si son parent ne l'a pas encore rejoint : sans accord, l'enfant ne peut pas jouer.
     */
    Optional<Patient> parIdentifiant(String identifiant);

    /** Orthophonistes qu'un parent peut choisir. Avec de vraies familles, seulement ceux dont le diplôme est vérifié. */
    List<Orthophoniste> orthophonistes();

    /**
     * Pour un parent : les orthophonistes qui suivent ses enfants, sans doublon. Il peut seulement noter ceux-là.
     * Pour un orthophoniste : sa propre fiche, ou une liste vide s'il n'a pas encore rempli son profil.
     */
    List<Orthophoniste> orthophonistesDe(Compte compte);

    /**
     * Crée la fiche de cet orthophoniste, ou remplace son profil.
     * Si l'année de ses débuts ou son diplôme change, la fiche n'est plus vérifiée.
     */
    void enregistrerProfil(Compte orthophoniste, ProfilOrthophoniste profil);

    /**
     * Enregistre l'enfant, crée son identifiant unique, et le relie à ce parent et à l'orthophoniste choisi.
     * Sans orthophonisteId, c'est la formule gratuite : seul le parent voit l'enfant.
     *
     * @throws IllegalArgumentException avec un message affichable si ce parent a déjà inscrit cet enfant
     */
    Patient inscrire(Compte parent, Inscription inscription);

    /**
     * L'enfant passe de la formule gratuite à Nutq Plus. Il garde son identifiant, son jeu et ses séances,
     * que l'orthophoniste voit à partir de maintenant. Avec un vrai paiement, refuser tant qu'il n'est pas confirmé.
     *
     * @throws IllegalArgumentException avec un message affichable si l'enfant est déjà suivi
     */
    Patient choisirOrthophoniste(Compte parent, String patientId, String orthophonisteId);

    /**
     * L'orthophoniste ajoute un patient qu'il suit au cabinet. Il le voit aussitôt et peut préparer ses mots.
     * Un code à usage unique est créé pour le parent.
     *
     * @throws IllegalArgumentException avec un message affichable si cet enfant est déjà dans sa liste
     */
    Patient ajouter(Compte orthophoniste, Inscription inscription);

    /** Code à donner au parent, ou vide si un parent a déjà rejoint ce patient. Réservé à son orthophoniste. */
    Optional<String> codeParent(String patientId);

    /** Vérifie le code et la naissance pour afficher la proposition de suivi, sans utiliser le code. */
    Patient previsualiserInvitation(Compte parent, String code, LocalDate naissance);

    /**
     * Le parent a donné son accord : l'enfant est relié à son compte et le code ne marche plus.
     * code : sans tenir compte des majuscules, des espaces et des tirets.
     *
     * @throws IllegalArgumentException avec un message affichable si le code et la date de naissance ne vont pas
     *                                  ensemble (sans dire lequel est faux), ou si ce parent a déjà inscrit cet enfant
     */
    Patient rejoindre(Compte parent, String code, LocalDate naissance);

    /** Supprime un patient ajouté par erreur. Ne fait rien si un parent l'a déjà rejoint. */
    void annulerAjout(Compte orthophoniste, String patientId);

    /** Le patient demandé, seulement s'il est relié à ce compte. */
    default Optional<Patient> trouver(Compte compte, String patientId) {
        return patientsDe(compte).stream().filter(p -> p.id().equals(patientId)).findFirst();
    }
}
