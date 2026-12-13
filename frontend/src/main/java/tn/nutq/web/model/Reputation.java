package tn.nutq.web.model;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Un orthophoniste et ses avis : note moyenne, répartition et place dans la liste. */
public record Reputation(Orthophoniste orthophoniste, List<Avis> avis) {

    /** Chaque orthophoniste est classé comme s'il avait aussi 3 avis à 3,5 : un seul 5 étoiles ne suffit pas pour être premier. */
    private static final int AVIS_AJOUTES = 3;
    private static final double NOTE_AJOUTEE = 3.5;

    /** Les mieux recommandés d'abord, ceux qui n'ont pas encore d'avis à la fin. */
    public static final Comparator<Reputation> CLASSEMENT = Comparator.comparing((Reputation r) -> r.avis().isEmpty())
        .thenComparing(Comparator.comparingDouble(Reputation::score).reversed());

    public int getNombre() {
        return avis.size();
    }

    /** 0 s'il n'y a pas encore d'avis. */
    public double getMoyenne() {
        return avis.stream().mapToInt(Avis::note).average().orElse(0);
    }

    /** Moyenne affichée, par exemple « 4,6 ». */
    public String getMoyenneAffichee() {
        return String.format(Locale.FRENCH, "%.1f", getMoyenne());
    }

    /** L'avis écrit le plus récent, ou null s'il n'y a que des notes. */
    public Avis getDernierCommentaire() {
        return avis.stream().filter(a -> !a.commentaire().isEmpty()).findFirst().orElse(null);
    }

    /** Part des avis qui ont donné cette note, de 0 à 100. */
    public int pourcentage(int note) {
        return avis.isEmpty() ? 0 : (int) Math.round(100.0 * nombre(note) / avis.size());
    }

    public long nombre(int note) {
        return avis.stream().filter(a -> a.note() == note).count();
    }

    /** Moyenne prudente, de 1 à 5 : 3,5 sans avis. Sert aussi à Recommandation. */
    double score() {
        return (avis.stream().mapToInt(Avis::note).sum() + AVIS_AJOUTES * NOTE_AJOUTEE) / (avis.size() + AVIS_AJOUTES);
    }
}
