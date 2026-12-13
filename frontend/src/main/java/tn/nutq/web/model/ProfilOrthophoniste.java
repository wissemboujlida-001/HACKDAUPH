package tn.nutq.web.model;

import java.time.Year;
import java.util.List;

/**
 * Ce que l'orthophoniste écrit sur lui et que les parents lisent avant de choisir. Déjà vérifié par LecteurProfil.
 * debut : année de ses débuts, pour que l'expérience reste juste avec le temps.
 */
public record ProfilOrthophoniste(String ville, int debut, String diplome, List<String> specialites,
                                  List<String> langues, String presentation) {

    public static final List<String> SPECIALITES = List.of("Articulation", "Retard de langage", "Bilinguisme",
        "Bégaiement", "Problèmes de lecture", "Surdité", "Autisme");
    public static final List<String> LANGUES = List.of("Arabe", "Français", "Anglais");

    /** Les 24 gouvernorats de Tunisie : où se trouve le cabinet (ville). */
    public static final List<String> GOUVERNORATS = List.of("Ariana", "Béja", "Ben Arous", "Bizerte", "Gabès", "Gafsa",
        "Jendouba", "Kairouan", "Kasserine", "Kébili", "La Manouba", "Le Kef", "Mahdia", "Médenine", "Monastir", "Nabeul",
        "Sfax", "Sidi Bouzid", "Siliana", "Sousse", "Tataouine", "Tozeur", "Tunis", "Zaghouan");

    /** Ce que le parent peut choisir pour classer les orthophonistes : les langues et les difficultés de Nutq. */
    public static final List<String> LANGUES_PARENTS = List.of("Français", "Arabe");
    public static final List<String> BESOINS_PARENTS = SPECIALITES.subList(0, 5);

    public String getExperience() {
        int annees = Year.now().getValue() - debut;
        return annees < 1 ? "Débute cette année" : annees + (annees == 1 ? " an" : " ans") + " d'expérience";
    }
}
