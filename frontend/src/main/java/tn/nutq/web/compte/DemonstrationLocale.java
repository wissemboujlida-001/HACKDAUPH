package tn.nutq.web.compte;

import org.springframework.core.env.Environment;

import java.util.Set;

/** Les facilités de démonstration nécessitent une adresse d'écoute explicitement locale. */
public final class DemonstrationLocale {
    private static final Set<String> BOUCLE_LOCALE = Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1");

    private DemonstrationLocale() {
    }

    public static boolean liaisonLocale(Environment environnement) {
        return BOUCLE_LOCALE.contains(environnement.getProperty("server.address", ""));
    }

    public static boolean comptesActifs(Environment environnement) {
        return liaisonLocale(environnement) && environnement.getProperty("nutq.demo.comptes-actifs", Boolean.class, false);
    }
}
