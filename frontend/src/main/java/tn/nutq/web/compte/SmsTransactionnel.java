package tn.nutq.web.compte;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Un seul transport SMS est choisi pour chaque installation. */
@Component
public class SmsTransactionnel {
    private static final Logger JOURNAL = LoggerFactory.getLogger(SmsTransactionnel.class);
    private static final URI BREVO = URI.create("https://api.brevo.com/v3/transactionalSMS/send");
    private static final String INDISPONIBLE = "L'envoi par SMS est momentanément indisponible.";

    private final ObjectMapper json;
    private final String cle;
    private final String expediteur;
    private final List<String> indicatifs;
    private final String fournisseur;
    private final String baseInfobip;
    private final URI adresseTest;
    private final boolean configure;
    private final HttpClient client;

    @Autowired
    public SmsTransactionnel(ObjectMapper json, Environment reglages) {
        this(json, reglages, null);
    }

    SmsTransactionnel(ObjectMapper json, Environment reglages, URI adresseTest) {
        this.json = json;
        this.fournisseur = reglages.getProperty("nutq.sms.fournisseur", "infobip").strip().toLowerCase(Locale.ROOT);
        String prefixe = "nutq.sms." + fournisseur;
        this.cle = reglages.getProperty(prefixe + ".cle", "").strip();
        this.baseInfobip = reglages.getProperty("nutq.sms.infobip.base-url", "").strip();
        String nom = reglages.getProperty(prefixe + ".expediteur", "").strip();
        this.expediteur = nom.isEmpty() && fournisseur.equals("infobip") ? "InfoSMS" : nom;
        this.configure = reglages.containsProperty("nutq.sms.fournisseur") || !cle.isEmpty() || !nom.isEmpty() || !baseInfobip.isEmpty()
            || !reglages.getProperty("nutq.sms.brevo.cle", "").isBlank()
            || !reglages.getProperty("nutq.sms.brevo.expediteur", "").isBlank()
            || !reglages.getProperty("nutq.sms.infobip.cle", "").isBlank()
            || !reglages.getProperty("nutq.sms.infobip.expediteur", "").isBlank();
        String indicatifs = reglages.getProperty("nutq.sms.indicatifs", "+216");
        this.indicatifs = Arrays.stream(indicatifs.split(",")).map(String::strip).toList();
        this.adresseTest = adresseTest;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    /** Une configuration même incomplète engage le canal réel, afin qu'une erreur reste explicite. */
    public boolean configure() {
        return configure;
    }

    public void envoyer(String contact, String code) {
        if (cle.isEmpty() || !expediteur.matches("[a-zA-Z0-9]{3,11}|[0-9]{3,15}")
                || indicatifs.isEmpty() || indicatifs.stream().anyMatch(i -> !i.matches("\\+[1-9][0-9]{0,2}"))) {
            throw new IllegalStateException("L'envoi par SMS n'est pas configuré pour ce site.");
        }
        String numero = ContactTelephone.international(contact)
            .orElseThrow(() -> new IllegalStateException("Vérifiez le numéro de téléphone et son indicatif."));
        if (indicatifs.stream().noneMatch(numero::startsWith)) {
            throw new IllegalStateException("La vérification par SMS est indisponible pour cet indicatif.");
        }
        try {
            String texte = "Votre code Nutq est " + code + ". Il est valable " + VerificationContact.VALIDITE.toMinutes()
                + " minutes. Ne le partagez pas.";
            switch (fournisseur) {
                case "brevo" -> envoyerBrevo(numero, texte);
                case "infobip" -> envoyerInfobip(numero, texte);
                default -> throw new IllegalStateException("L'envoi par SMS n'est pas configuré pour ce site.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(INDISPONIBLE);
        } catch (IOException | IllegalArgumentException e) {
            JOURNAL.warn("La demande de SMS Nutq n'a pas pu être transmise.");
            throw new IllegalStateException(INDISPONIBLE);
        }
    }

    private HttpRequest.Builder requete(URI adresse, Map<String, ?> contenu) throws IOException {
        URI cible = adresseTest == null ? adresse : adresseTest.resolve(adresse.getRawPath());
        return HttpRequest.newBuilder(cible).timeout(Duration.ofSeconds(8))
            .header("Content-Type", "application/json").header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(contenu)));
    }

    private void envoyerBrevo(String numero, String texte) throws IOException, InterruptedException {
        var contenu = Map.of("sender", expediteur, "recipient", numero.substring(1), "type", "transactional", "content", texte);
        var demande = requete(BREVO, contenu).header("api-key", cle).build();
        int statut = client.send(demande, HttpResponse.BodyHandlers.discarding()).statusCode();
        if (statut != 201) throw refus(statut);
    }

    private void envoyerInfobip(String numero, String texte) throws IOException, InterruptedException {
        URI base = URI.create(baseInfobip);
        String hote = base.getHost();
        if (!"https".equalsIgnoreCase(base.getScheme()) || hote == null
                || !hote.toLowerCase(Locale.ROOT).matches("([a-z0-9-]+\\.)?api\\.infobip\\.com")
                || base.getUserInfo() != null || base.getPort() != -1 || base.getRawQuery() != null
                || base.getRawFragment() != null || !List.of("", "/").contains(base.getRawPath())) {
            throw new IllegalStateException("L'adresse du service SMS n'est pas configurée pour ce site.");
        }
        var message = Map.of("sender", expediteur, "destinations", List.of(Map.of("to", numero.substring(1))),
            "content", Map.of("text", texte));
        var demande = requete(base.resolve("/sms/3/messages"), Map.of("messages", List.of(message)))
            .header("Authorization", "App " + cle).build();
        var reponse = client.send(demande, HttpResponse.BodyHandlers.ofByteArray());
        int statut = reponse.statusCode();
        if (statut < 200 || statut >= 300) throw refus(statut);
        var resultats = json.readTree(reponse.body());
        var envoi = resultats == null ? null : resultats.path("messages").path(0);
        if (envoi == null || envoi.path("messageId").asText("").isBlank()
                || !List.of("PENDING", "DELIVERED").contains(envoi.path("status").path("groupName").asText())) {
            throw refus(statut);
        }
    }

    private IllegalStateException refus(int statut) {
        JOURNAL.warn("Demande de SMS Nutq refusée par le fournisseur (HTTP {}).", statut);
        return new IllegalStateException(INDISPONIBLE);
    }
}
