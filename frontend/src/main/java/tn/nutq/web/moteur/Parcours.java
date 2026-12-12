package tn.nutq.web.moteur;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tn.nutq.web.model.FeedbackSeance;
import tn.nutq.web.model.Programme;
import tn.nutq.web.saisie.LecteurProgramme;
import tn.nutq.web.sauvegarde.Sauvegardes;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Parcours de l'enfant, son par son, avec les mots du moteur IA :
 * niveau 1 les syllabes, niveau 2 les mots, niveau 3 les phrases.
 * Une séance réussie (80 % des mots lus réussis) ouvre le niveau suivant ; après les phrases, le son suivant.
 * Le parent choisit le son (formule gratuite) ; les mots choisis par l'orthophoniste passent avant le parcours.
 * Quand le moteur ne répond pas, programme() est vide : la séance prend les mots de démonstration.
 * Le niveau de chaque enfant est gardé dans la base de données (Sauvegardes).
 */
@Component
@ConditionalOnProperty(name = "nutq.moteur.actif", havingValue = "true")
public class Parcours {

    public static final int NIVEAUX = 3;
    /** Pourcentage de mots réussis pour passer au niveau suivant. */
    public static final int SEUIL_REUSSITE = 80;
    private static final String[] NOMS = {"", "les syllabes", "les mots", "les phrases"};

    private static final Logger JOURNAL = LoggerFactory.getLogger(Parcours.class);

    /** seances : nombre de séances terminées, sert de graine pour varier l'ordre des exercices. */
    public record Etat(String langue, String son, int niveau, int seances) implements Serializable {
        public String getNomNiveau() {
            return nomNiveau(niveau);
        }
    }

    /** Ce qui change à la fin d'une séance. reussi : le niveau est réussi, l'enfant passe au suivant. */
    public record Passage(Etat avant, Etat apres, boolean reussi, int pourcentage) implements Serializable {
        public boolean isSonSuivant() {
            return !avant.son().equals(apres.son());
        }
    }

    /** Ce qui est gardé dans la base : les niveaux, et les mots choisis par l'orthophoniste. */
    private record Garde(Map<String, Etat> etats, Set<String> choisis) implements Serializable {
    }

    private static final String CLE = "parcours";

    private final MoteurClient moteur;
    private final EtatMoteur etatMoteur;
    /** null sans base de données : tout reste en mémoire. */
    private final Sauvegardes sauvegardes;
    private final Map<String, Etat> etats = new HashMap<>();
    /** Patient et langue dont l'orthophoniste a choisi les mots : le parcours ne s'applique pas. */
    private final Set<String> choisis = new HashSet<>();
    private final Map<String, Programme> cache = new HashMap<>();
    private Map<String, List<String>> sons = Map.of();

    public Parcours(MoteurClient moteur, EtatMoteur etatMoteur, ObjectProvider<Sauvegardes> sauvegardes) {
        this.moteur = moteur;
        this.etatMoteur = etatMoteur;
        this.sauvegardes = sauvegardes.getIfAvailable();
        if (this.sauvegardes != null) {
            this.sauvegardes.lire(CLE, Garde.class).ifPresent(g -> {
                etats.putAll(g.etats());
                choisis.addAll(g.choisis());
            });
        }
    }

    /** Appelé après chaque changement, sous le verrou de l'objet. */
    private void garder() {
        if (sauvegardes != null) {
            sauvegardes.ecrire(CLE, new Garde(new HashMap<>(etats), new HashSet<>(choisis)));
        }
    }

    public static String nomNiveau(int niveau) {
        return NOMS[Math.max(1, Math.min(niveau, NIVEAUX))];
    }

    /** Les sons du parcours dans une langue, dans l'ordre. Vide si le moteur ne répond pas. */
    public synchronized List<String> sons(String langue) {
        if (sons.isEmpty() && etatMoteur.disponible()) {
            try {
                Map<String, List<String>> lus = new HashMap<>();
                moteur.sons().forEach(s -> lus.computeIfAbsent(s.langue(), l -> new ArrayList<>()).add(s.son()));
                sons = Map.copyOf(lus);
            } catch (MoteurClient.Indisponible e) {
                etatMoteur.signalerPanne();
                JOURNAL.warn("Moteur IA indisponible pour la liste des sons : {}", e.getMessage());
            }
        }
        return sons.getOrDefault(langue(langue), List.of());
    }

