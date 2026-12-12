package tn.nutq.web.demo;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tn.nutq.web.model.BilanParent;
import tn.nutq.web.model.FeedbackSeance;
import tn.nutq.web.model.FeedbackSeance.Ligne;
import tn.nutq.web.model.InfosParents;
import tn.nutq.web.sauvegarde.Sauvegardes;
import tn.nutq.web.service.SuiviService;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Séances envoyées par les enfants, vérifications de l'orthophoniste, messages et observations pour les parents.
 * Gardé dans la base de données (Sauvegardes) après chaque changement : un redémarrage ne perd rien.
 * Au tout premier démarrage, Lina a déjà trois séances inventées.
 */
@Service
@Profile("!backend")
public class SuiviDemo implements SuiviService {

    private static final int MAX_FEEDBACKS = 30;

    private static class Dossier {
        private final LinkedList<FeedbackSeance> feedbacks = new LinkedList<>();
        private int nonLus;
        private InfosParents infos = new InfosParents("", "");
        private final LinkedList<BilanParent> bilans = new LinkedList<>();
    }

    /** Ce qui est gardé dans la base : une copie des dossiers. */
    private record DossierGarde(List<FeedbackSeance> feedbacks, int nonLus, InfosParents infos, List<BilanParent> bilans)
        implements Serializable {
    }

    private record Etat(Map<String, DossierGarde> dossiers) implements Serializable {
    }

    private static final String CLE = "suivi";

    private final Map<String, Dossier> dossiers = new HashMap<>();
    /** null sans base de données (nutq.comptes.base=false) : tout reste en mémoire. */
    private final Sauvegardes sauvegardes;

    public SuiviDemo(ObjectProvider<Sauvegardes> sauvegardes) {
        this.sauvegardes = sauvegardes.getIfAvailable();
        Optional<Etat> garde = this.sauvegardes == null ? Optional.empty() : this.sauvegardes.lire(CLE, Etat.class);
        if (garde.isPresent()) {
            garde.get().dossiers().forEach((id, g) -> {
                Dossier d = dossier(id);
                d.feedbacks.addAll(g.feedbacks());
                d.nonLus = g.nonLus();
                d.infos = g.infos();
                d.bilans.addAll(g.bilans());
            });
            return;
        }
        demonstration();
        garder();
    }

    /** Les dossiers inventés du premier démarrage. */
    private void demonstration() {
        modifierInfosParents(PatientDemo.YOUSSEF.id(), new InfosParents("Mercredi 16 Décembre • 15h00", ""));
        String lina = PatientDemo.LINA.id();
        modifierInfosParents(lina, new InfosParents("Vendredi 18 Décembre • 10h30",
            "Lina fait de beaux efforts sur le son « r ». Continuez les petites séances, sans insister si elle fatigue."));
        envoyerFeedback(lina, seanceDeLina(5, List.of("rouge"), List.of("rat", "rit"), List.of("roue"), List.of("gros", "robot")));
        envoyerFeedback(lina, seanceDeLina(3, List.of(), List.of("rat"), List.of("roue"), List.of("gros", "robot")));
        marquerLus(lina);
        envoyerFeedback(lina, seanceDeLina(1, List.of(), List.of(), List.of("roue"), List.of("robot")));
        dossier(PatientDemo.YOUSSEF.id()).bilans.addAll(List.of(
            new BilanParent("Son « ch » (chat / شَمْسٌ)", "Bonne nouvelle • Bilinguisme", "acquis",
                "Youssef prononce parfaitement ce son en arabe. En français, il confond parfois visuellement les lettres « c+h » avec « s ». Ce n'est pas un trouble moteur.",
                "Jeu du train (1 min) : Faites le bruit du train « ch-ch-ch » ensemble en arrondissant bien les lèvres comme un bisou."),
            new BilanParent("Découpage des syllabes longues", "En progrès • Lecture", "en-progres",
                "L'activation des couleurs par syllabe a réduit ses hésitations de moitié sur les mots de 3 syllabes.",
                "Tapez dans les mains à chaque syllabe des prénoms de la famille (ex: You - ssef).")));
        dossier(lina).bilans.add(new BilanParent("Son « r »", "En progrès", "en-progres",
            "Lina réussit maintenant le « r » dans « rouge » et « rat ». Il reste difficile dans « roue » et « robot ».",
            "Cherchez ensemble trois objets rouges à la maison et dites leur couleur à voix haute."));
    }

