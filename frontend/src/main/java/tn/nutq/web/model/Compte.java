package tn.nutq.web.model;

import java.io.Serializable;

/** Personne connectée. Ne contient jamais le mot de passe. nom : affiché en haut de son espace. */
public record Compte(String identifiant, String nom, Role role) implements Serializable {

    public enum Role {
        PARENT("/parents"),
        ORTHOPHONISTE("/orthophoniste");

        private final String espace;

        Role(String espace) {
            this.espace = espace;
        }

        /** Adresse de la page d'accueil de ce rôle. */
        public String espace() {
            return espace;
        }
    }
}
