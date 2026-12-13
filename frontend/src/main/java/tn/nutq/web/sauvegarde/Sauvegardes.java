package tn.nutq.web.sauvegarde;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Table « sauvegarde » de la base H2 : l'état des services du site (enfants, séances, étoiles, niveaux, essais
 * analysés, accords vidéo, observations), gardé après chaque changement et relu au démarrage.
 * Ainsi un redémarrage du site ne perd plus rien. Les comptes, les profils et les avis ont leurs propres tables.
 *
 * Chaque service range son état sous une clé (« suivi », « essais/p2 »...), en objets Java sérialisés.
 * Seules les classes du site, de java.util et de java.time peuvent être relues (filtre de désérialisation).
 * Si un état ne peut plus être relu (classe changée), le service repart de ses données de démonstration.
 */
@Component
@ConditionalOnProperty(name = "nutq.comptes.base", havingValue = "true", matchIfMissing = true)
public class Sauvegardes {

    private static final Logger JOURNAL = LoggerFactory.getLogger(Sauvegardes.class);

    /** Ce qui peut être relu : les données du site et les types simples de Java, rien d'autre. */
    private static final ObjectInputFilter FILTRE = ObjectInputFilter.Config.createFilter(
        "maxdepth=40;maxrefs=2000000;maxbytes=67108864;"
            + "tn.nutq.web.**;java.util.*;java.time.*;java.lang.Enum;java.lang.String;java.lang.Number;"
            + "java.lang.Integer;java.lang.Long;java.lang.Double;java.lang.Boolean;java.lang.Record;java.lang.Object;!*");

    private final JdbcClient base;

    public Sauvegardes(JdbcClient base) {
        this.base = base;
        base.sql("""
            CREATE TABLE IF NOT EXISTS sauvegarde (
                cle        VARCHAR(120) PRIMARY KEY,
                donnees    BLOB         NOT NULL,
                modifie_le TIMESTAMP    NOT NULL
            )""").update();
    }

    /** L'état gardé sous cette clé. Vide s'il n'existe pas, ou s'il ne peut plus être relu. */
    public <T extends Serializable> Optional<T> lire(String cle, Class<T> type) {
        Optional<byte[]> donnees = base.sql("SELECT donnees FROM sauvegarde WHERE cle = :c").param("c", cle)
            .query(byte[].class).optional();
        return donnees.flatMap(d -> relire(cle, d, type));
    }

    /** Tous les états dont la clé commence par ce préfixe (« essais/ »), par clé. */
    public <T extends Serializable> Map<String, T> lireTout(String prefixe, Class<T> type) {
        Map<String, T> tous = new LinkedHashMap<>();
        base.sql("SELECT cle, donnees FROM sauvegarde WHERE cle LIKE :p ORDER BY cle")
            .param("p", prefixe.replace("%", "\\%").replace("_", "\\_") + "%")
            .query((r, ligne) -> Map.entry(r.getString("cle"), r.getBytes("donnees"))).list()
            .forEach(e -> relire(e.getKey(), e.getValue(), type).ifPresent(v -> tous.put(e.getKey(), v)));
        return tous;
    }

    /** Remplace l'état gardé sous cette clé. */
    public void ecrire(String cle, Serializable etat) {
        byte[] donnees = serialiser(etat);
        base.sql("MERGE INTO sauvegarde (cle, donnees, modifie_le) KEY (cle) VALUES (:c, :d, :le)")
            .param("c", cle).param("d", donnees).param("le", LocalDateTime.now()).update();
    }

    public void supprimer(String cle) {
        base.sql("DELETE FROM sauvegarde WHERE cle = :c").param("c", cle).update();
    }

    static byte[] serialiser(Serializable etat) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        try (ObjectOutputStream flux = new ObjectOutputStream(sortie)) {
            flux.writeObject(etat);
        } catch (IOException e) {
            throw new UncheckedIOException("état impossible à sauvegarder : " + etat.getClass().getName(), e);
        }
        return sortie.toByteArray();
    }

    private static <T> Optional<T> relire(String cle, byte[] donnees, Class<T> type) {
        try (ObjectInputStream flux = new ObjectInputStream(new ByteArrayInputStream(donnees))) {
            flux.setObjectInputFilter(FILTRE);
            return Optional.of(type.cast(flux.readObject()));
        } catch (IOException | ClassNotFoundException | ClassCastException e) {
            JOURNAL.warn("Sauvegarde « {} » illisible, données de démonstration à la place : {}", cle, e.toString());
            return Optional.empty();
        }
    }
}
