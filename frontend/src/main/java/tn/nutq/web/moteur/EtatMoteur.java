package tn.nutq.web.moteur;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Le moteur IA répond-il ? Vérifié avec GET /sante au démarrage, puis au plus toutes les 15 secondes.
 * Quand il ne répond pas, le site continue : les séances prennent les mots de démonstration, l'orthophoniste
 * n'a pas de propositions, et la page d'exercice prévient que l'écoute de la voix ne marche pas.
 * L'analyse de la voix essaie toujours le moteur : elle ne donne jamais un faux résultat.
 */
@Component
@ConditionalOnProperty(name = "nutq.moteur.actif", havingValue = "true")
public class EtatMoteur {

    /** Durée pendant laquelle la dernière réponse compte, avant de redemander /sante. */
    static final Duration VALIDITE = Duration.ofSeconds(15);

    private static final Logger JOURNAL = LoggerFactory.getLogger(EtatMoteur.class);

    private final MoteurClient moteur;
    private boolean connu;
    private boolean disponible;
    private long verifieLe;

    public EtatMoteur(MoteurClient moteur) {
        this.moteur = moteur;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void auDemarrage() {
        verifier();
    }

    /** Vrai si le moteur a répondu il y a moins de 15 secondes, sinon redemande /sante. */
    public synchronized boolean disponible() {
        if (!connu || System.nanoTime() - verifieLe > VALIDITE.toNanos()) {
            verifier();
        }
        return disponible;
    }

    /** Redemande /sante tout de suite. */
    public synchronized void verifier() {
        noter(moteur.repond());
    }

    /** Un appel au moteur vient d'échouer : les pages suivantes ne l'attendent plus pendant 15 secondes. */
    public synchronized void signalerPanne() {
        noter(false);
    }

    /** Un appel au moteur vient de réussir. */
    public synchronized void signalerReponse() {
        noter(true);
    }

    private void noter(boolean repond) {
        if (!connu || repond != disponible) {
            if (repond) {
                JOURNAL.info("Moteur IA joignable : {}", moteur.adresse());
            } else {
                JOURNAL.warn("Moteur IA injoignable : {}. Les séances prennent les mots de démonstration et l'écoute "
                    + "de la voix ne marche pas. Lancez le moteur (backend/lancer_api.bat) ou vérifiez nutq.ai.engine.url.",
                    moteur.adresse());
            }
        }
        connu = true;
        disponible = repond;
        verifieLe = System.nanoTime();
    }
}
