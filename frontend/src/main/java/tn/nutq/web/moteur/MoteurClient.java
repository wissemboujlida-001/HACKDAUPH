package tn.nutq.web.moteur;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tn.nutq.web.model.DetailMot;
import tn.nutq.web.model.Retour;
import tn.nutq.web.model.StatistiquesFautes;
import tn.nutq.web.model.VideoConseil;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Appels au moteur IA Python (FastAPI, dossier backend du dépôt). Activé par nutq.moteur.actif=true.
 * Le navigateur ne parle jamais au moteur : seul ce serveur l'appelle, avec la clé nutq.moteur.cle si elle est définie.
 */
@Component
@ConditionalOnProperty(name = "nutq.moteur.actif", havingValue = "true")
public class MoteurClient {

    /** Ce que le moteur renvoie pour un essai (les autres champs sont ignorés). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Analyse(double confiance, List<String> motsStatuts, String feedbackMessage, String astuceTactile,
                          boolean erreurDetectee, List<String> messagesFautes, VideoConseil videoConseil,
                          List<DetailMot> details, Retour retour, Double niveauVoix) {
    }

    /** Un essai gardé, tel que POST /bilan l'attend. seance : trié comme du texte, il doit suivre l'ordre des séances. */
    public record EssaiPourBilan(String langue, String seance, List<DetailMot> details) {
    }

    private record DemandeBilan(List<EssaiPourBilan> essais) {
    }

    /** Une séance du parcours : un exercice par ligne, au format de LecteurProgramme. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SeanceDuParcours(String langue, String son, int niveau, int niveaux, List<String> lignes) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SonDuParcours(String langue, String son) {
    }

    /** Un mot découpé : toutes ses syllabes, et celles qui contiennent le son travaillé. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SyllabesDuMot(String mot, List<String> syllabes, List<String> aTravailler) {
        public SyllabesDuMot {
            syllabes = syllabes == null ? List.of() : syllabes;
            aTravailler = aTravailler == null ? List.of() : aTravailler;
        }
    }

    private record DemandeSyllabes(String langue, String son, List<String> mots) {
    }

    /** Le moteur ne connaît pas ce son (réponse 404). */
    public static class SonInconnu extends RuntimeException {
        public SonInconnu(String son) {
            super("son inconnu du moteur : " + son);
        }
    }

