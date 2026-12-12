package tn.nutq.web.model;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Place d'un orthophoniste dans la liste que voit un parent qui choisit Nutq Plus, et ce qui l'explique.
 * Le calcul est simple et montré au parent : avis des parents, puis ce qui compte pour son enfant.
 * Aucun orthophoniste ne paie pour être mieux placé.
 *
 * score : de 0 à 100. parleLaLangue : vrai aussi quand le parent n'a pas choisi de langue.
 */
public record Recommandation(Reputation reputation, int score, boolean parleLaLangue, List<Raison> raisons) {

    /** Points de chaque critère. Un critère que le parent laisse sur « Peu importe » ne compte pas. */
    public static final int POINTS_AVIS = 40;
    public static final int POINTS_BESOIN = 20;
    public static final int POINTS_LANGUE = 20;
    public static final int POINTS_VILLE = 10;
    public static final int POINTS_DIPLOME = 10;

    /** Nutq travaille la prononciation : c'est la difficulté proposée tant que le parent n'en choisit pas une autre. */
    public static final String BESOIN_PAR_DEFAUT = "Articulation";

    public enum Sens { POUR, CONTRE, NEUTRE }

    /** Une ligne de « Pourquoi cette place ». Le texte se comprend sans la couleur ni le symbole. */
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

    /** Ce que le parent a indiqué sur la page. Chaîne vide : peu importe. Rien n'est enregistré. */
    public record Criteres(String langue, String ville, String besoin) {

        /**
         * Garde seulement les valeurs que la page propose, écrites comme dans la liste.
         * villes : celles des orthophonistes proposés (voir villes()).
         */
        public static Criteres lire(String langue, String ville, String besoin, List<String> villes) {
            return new Criteres(parmi(langue, ProfilOrthophoniste.LANGUES), parmi(ville, villes),
                parmi(besoin, ProfilOrthophoniste.SPECIALITES));
        }

        private static String parmi(String saisie, List<String> possibles) {
            String c = cle(saisie == null ? "" : saisie);
            return possibles.stream().filter(p -> cle(p).equals(c)).findFirst().orElse("");
        }
    }

    /** Un critère du barème et ses points, pour « Comment ce classement est calculé ». */
    public record Critere(String nom, int points) {
    }

    /** Les mieux recommandés d'abord. Ceux qui ne parlent pas la langue choisie viennent après tous les autres. */
    private static final Comparator<Recommandation> ORDRE = Comparator
        .comparing((Recommandation x) -> !x.parleLaLangue())
        .thenComparing(Comparator.comparingInt(Recommandation::score).reversed())
        .thenComparing(Comparator.comparingInt((Recommandation x) -> x.reputation().getNombre()).reversed())
        .thenComparing(x -> x.reputation().orthophoniste().nom(), Collator.getInstance(Locale.FRENCH));

    public static List<Recommandation> classer(List<Reputation> reputations, Criteres criteres) {
        return reputations.stream().map(r -> evaluer(r, criteres)).sorted(ORDRE).toList();
    }

    /** Les critères qui comptent avec ces choix, dans l'ordre où ils sont expliqués. */
    public static List<Critere> bareme(Criteres c) {
        List<Critere> liste = new ArrayList<>();
        liste.add(new Critere("Avis des parents", POINTS_AVIS));
        if (!c.besoin().isEmpty()) {
            liste.add(new Critere("Spécialité « " + minuscule(c.besoin()) + " »", POINTS_BESOIN));
        }
        if (!c.langue().isEmpty()) {
            liste.add(new Critere("Parle " + minuscule(c.langue()), POINTS_LANGUE));
        }
        if (!c.ville().isEmpty()) {
            liste.add(new Critere("Cabinet à " + c.ville(), POINTS_VILLE));
        }
        liste.add(new Critere("Diplôme vérifié", POINTS_DIPLOME));
        return liste;
    }

    static Recommandation evaluer(Reputation r, Criteres c) {
        ProfilOrthophoniste profil = r.orthophoniste().profil();
        List<Raison> raisons = new ArrayList<>();
        double points = 0;
        int maximum = POINTS_AVIS + POINTS_DIPLOME;

        boolean parle = true;
        if (!c.langue().isEmpty()) {
            maximum += POINTS_LANGUE;
            parle = contient(profil.langues(), c.langue());
            points += parle ? POINTS_LANGUE : 0;
            raisons.add(parle ? new Raison(Sens.POUR, "Parle " + minuscule(c.langue()))
                : new Raison(Sens.CONTRE, "Ne parle pas " + minuscule(c.langue())));
        }
        if (!c.besoin().isEmpty()) {
            maximum += POINTS_BESOIN;
            boolean specialiste = contient(profil.specialites(), c.besoin());
            points += specialiste ? POINTS_BESOIN : 0;
            raisons.add(specialiste ? new Raison(Sens.POUR, "Spécialité : " + minuscule(c.besoin()))
                : new Raison(Sens.CONTRE, "Sans la spécialité « " + minuscule(c.besoin()) + " »"));
        }

        // Moyenne prudente des avis (3,5 sans avis) : un nouvel orthophoniste a sa chance, un seul 5 étoiles ne suffit pas.
        points += POINTS_AVIS * (r.score() - 1) / 4;
        raisons.add(raisonAvis(r));

        if (!c.ville().isEmpty()) {
            maximum += POINTS_VILLE;
            boolean ici = cle(profil.ville()).equals(cle(c.ville()));
            points += ici ? POINTS_VILLE : 0;
            raisons.add(ici ? new Raison(Sens.POUR, "Cabinet à " + profil.ville().strip())
                : new Raison(Sens.CONTRE, "Cabinet à " + profil.ville().strip() + ", pas à " + c.ville()));
        }

        boolean verifie = r.orthophoniste().verifie();
        points += verifie ? POINTS_DIPLOME : 0;
        raisons.add(verifie ? new Raison(Sens.POUR, "Diplôme vérifié") : new Raison(Sens.CONTRE, "Diplôme pas encore vérifié"));

        return new Recommandation(r, (int) Math.round(100 * points / maximum), parle, List.copyOf(raisons));
    }

    private static Raison raisonAvis(Reputation r) {
        if (r.getNombre() == 0) {
            return new Raison(Sens.NEUTRE, "Nouveau : pas encore d'avis de parents");
        }
        String texte = "Noté " + r.getMoyenneAffichee() + "/5 par " + r.getNombre() + (r.getNombre() == 1 ? " parent" : " parents");
        Sens sens = r.getMoyenne() >= 4 ? Sens.POUR : r.getMoyenne() < 3 ? Sens.CONTRE : Sens.NEUTRE;
        return new Raison(sens, texte);
    }

    /** Les villes des orthophonistes, sans doublon (Tunis et tunis sont la même), dans l'ordre alphabétique. */
    public static List<String> villes(List<Orthophoniste> orthophonistes) {
        Map<String, String> parCle = new LinkedHashMap<>();
        orthophonistes.forEach(o -> parCle.putIfAbsent(cle(o.profil().ville()), o.profil().ville().strip()));
        return parCle.values().stream().sorted(Collator.getInstance(Locale.FRENCH)).toList();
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
