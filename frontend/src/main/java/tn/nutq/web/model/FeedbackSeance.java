package tn.nutq.web.model;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Compte rendu envoyé à l'orthophoniste quand l'enfant termine sa séance.
 * verifiee : l'orthophoniste a confirmé ou corrigé les résultats de l'IA.
 */
public record FeedbackSeance(String id, LocalDateTime date, String langue, String son, List<Ligne> lignes, boolean verifiee)
    implements Serializable {

    /** Nouvelle séance, pas encore vérifiée. */
    public FeedbackSeance(LocalDateTime date, String langue, String son, List<Ligne> lignes) {
        this(UUID.randomUUID().toString(), date, langue, son, lignes, false);
    }

    /**
     * essais vaut 0 si l'exercice n'a pas été lu. analysee vaut false si aucun essai n'était assez clair.
     * motsARevoir : le résultat à utiliser partout, corrigé par l'orthophoniste s'il a vérifié la séance.
     * avisIa : les mots à revoir selon l'IA au dernier essai analysé. Il ne change jamais.
     */
    public record Ligne(String exercice, int essais, boolean analysee, List<String> motsARevoir, List<String> avisIa)
        implements Serializable {

        public Ligne(String exercice, int essais, boolean analysee, List<String> avisIa) {
            this(exercice, essais, analysee, avisIa, avisIa);
        }

        public List<String> mots() {
            return List.of(exercice.split(" "));
        }

        /** Un mot répété dans l'exercice n'est vérifié qu'une fois. */
        public List<String> motsAVerifier() {
            return analysee ? mots().stream().distinct().toList() : List.of();
        }

        private Ligne corriger(Set<String> aRevoir) {
            List<String> decision = new ArrayList<>(avisIa.stream().filter(aRevoir::contains).toList());
            mots().stream().filter(m -> aRevoir.contains(m) && !avisIa.contains(m)).forEach(decision::add);
            return new Ligne(exercice, essais, analysee, List.copyOf(decision), avisIa);
        }

        private long corrections() {
            return motsAVerifier().stream().filter(m -> motsARevoir.contains(m) != avisIa.contains(m)).count();
        }
    }

    /** @param aRevoir pour chaque ligne, dans l'ordre, les mots que l'orthophoniste juge à revoir */
    public FeedbackSeance verifier(List<Set<String>> aRevoir) {
        List<Ligne> corrigees = new ArrayList<>();
        for (int i = 0; i < lignes.size(); i++) {
            Ligne ligne = lignes.get(i);
            corrigees.add(ligne.analysee() ? ligne.corriger(aRevoir.get(i)) : ligne);
        }
        return new FeedbackSeance(id, date, langue, son, List.copyOf(corrigees), true);
    }

    public boolean isVerifiable() {
        return getMotsLus() > 0;
    }

    /** Nombre de mots que l'orthophoniste a jugés autrement que l'IA. */
    public long getCorrections() {
        return lignes.stream().mapToLong(Ligne::corrections).sum();
    }

    /** Mots des exercices analysés. Les exercices passés ou inaudibles ne comptent pas. */
    public int getMotsLus() {
        return lignes.stream().filter(Ligne::analysee).mapToInt(l -> l.mots().size()).sum();
    }

    public int getMotsReussis() {
        return getMotsLus() - lignes.stream().filter(Ligne::analysee).mapToInt(l -> l.motsARevoir().size()).sum();
    }

    /** Exercices lus au moins une fois, pour une séance en cours. */
    public long getExercicesLus() {
        return lignes.stream().filter(l -> l.essais() > 0).count();
    }

    /** De 0 à 100. */
    public int getPourcentage() {
        return getMotsLus() == 0 ? 0 : 100 * getMotsReussis() / getMotsLus();
    }
}
