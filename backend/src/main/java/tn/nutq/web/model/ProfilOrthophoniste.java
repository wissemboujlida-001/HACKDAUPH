package tn.nutq.web.model;

import java.time.Year;
import java.util.List;

/**
 * Ce que l'orthophoniste écrit sur lui et que les parents lisent avant de choisir. Déjà vérifié par LecteurProfil.
 * debut : année de ses débuts, pour que l'expérience reste juste avec le temps.
 */
public record ProfilOrthophoniste(String ville, int debut, String diplome, List<String> specialites,
                                  List<String> langues, String presentation) {

    public static final List<String> SPECIALITES = List.of("Articulation", "Retard de langage", "Bégaiement",
        "Dyslexie et lecture", "Bilinguisme", "Surdité", "Autisme");
    public static final List<String> LANGUES = List.of("Arabe", "Français", "Anglais");

    public String getExperience() {
        int annees = Year.now().getValue() - debut;
        return annees < 1 ? "Débute cette année" : annees + (annees == 1 ? " an" : " ans") + " d'expérience";
    }
}
