package tn.nutq.web.controller;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.nutq.web.moteur.EtatMoteur;

import java.util.Map;

/**
 * GET /etat-moteur : pour vérifier avant une démonstration que le site parle bien au moteur IA.
 * actif : nutq.moteur.actif=true. disponible : le moteur répond à /sante. Rien d'autre (pas d'adresse, pas de clé).
 */
@RestController
public class EtatMoteurController {

    private final ObjectProvider<EtatMoteur> etat;

    public EtatMoteurController(ObjectProvider<EtatMoteur> etat) {
        this.etat = etat;
    }

    @GetMapping("/etat-moteur")
    public Map<String, Boolean> etat() {
        EtatMoteur e = etat.getIfAvailable();
        if (e == null) {
            return Map.of("actif", false, "disponible", false);
        }
        e.verifier(); // réponse fraîche, pas celle d'il y a 15 secondes
        return Map.of("actif", true, "disponible", e.disponible());
    }
}
