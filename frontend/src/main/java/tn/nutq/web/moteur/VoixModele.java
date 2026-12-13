package tn.nutq.web.moteur;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * La voix modèle du moteur IA pour le bouton « Écouter » : voix tunisienne en arabe, voix d'enfant en français.
 * Utile car la voix arabe manque souvent sur les ordinateurs et les téléphones.
 * Les MP3 déjà lus sont gardés en mémoire (300 au plus). Sans moteur, la page prend la voix de l'appareil.
 */
@Component
@ConditionalOnProperty(name = "nutq.moteur.actif", havingValue = "true")
public class VoixModele {

    private static final int MAX_EN_MEMOIRE = 300;
    private static final Logger JOURNAL = LoggerFactory.getLogger(VoixModele.class);

    private final MoteurClient moteur;
    private final EtatMoteur etat;

    /** Ordre d'utilisation : le MP3 le moins récemment lu part en premier. */
    private final Map<String, byte[]> memoire = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> plusAncien) {
            return size() > MAX_EN_MEMOIRE;
        }
    };

    public VoixModele(MoteurClient moteur, EtatMoteur etat) {
        this.moteur = moteur;
        this.etat = etat;
    }

    /** Le MP3 du texte. Vide si le moteur ne répond pas ou ne peut pas produire cette voix. */
    public Optional<byte[]> mp3(String texte, String langue) {
        String l = "ar".equals(langue) ? "ar" : "fr";
        String cle = l + "|" + texte;
        synchronized (memoire) {
            byte[] connu = memoire.get(cle);
            if (connu != null) {
                return Optional.of(connu);
            }
        }
        if (!etat.disponible()) {
            return Optional.empty();
        }
        try {
            Optional<byte[]> mp3 = moteur.voix(texte, l);
            mp3.ifPresent(m -> {
                synchronized (memoire) {
                    memoire.put(cle, m);
                }
            });
            return mp3;
        } catch (MoteurClient.Indisponible e) {
            etat.signalerPanne();
            JOURNAL.warn("Voix modèle indisponible : {}", e.getMessage());
            return Optional.empty();
        }
    }
}