    /** Le moteur ne répond pas, ou répond par une erreur. */
    public static class Indisponible extends RuntimeException {
        public Indisponible(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final RestClient client;
    /** Pour /sante : une réponse rapide ou rien, pour ne jamais bloquer une page. */
    private final RestClient sante;
    /** Pour /voix : la première lecture d'un texte peut demander quelques secondes au moteur. */
    private final RestClient voix;
    private final ObjectMapper json;
    private final String adresse;

    public MoteurClient(RestClient.Builder fabrique, ObjectMapper json,
                        @Value("${nutq.ai.engine.url}") String adresse,
                        @Value("${nutq.moteur.cle:}") String cle) {
        // Le premier essai charge le modèle de reconnaissance : jusqu'à 2 minutes
        this.client = construire(fabrique, adresse, cle, Duration.ofSeconds(3), Duration.ofSeconds(120));
        this.sante = construire(fabrique, adresse, cle, Duration.ofSeconds(2), Duration.ofSeconds(3));
        this.voix = construire(fabrique, adresse, cle, Duration.ofSeconds(3), Duration.ofSeconds(20));
        this.json = json;
        this.adresse = adresse;
    }

    private static RestClient construire(RestClient.Builder fabrique, String adresse, String cle,
                                         Duration connexion, Duration lecture) {
        SimpleClientHttpRequestFactory delais = new SimpleClientHttpRequestFactory();
        delais.setConnectTimeout(connexion);
        delais.setReadTimeout(lecture);
        RestClient.Builder b = fabrique.clone().baseUrl(adresse).requestFactory(delais);
        if (!cle.isBlank()) {
            b.defaultHeader("X-Cle-Serveur", cle);
        }
        return b.build();
    }

    /** Adresse du moteur, pour le journal du serveur (jamais montrée dans les pages). */
    public String adresse() {
        return adresse;
    }

    /** GET /sante : vrai si le moteur répond, en 5 secondes au plus. */
    public boolean repond() {
        try {
            sante.get().uri("/sante").retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            return false;
        }
    }

    /**
     * GET /voix : le texte lu par la voix modèle du moteur (MP3). Arabe : voix tunisienne ; français : voix d'enfant.
     * Vide si le moteur ne peut pas produire cette voix (réponse 503 : pas d'internet à la première lecture...).
     */
    public Optional<byte[]> voix(String texte, String langue) {
        try {
            return voix.get()
                // Le texte passe en variable : il est encodé en entier, même avec des signes comme { } & +
                .uri(u -> u.path("/voix").queryParam("texte", "{texte}").queryParam("langue", "{langue}")
                    .build(texte, langue))
                .exchange((requete, reponse) -> {
                    MediaType type = reponse.getHeaders().getContentType();
                    if (!reponse.getStatusCode().is2xxSuccessful() || type == null || !"audio".equals(type.getType())) {
                        return Optional.<byte[]>empty();
                    }
                    byte[] mp3 = reponse.getBody().readAllBytes();
                    return mp3.length == 0 ? Optional.<byte[]>empty() : Optional.of(mp3);
                });
        } catch (RestClientException e) {
            throw new Indisponible("moteur injoignable", e);
        }
    }

    /**
     * Analyse un essai. Vide si le moteur n'a entendu aucune voix (réponse 422) : l'enfant doit relire.
     * @param payante        Nutq Plus : le moteur ajoute la vidéo YouTube de correction
     * @param son            son travaillé (« ch », « ش ») : le moteur juge d'abord ce son, comme la première version
     * @param niveauHabituel volume habituel de la voix de l'enfant (dB), ou null
     */
    public Optional<Analyse> analyser(byte[] audio, String nomFichier, String langue, List<String> mots,
                                      int etape, int essai, boolean payante, String son, Double niveauHabituel) {
        MultiValueMap<String, Object> formulaire = new LinkedMultiValueMap<>();
        formulaire.add("audio", new ByteArrayResource(audio) {
            @Override
            public String getFilename() {
                return nomFichier;
            }
        });
        formulaire.add("langue", langue);
        formulaire.add("mots", enJson(mots));
        formulaire.add("etape", String.valueOf(etape));
        formulaire.add("essai", String.valueOf(essai));
        formulaire.add("offre", payante ? "payante" : "gratuite");
        if (son != null && !son.isBlank()) {
            formulaire.add("son", son.strip());
        }
        if (niveauHabituel != null) {
            formulaire.add("niveauHabituel", String.valueOf(niveauHabituel));
        }
        try {
            return client.post().uri("/analyser").contentType(MediaType.MULTIPART_FORM_DATA).body(formulaire)
                .exchange((requete, reponse) -> {
                    if (reponse.getStatusCode().value() == 422) {
                        return Optional.<Analyse>empty(); // aucune voix, audio vide ou illisible
                    }
                    if (reponse.getStatusCode().isError()) {
                        throw new Indisponible("analyse refusée par le moteur : HTTP " + reponse.getStatusCode().value(), null);
                    }
                    return Optional.ofNullable(reponse.bodyTo(Analyse.class));
                });
        } catch (RestClientException e) {
            throw new Indisponible("moteur injoignable", e);
        }
    }

    /** Mots, syllabes ou phrases du lexique pour un son. Liste vide si le son est inconnu. */
    public List<String> propositions(String langue, String son, String type) {
        try {
            List<String> lignes = client.get()
                .uri(u -> u.path("/propositions").queryParam("langue", langue).queryParam("son", son)
                    .queryParam("type", type).build())
                .retrieve().body(new ParameterizedTypeReference<List<String>>() { });
            return lignes == null ? List.of() : lignes;
        } catch (RestClientException e) {
            throw new Indisponible("moteur injoignable", e);
        }
    }

    /** Les exercices d'une séance du parcours. graine : numéro de la séance, change l'ordre des exercices. */
    public SeanceDuParcours parcours(String langue, String son, int niveau, int graine) {
        try {
            return client.get()
                .uri(u -> u.path("/parcours").queryParam("langue", langue).queryParam("son", son)
                    .queryParam("niveau", niveau).queryParam("graine", graine).build())
                .retrieve().body(SeanceDuParcours.class);
        } catch (RestClientException e) {
            throw new Indisponible("moteur injoignable", e);
        }
    }

    /** Statistiques des fautes (lettres, mots, fautes fréquentes) calculées par le moteur, qui ne garde rien. */
    public StatistiquesFautes bilan(List<EssaiPourBilan> essais) {
        try {
            return client.post().uri("/bilan").contentType(MediaType.APPLICATION_JSON).body(new DemandeBilan(essais))
                .retrieve().body(StatistiquesFautes.class);
        } catch (RestClientException e) {
            throw new Indisponible("moteur injoignable", e);
        }
    }

    /** POST /syllabes : les mots coupés en syllabes, et celles qui contiennent le son travaillé. */
    public List<SyllabesDuMot> syllabes(String langue, String son, List<String> mots) {
        try {
            return client.post().uri("/syllabes").contentType(MediaType.APPLICATION_JSON)
                .body(new DemandeSyllabes("ar".equals(langue) ? "ar" : "fr", son, mots))
                .exchange((requete, reponse) -> {
                    if (reponse.getStatusCode().value() == 404) {
                        throw new SonInconnu(son);
                    }
                    if (reponse.getStatusCode().isError()) {
                        throw new Indisponible("découpage refusé par le moteur : HTTP " + reponse.getStatusCode().value(), null);
                    }
                    List<SyllabesDuMot> liste = reponse.bodyTo(new ParameterizedTypeReference<List<SyllabesDuMot>>() { });
                    return liste == null ? List.<SyllabesDuMot>of() : liste;
                });
        } catch (RestClientException e) {
            throw new Indisponible("moteur injoignable", e);
        }
    }

    /** Les sons du parcours, dans l'ordre, pour les deux langues. */
    public List<SonDuParcours> sons() {
        try {
            List<SonDuParcours> sons = client.get().uri("/parcours/sons").retrieve()
                .body(new ParameterizedTypeReference<List<SonDuParcours>>() { });
            return sons == null ? List.of() : sons;
        } catch (RestClientException e) {
            throw new Indisponible("moteur injoignable", e);
        }
    }

    private String enJson(List<String> mots) {
        try {
            return json.writeValueAsString(mots);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