    /** Pour le choix du parent : « fr-ch », « ar-ش »... */
    public List<String> choixDesParents() {
        List<String> choix = new ArrayList<>();
        for (String langue : List.of("fr", "ar")) {
            sons(langue).forEach(s -> choix.add(langue + "-" + s));
        }
        return choix;
    }

    public synchronized Etat etat(String patientId, String langue) {
        String l = langue(langue);
        Etat etat = etats.get(cle(patientId, l));
        if (etat == null) {
            List<String> liste = sons(l);
            return new Etat(l, liste.isEmpty() ? "" : liste.get(0), 1, 0);
        }
        return etat;
    }

    /** Vrai si les mots de ce patient viennent du parcours, faux si l'orthophoniste les a choisis. */
    public synchronized boolean suit(String patientId, String langue) {
        return !choisis.contains(cle(patientId, langue(langue)));
    }

    /** Le parent choisit le son à travailler : l'enfant repart du niveau 1 de ce son. */
    public synchronized void choisirSon(String patientId, String langue, String son) {
        Etat avant = etat(patientId, langue);
        etats.put(cle(patientId, avant.langue()), new Etat(avant.langue(), son, 1, avant.seances()));
        choisis.remove(cle(patientId, avant.langue()));
        garder();
    }

    /** L'orthophoniste a choisi les mots : ils remplacent le parcours dans cette langue. */
    public synchronized void motsChoisis(String patientId, String langue) {
        if (choisis.add(cle(patientId, langue(langue)))) {
            garder();
        }
    }

    /** La séance du niveau actuel. Vide si l'orthophoniste a choisi les mots, ou si le moteur ne répond pas. */
    public synchronized Optional<Programme> programme(String patientId, String langue) {
        if (!suit(patientId, langue)) {
            return Optional.empty();
        }
        Etat e = etat(patientId, langue);
        if (e.son().isEmpty()) {
            return Optional.empty();
        }
        String cleCache = e.langue() + "|" + e.son() + "|" + e.niveau() + "|" + e.seances();
        Programme connu = cache.get(cleCache);
        if (connu != null) {
            return Optional.of(connu);
        }
        if (!etatMoteur.disponible()) {
            return Optional.empty(); // mots de démonstration, sans attendre le moteur
        }
        try {
            MoteurClient.SeanceDuParcours s = moteur.parcours(e.langue(), e.son(), e.niveau(), e.seances());
            Programme programme = LecteurProgramme.lire(e.langue(), e.son(), String.join("\n", s.lignes()));
            cache.put(cleCache, programme);
            return Optional.of(programme);
        } catch (MoteurClient.Indisponible | IllegalArgumentException ex) {
            if (ex instanceof MoteurClient.Indisponible) {
                etatMoteur.signalerPanne();
            }
            JOURNAL.warn("Parcours indisponible ({} {} niveau {}) : {}", e.langue(), e.son(), e.niveau(), ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Fin d'une séance jouée avec les mots du parcours : niveau suivant si elle est réussie.
     * Vide si la séance ne venait pas du parcours (mots de l'orthophoniste, ou son changé pendant la séance).
     */
    public synchronized Optional<Passage> terminer(String patientId, Programme joue, FeedbackSeance feedback) {
        Etat avant = etat(patientId, joue.langue());
        if (!suit(patientId, joue.langue()) || !avant.son().equals(joue.son())) {
            return Optional.empty();
        }
        boolean reussi = feedback.getMotsLus() > 0 && feedback.getPourcentage() >= SEUIL_REUSSITE;
        Etat apres = new Etat(avant.langue(), avant.son(), avant.niveau(), avant.seances() + 1);
        if (reussi && avant.niveau() < NIVEAUX) {
            apres = new Etat(avant.langue(), avant.son(), avant.niveau() + 1, avant.seances() + 1);
        } else if (reussi) {
            List<String> liste = sons(avant.langue());
            int i = liste.indexOf(avant.son());
            String suivant = liste.isEmpty() ? avant.son() : liste.get((i + 1) % liste.size());
            apres = new Etat(avant.langue(), suivant, 1, avant.seances() + 1);
        }
        etats.put(cle(patientId, avant.langue()), apres);
        garder();
        return Optional.of(new Passage(avant, apres, reussi, feedback.getPourcentage()));
    }

    private static String langue(String langue) {
        return "ar".equalsIgnoreCase(langue) ? "ar" : "fr";
    }

    private static String cle(String patientId, String langue) {
        return patientId + "|" + langue;
    }
}
