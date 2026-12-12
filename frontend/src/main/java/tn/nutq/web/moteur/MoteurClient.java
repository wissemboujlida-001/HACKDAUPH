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
                          List<DetailMot> details) {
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

    /** Le moteur ne répond pas, ou répond par une erreur. */
    public static class Indisponible extends RuntimeException {
        public Indisponible(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final RestClient client;
    private final ObjectMapper json;

    public MoteurClient(RestClient.Builder fabrique, ObjectMapper json,
                        @Value("${nutq.ai.engine.url}") String adresse,
                        @Value("${nutq.moteur.cle:}") String cle) {
        SimpleClientHttpRequestFactory connexion = new SimpleClientHttpRequestFactory();
        connexion.setConnectTimeout(Duration.ofSeconds(3));
        connexion.setReadTimeout(Duration.ofSeconds(120)); // le premier essai charge le modèle de reconnaissance
        RestClient.Builder b = fabrique.clone().baseUrl(adresse).requestFactory(connexion);
        if (!cle.isBlank()) {
            b.defaultHeader("X-Cle-Serveur", cle);
        }
        this.client = b.build();
        this.json = json;
    }

    /**
     * Analyse un essai. Vide si le moteur n'a entendu aucune voix (réponse 422) : l'enfant doit relire.
     * @param payante Nutq Plus : le moteur ajoute la vidéo YouTube de correction
     */
    public Optional<Analyse> analyser(byte[] audio, String nomFichier, String langue, List<String> mots,
                                      int etape, int essai, boolean payante) {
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
