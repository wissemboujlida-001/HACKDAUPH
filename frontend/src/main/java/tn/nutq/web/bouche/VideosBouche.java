package tn.nutq.web.bouche;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Vidéos de la bouche de l'enfant (Nutq Plus, avec l'accord du parent), pour son orthophoniste.
 * Une vidéo par exercice et par séance : celle du dernier essai analysé, comme l'avis de l'IA.
 * Rangées sur ce serveur dans nutq.videos.dossier/{patient}/{séance}/etape-{n}.webm, jamais sur GitHub.
 */
@Component
public class VideosBouche {

    private static final Logger JOURNAL = LoggerFactory.getLogger(VideosBouche.class);
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9-]{1,64}");
    private static final Pattern FICHIER = Pattern.compile("etape-(\\d{1,2})\\.webm");
    /** Une vidéo de la bouche de quelques secondes pèse bien moins. */
    private static final int TAILLE_MAX = 8 * 1024 * 1024;

    private final Path dossier;
    private final AccordsVideo accords;

    public VideosBouche(@Value("${nutq.videos.dossier:data/videos-bouche}") String dossier, AccordsVideo accords) {
        this.accords = accords;
        this.dossier = Path.of(dossier).toAbsolutePath().normalize();
    }

    /** Remplace la vidéo de cet exercice. Refuse un identifiant qui pourrait sortir du dossier. */
    public synchronized void enregistrer(String patientId, String seanceId, int etape, byte[] video) {
        if (!accords.donne(patientId) || video.length == 0 || video.length > TAILLE_MAX || etape < 1 || etape > 99) {
            return;
        }
        Path cible = fichierDe(patientId, seanceId, etape);
        try {
            Files.createDirectories(cible.getParent());
            Files.write(cible, video);
        } catch (IOException e) {
            JOURNAL.warn("Vidéo de la bouche non enregistrée : {}", e.getMessage());
        }
    }

    /** Les séances de ce patient qui ont un dossier de vidéos, terminées ou non. */
    public Set<String> seances(String patientId) {
        Path patient = dossierDe(patientId);
        if (!accords.donne(patientId) || !Files.isDirectory(patient)) {
            return Set.of();
        }
        try (Stream<Path> dossiers = Files.list(patient)) {
            return dossiers.filter(Files::isDirectory).map(d -> d.getFileName().toString())
                .filter(id -> ID.matcher(id).matches()).collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Quand la vidéo a été enregistrée. */
    public LocalDateTime date(String patientId, String seanceId, int etape) {
        try {
            return LocalDateTime.ofInstant(Files.getLastModifiedTime(fichierDe(patientId, seanceId, etape)).toInstant(),
                ZoneId.systemDefault());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Numéros des exercices de cette séance qui ont une vidéo. */
    public Set<Integer> etapes(String patientId, String seanceId) {
        Set<Integer> etapes = new TreeSet<>();
        Path seance = dossierDe(patientId).resolve(valide(seanceId));
        if (!accords.donne(patientId) || !Files.isDirectory(seance)) {
            return etapes;
        }
        try (Stream<Path> fichiers = Files.list(seance)) {
            fichiers.forEach(f -> {
                Matcher m = FICHIER.matcher(f.getFileName().toString());
                if (m.matches()) {
                    etapes.add(Integer.parseInt(m.group(1)));
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return etapes;
    }

    public Optional<Path> video(String patientId, String seanceId, int etape) {
        Path f = fichierDe(patientId, seanceId, etape);
        return accords.donne(patientId) && Files.isRegularFile(f) ? Optional.of(f) : Optional.empty();
    }

    /** Sérialise les changements de consentement avec les écritures vidéo en cours. */
    public synchronized void consentement(String patientId, boolean accord) {
        if (accord) {
            if (!accords.donne(patientId)) {
                supprimer(patientId);
                accords.donner(patientId);
            }
        } else {
            accords.retirer(patientId);
            supprimer(patientId);
        }
    }

    private void supprimer(String patientId) {
        try {
            FileSystemUtils.deleteRecursively(dossierDe(patientId));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path fichierDe(String patientId, String seanceId, int etape) {
        return dossierDe(patientId).resolve(valide(seanceId)).resolve("etape-" + etape + ".webm");
    }

    private Path dossierDe(String patientId) {
        Path p = dossier.resolve(valide(patientId)).normalize();
        if (!p.startsWith(dossier)) {
            throw new IllegalArgumentException("identifiant refusé");
        }
        return p;
    }

    private static String valide(String id) {
        if (id == null || !ID.matcher(id).matches()) {
            throw new IllegalArgumentException("identifiant refusé");
        }
        return id;
    }
}
