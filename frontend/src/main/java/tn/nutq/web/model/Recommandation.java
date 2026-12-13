package tn.nutq.web.model;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Place d'un orthophoniste dans la liste que voit un parent qui choisit Nutq Plus, et ce qui l'explique.
 * Seuls ceux qui correspondent à tous les critères du parent y sont. Ils sont classés selon
 * les avis des parents, puis le diplôme vérifié. Le calcul et le score restent internes : la page ne les montre pas. Aucun orthophoniste ne paie pour être mieux placé.
 *
 * score : de 0 à 100.
 */
public record Recommandation(Reputation reputation, int score, List<Raison> raisons) {

    private static final int POINTS_AVIS = 80;
    private static final int POINTS_DIPLOME = 20;

    /** Nutq travaille la prononciation : c'est la difficulté proposée tant que le parent n'en choisit pas une autre. */
    public static final String BESOIN_PAR_DEFAUT = "Articulation";
    public static final String LANGUE_PAR_DEFAUT = "Français";

    public enum Sens { POUR, CONTRE, NEUTRE }

    /** Une ligne de « En résumé ». Le texte se comprend sans la couleur ni le symbole. */
    public record Raison(Sens sens, String texte) {
        public String getSymbole() {
            return switch (sens) {
                case POUR -> "✓";
                case CONTRE -> "✗";
                case NEUTRE -> "•";
            };
        }

        public String getClasse() {
            return sens.name().toLowerCase(Locale.ROOT);
        }
    }

    /** Ce que le parent a indiqué sur la page. Vide : peu importe. villes : un ou plusieurs gouvernorats. Rien n'est enregistré. */
    public record Criteres(String langue, List<String> villes, String besoin) {

        /** Garde seulement les valeurs que la page propose, écrites comme dans la liste. */
        public static Criteres lire(String langue, List<String> villes, String besoin) {
            List<String> choisies = villes == null ? List.of()
                : ProfilOrthophoniste.GOUVERNORATS.stream().filter(g -> contient(villes, g)).toList();
            return new Criteres(parmi(langue, ProfilOrthophoniste.LANGUES_PARENTS), choisies,
                parmi(besoin, ProfilOrthophoniste.BESOINS_PARENTS));
        }

        private static String parmi(String saisie, List<String> possibles) {
            String c = cle(saisie == null ? "" : saisie);
            return possibles.stream().filter(p -> cle(p).equals(c)).findFirst().orElse("");
        }
    }

    /** Les mieux recommandés d'abord. */
    private static final Comparator<Recommandation> ORDRE = Comparator.comparingInt(Recommandation::score).reversed()
        .thenComparing(Comparator.comparingInt((Recommandation x) -> x.reputation().getNombre()).reversed())
        .thenComparing(x -> x.reputation().orthophoniste().nom(), Collator.getInstance(Locale.FRENCH));

    /** Seulement les orthophonistes qui correspondent à tous les critères. Liste vide s'il n'y en a pas. */
    public static List<Recommandation> classer(List<Reputation> reputations, Criteres criteres) {
        return reputations.stream().filter(r -> correspond(r.orthophoniste().profil(), criteres))
            .map(r -> evaluer(r, criteres)).sorted(ORDRE).toList();
    }

    /** Un critère vide ne cache personne. Plusieurs gouvernorats : l'un d'eux suffit. */
    private static boolean correspond(ProfilOrthophoniste profil, Criteres c) {
        return (c.langue().isEmpty() || contient(profil.langues(), c.langue()))
            && (c.besoin().isEmpty() || contient(profil.specialites(), c.besoin()))
            && (c.villes().isEmpty() || contient(c.villes(), profil.ville()));
    }

    /** Pour un orthophoniste qui correspond aux critères. */
    private static Recommandation evaluer(Reputation r, Criteres c) {
        List<Raison> raisons = new ArrayList<>();
        if (!c.langue().isEmpty()) {
            raisons.add(new Raison(Sens.POUR, "Parle " + minuscule(c.langue())));
        }
        if (!c.besoin().isEmpty()) {
            raisons.add(new Raison(Sens.POUR, "Spécialité : " + minuscule(c.besoin())));
        }
        if (!c.villes().isEmpty()) {
            raisons.add(new Raison(Sens.POUR, "Cabinet " + a(r.orthophoniste().profil().ville().strip())));
        }
        raisons.add(raisonAvis(r));
        boolean verifie = r.orthophoniste().verifie();
        raisons.add(verifie ? new Raison(Sens.POUR, "Diplôme vérifié") : new Raison(Sens.CONTRE, "Diplôme pas encore vérifié"));

        // Moyenne prudente des avis (3,5 sans avis) : un nouvel orthophoniste a sa chance, un seul 5 étoiles ne suffit pas.
        double points = POINTS_AVIS * (r.score() - 1) / 4 + (verifie ? POINTS_DIPLOME : 0);
        return new Recommandation(r, (int) Math.round(points), List.copyOf(raisons));
    }

    private static Raison raisonAvis(Reputation r) {
        if (r.getNombre() == 0) {
            return new Raison(Sens.NEUTRE, "Nouveau : pas encore d'avis de parents");
        }
        String texte = "Noté " + r.getMoyenneAffichee() + "/5 par " + r.getNombre() + (r.getNombre() == 1 ? " parent" : " parents");
        Sens sens = r.getMoyenne() >= 4 ? Sens.POUR : r.getMoyenne() < 3 ? Sens.CONTRE : Sens.NEUTRE;
        return new Raison(sens, texte);
    }

    /** Les gouvernorats choisis où aucun orthophoniste n'a encore de cabinet. */
    public static List<String> sansCabinet(List<String> villes, List<Orthophoniste> orthophonistes) {
        List<String> cabinets = orthophonistes.stream().map(o -> o.profil().ville()).toList();
        return villes.stream().filter(v -> !contient(cabinets, v)).toList();
    }

    /** « à Tunis », « au Kef ». */
    private static String a(String ville) {
        return ville.startsWith("Le ") ? "au " + ville.substring(3) : "à " + ville;
    }

    private static boolean contient(List<String> valeurs, String cherche) {
        return valeurs.stream().anyMatch(v -> cle(v).equals(cle(cherche)));
    }

    /** Sans accents, sans majuscules, sans espaces autour : « Gabès » et « gabes » sont la même ville. */
    static String cle(String texte) {
        return Normalizer.normalize(texte.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private static String minuscule(String texte) {
        return texte.toLowerCase(Locale.FRENCH);
    }
}
