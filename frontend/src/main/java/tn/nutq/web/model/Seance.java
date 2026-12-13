package tn.nutq.web.model;

import tn.nutq.web.jeu.Badge;
import tn.nutq.web.jeu.Recompense;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Séance en cours de l'enfant, conservée en session HTTP.
 * Dès le premier essai, le programme ne change plus : une modification de l'orthophoniste
 * s'applique à la séance suivante.
 */
public class Seance implements Serializable {

    /** Devient l'id du feedback envoyé à la fin : relie les vidéos de la bouche à la séance que vérifie l'orthophoniste. */
    private final String id = UUID.randomUUID().toString();
    private final LocalDateTime debut = LocalDateTime.now();
    private final Programme programme;
    private final Map<Integer, Integer> essaisParEtape = new HashMap<>();
    private final Map<Integer, List<String>> aRevoirParEtape = new HashMap<>();
    private final Set<String> motsReussis = new LinkedHashSet<>();
    private final Map<Integer, Integer> etoilesParEtape = new HashMap<>();
    private final Set<Integer> etapesPassees = new HashSet<>();
    private boolean terminee;
    private Recompense recompense;

    public Seance(Programme programme) {
        this.programme = programme;
    }

    /** Compte un nouvel essai et renvoie son numéro (1 pour le premier). */
    public synchronized int nouvelEssai(int etape) {
        return essaisParEtape.merge(etape, 1, Integer::sum);
    }

    public synchronized void enregistrer(int etape, List<String> reussis, List<String> aRevoir) {
        motsReussis.addAll(reussis);
        aRevoirParEtape.put(etape, List.copyOf(aRevoir));
        etoilesParEtape.merge(etape, calculerEtoiles(reussis.size(), aRevoir.size()), Math::max); // ne baisse jamais
    }

    /** 1 étoile pour avoir lu, 2 si au moins la moitié des mots sont réussis, 3 s'ils le sont tous. */
    static int calculerEtoiles(int reussis, int aRevoir) {
        if (aRevoir == 0) {
            return 3;
        }
        return reussis >= aRevoir ? 2 : 1;
    }

    public synchronized int etoiles(int etape) {
        return etoilesParEtape.getOrDefault(etape, 0);
    }

    public synchronized int getTotalEtoiles() {
        return etoilesParEtape.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Passe un exercice non lu, par exemple sans micro. Sans effet s'il a été lu. */
    public synchronized void passer(int etape) {
        if (etoiles(etape) == 0) {
            etapesPassees.add(etape);
        }
    }

    /** Lu ou passé : le suivant est ouvert. */
    public synchronized boolean faite(int etape) {
        return etoiles(etape) > 0 || etapesPassees.contains(etape);
    }

    public synchronized boolean isToutFait() {
        return IntStream.rangeClosed(1, programme.total()).allMatch(this::faite);
    }

    /** Vrai si tous les autres exercices sont faits : continuer terminera la séance. */
    public synchronized boolean estDerniere(int etape) {
        return IntStream.rangeClosed(1, programme.total()).allMatch(i -> i == etape || faite(i));
    }

    /** Premier exercice à faire, ou le dernier s'ils sont tous faits. */
    public synchronized int getProchaineEtape() {
        return IntStream.rangeClosed(1, programme.total()).filter(i -> !faite(i)).findFirst().orElse(programme.total());
    }

    public synchronized boolean isCommencee() {
        return !essaisParEtape.isEmpty() || !etapesPassees.isEmpty();
    }

    public int getMaximumEtoiles() {
        return 3 * programme.total();
    }

    /** Badges mérités pendant cette séance, déjà obtenus ou non. */
    public synchronized List<Badge> badgesMerites() {
        List<Badge> badges = new ArrayList<>();
        if (!etoilesParEtape.isEmpty()) {
            badges.add(Badge.PREMIERE_SEANCE);
        }
        if (essaisParEtape.values().stream().anyMatch(n -> n > 1)) {
            badges.add(Badge.PERSEVERANT);
        }
        if (getTotalEtoiles() == getMaximumEtoiles()) {
            badges.add(Badge.TOUTES_LES_ETOILES);
        }
        return badges;
    }

    /** Termine la séance. Renvoie false si elle l'était déjà, pour n'envoyer qu'un seul feedback. */
    public synchronized boolean terminer() {
        boolean premiereFois = !terminee;
        terminee = true;
        return premiereFois;
    }

    public synchronized FeedbackSeance feedback() {
        List<FeedbackSeance.Ligne> lignes = new ArrayList<>();
        for (int etape = 1; etape <= programme.total(); etape++) {
            lignes.add(new FeedbackSeance.Ligne(programme.libelle(etape),
                essaisParEtape.getOrDefault(etape, 0), aRevoirParEtape.containsKey(etape),
                aRevoirParEtape.getOrDefault(etape, List.of())));
        }
        return new FeedbackSeance(id, LocalDateTime.now(), programme.langue(), programme.son(), List.copyOf(lignes), false);
    }

    public synchronized List<String> getMotsReussis() { return new ArrayList<>(motsReussis); }
    public synchronized boolean isTerminee() { return terminee; }
    public synchronized Recompense getRecompense() { return recompense; }
    public synchronized void setRecompense(Recompense recompense) { this.recompense = recompense; }
    public String getId() { return id; }
    public LocalDateTime getDebut() { return debut; }
    public Programme getProgramme() { return programme; }
    public String getLangue() { return programme.langue(); }
}
