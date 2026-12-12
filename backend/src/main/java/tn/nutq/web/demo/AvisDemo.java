package tn.nutq.web.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tn.nutq.web.model.Avis;
import tn.nutq.web.model.Compte;
import tn.nutq.web.service.AvisService;

import java.time.LocalDate;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** DÉMO : avis inventés, gardés en mémoire et remis à zéro au redémarrage. */
@Service
@Profile("!backend")
public class AvisDemo implements AvisService {

    private record Depot(String orthophonisteId, String parent, Avis avis) {
    }

    /** Du plus récent au plus ancien. */
    private final LinkedList<Depot> depots = new LinkedList<>();

    public AvisDemo() {
        ajouter("o1", "", 4, 70, "Très bonne écoute. Les rendez-vous sont parfois difficiles à obtenir.",
            "Merci pour votre retour. J'ai ouvert de nouveaux créneaux le samedi matin.");
        ajouter("o2", "", 4, 52, "Séances sérieuses et conseils utiles pour la maison.", "");
        ajouter("o1", "", 5, 41, "Mon enfant y va avec le sourire.", "");
        ajouter("o1", "", 5, 23, "", "");
        ajouter("o3", "", 5, 20, "Très patiente avec les petits.", "");
        ajouter("o2", "", 3, 17, "Bon suivi, mais j'aurais aimé plus d'explications au début.", "");
        ajouter("o1", "parent2", 5, 6, "Elle explique tout clairement et nous donne des exercices simples à faire à la maison.", "");
    }

    private void ajouter(String orthophonisteId, String parent, int note, int ilYaJours, String commentaire, String reponse) {
        depots.addFirst(new Depot(orthophonisteId, parent,
            new Avis(UUID.randomUUID().toString(), note, commentaire, LocalDate.now().minusDays(ilYaJours), reponse)));
    }

    @Override
    public synchronized List<Avis> avis(String orthophonisteId) {
        return depots.stream().filter(d -> d.orthophonisteId().equals(orthophonisteId)).map(Depot::avis).toList();
    }

    @Override
    public synchronized Optional<Avis> avisDe(Compte parent, String orthophonisteId) {
        return depots.stream().filter(d -> estDe(d, parent, orthophonisteId)).map(Depot::avis).findFirst();
    }

    @Override
    public synchronized void enregistrer(Compte parent, String orthophonisteId, int note, String commentaire) {
        supprimer(parent, orthophonisteId);
        ajouter(orthophonisteId, parent.identifiant(), note, 0, commentaire, "");
    }

    @Override
    public synchronized void supprimer(Compte parent, String orthophonisteId) {
        depots.removeIf(d -> estDe(d, parent, orthophonisteId));
    }

    @Override
    public synchronized void repondre(String orthophonisteId, String avisId, String reponse) {
        depots.replaceAll(d -> {
            Avis a = d.avis();
            return d.orthophonisteId().equals(orthophonisteId) && a.id().equals(avisId)
                ? new Depot(orthophonisteId, d.parent(), new Avis(a.id(), a.note(), a.commentaire(), a.date(), reponse)) : d;
        });
    }

    private static boolean estDe(Depot depot, Compte parent, String orthophonisteId) {
        return depot.orthophonisteId().equals(orthophonisteId) && depot.parent().equals(parent.identifiant());
    }
}