    /** Les quatre listes donnent les mots à revoir de chaque exercice. */
    private static FeedbackSeance seanceDeLina(int ilYaJours, List<String> r1, List<String> r2, List<String> r3, List<String> r4) {
        return new FeedbackSeance(LocalDateTime.now().minusDays(ilYaJours), "fr", "r", List.of(
            new Ligne("rouge", 1, true, r1),
            new Ligne("Le rat rit", 2, true, r2),
            new Ligne("La roue tourne", 1, true, r3),
            new Ligne("Un gros robot", 2, true, r4)));
    }

    private Dossier dossier(String patientId) {
        return dossiers.computeIfAbsent(patientId, id -> new Dossier());
    }

    /** Appelé après chaque changement, sous le verrou de l'objet. */
    private void garder() {
        if (sauvegardes == null) {
            return;
        }
        Map<String, DossierGarde> copie = new HashMap<>();
        dossiers.forEach((id, d) -> copie.put(id,
            new DossierGarde(new ArrayList<>(d.feedbacks), d.nonLus, d.infos, new ArrayList<>(d.bilans))));
        sauvegardes.ecrire(CLE, new Etat(copie));
    }

    @Override
    public synchronized void envoyerFeedback(String patientId, FeedbackSeance feedback) {
        Dossier dossier = dossier(patientId);
        dossier.feedbacks.addFirst(feedback);
        if (dossier.feedbacks.size() > MAX_FEEDBACKS) {
            dossier.feedbacks.removeLast();
        }
        dossier.nonLus = Math.min(dossier.nonLus + 1, dossier.feedbacks.size());
        garder();
    }

    @Override
    public synchronized List<FeedbackSeance> feedbacks(String patientId) {
        return new ArrayList<>(dossier(patientId).feedbacks);
    }

    @Override
    public synchronized void enregistrerVerification(String patientId, FeedbackSeance verifiee) {
        dossier(patientId).feedbacks.replaceAll(f -> f.id().equals(verifiee.id()) ? verifiee : f);
        garder();
    }

    @Override
    public synchronized int nonLus(String patientId) {
        return dossier(patientId).nonLus;
    }

    @Override
    public synchronized void marquerLus(String patientId) {
        dossier(patientId).nonLus = 0;
        garder();
    }

    @Override
    public synchronized InfosParents infosParents(String patientId) {
        return dossier(patientId).infos;
    }

    @Override
    public synchronized void modifierInfosParents(String patientId, InfosParents infos) {
        dossier(patientId).infos = new InfosParents(nettoyer(infos.prochaineSeance(), 100), nettoyer(infos.message(), 1000));
        garder();
    }

    @Override
    public synchronized List<BilanParent> bilansParents(String patientId) {
        return new ArrayList<>(dossier(patientId).bilans);
    }

    @Override
    public synchronized void ajouterBilanParent(String patientId, BilanParent b) {
        dossier(patientId).bilans.addFirst(new BilanParent(nettoyer(b.son(), 80), nettoyer(b.badge(), 60), b.statut(),
            nettoyer(b.explication(), 1000), nettoyer(b.conseilMaison(), 1000)));
        garder();
    }

    @Override
    public synchronized void retirerBilanParent(String patientId, int index) {
        LinkedList<BilanParent> bilans = dossier(patientId).bilans;
        if (index >= 0 && index < bilans.size()) {
            bilans.remove(index);
            garder();
        }
    }

    private static String nettoyer(String texte, int max) {
        String propre = texte.strip();
        return propre.length() > max ? propre.substring(0, max) : propre;
    }
}
