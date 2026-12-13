package tn.nutq.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.beans.factory.ObjectProvider;
import tn.nutq.web.bouche.VideosBouche;
import tn.nutq.web.model.FeedbackSeance;
import tn.nutq.web.moteur.EtatMoteur;
import tn.nutq.web.moteur.MoteurClient;
import tn.nutq.web.moteur.Parcours;
import tn.nutq.web.sauvegarde.Sauvegardes;
import tn.nutq.web.service.SuiviService;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Le site branché au moteur IA (nutq.moteur.actif=true), avec un faux moteur Python sur un port libre :
 * niveaux du parcours, fautes dites à l'enfant, vidéo YouTube et vidéo de la bouche réservées à Nutq Plus.
 */
@SpringBootTest(properties = {"nutq.moteur.actif=true",
    "nutq.demo.parent.identifiant=parent", "nutq.demo.parent2.identifiant=parent2",
    "nutq.demo.orthophoniste.identifiant=orthophoniste", "nutq.demo.orthophoniste2.identifiant=orthophoniste2"})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MoteurTest {

    private static final String YOUSSEF = "p1"; // Nutq Plus, parent « parent », orthophoniste « orthophoniste »

    private static HttpServer moteur;
    private static Path videos;
    /** Ce que le site a envoyé au faux moteur lors de la dernière analyse. */
    private static final AtomicReference<String> derniereOffre = new AtomicReference<>();
    private static final AtomicReference<String> derniersMots = new AtomicReference<>();
    private static final AtomicReference<String> dernierBilan = new AtomicReference<>("");
    /** Nombre de lectures demandées au faux moteur, par texte : le site garde les MP3 déjà reçus. */
    private static final Map<String, AtomicInteger> lecturesVoix = new ConcurrentHashMap<>();
    private static final AtomicReference<String> dernierSon = new AtomicReference<>("");
    private static final AtomicReference<String> dernierNiveau = new AtomicReference<>("");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SuiviService suivi;
    @Autowired
    private VideosBouche videosBouche;
    @Autowired
    private Parcours parcours;
    @Autowired
    private MoteurClient moteurClient;
    @Autowired
    private EtatMoteur etatMoteur;
    @Autowired
    private ObjectProvider<Sauvegardes> sauvegardes;

    @Value("${nutq.demo.parent.mot-de-passe}")
    private String motDePasseParent;
    @Value("${nutq.demo.orthophoniste.mot-de-passe}")
    private String motDePasseOrtho;

    private final MockHttpSession parent = new MockHttpSession();
    private final MockHttpSession enfant = new MockHttpSession();
    private final MockHttpSession ortho = new MockHttpSession();

    @DynamicPropertySource
    static void moteurFactice(DynamicPropertyRegistry proprietes) throws IOException {
        moteur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        moteur.createContext("/sante", e -> repondre(e, 200, "{\"statut\":\"ok\"}"));
        moteur.createContext("/voix", MoteurTest::voix);
        // « chapeau » : cha|peau, la syllabe « cha » contient le son ; « vache » : une seule syllabe
        moteur.createContext("/syllabes", e -> repondre(e, 200, """
            [{"mot":"chapeau","syllabes":["cha","peau"],"aTravailler":["cha"]},
             {"mot":"vache","syllabes":["vache"],"aTravailler":[]}]"""));
        moteur.createContext("/parcours/sons", e -> repondre(e, 200, """
            [{"langue":"fr","son":"ch"},{"langue":"fr","son":"s"},{"langue":"ar","son":"ش"}]"""));
        moteur.createContext("/parcours", MoteurTest::parcours);
        moteur.createContext("/propositions", e -> repondre(e, 200, "[\"chapeau\",\"cheval\"]"));
        moteur.createContext("/analyser", MoteurTest::analyser);
        moteur.createContext("/bilan", e -> {
            dernierBilan.set(new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            repondre(e, 200, """
                {"nbSeances":1,"nbEssais":2,
                 "lettresDifficiles":[{"langue":"fr","son":"ʃ","lettre":"ch","dite":3,"fausse":2,"reussite":33,
                   "aLaPlace":[{"son":"s","lettre":"s","fois":2}],"oubliee":0,"mots":["chat"],"debut":33,"fin":33,"nbSeances":1}],
                 "motsDifficiles":[{"langue":"fr","mot":"chat","dit":3,"rate":2,"saute":0,"reussite":33,
                   "fautes":[{"lettre":"ch","lettreDite":"s","son":"ʃ","sonDit":"s","operation":"substitution","fois":2}],
                   "debut":33,"fin":33,"nbSeances":1}],
                 "fautesFrequentes":[{"langue":"fr","son":"ʃ","lettre":"ch","sonDit":"s","lettreDite":"s","operation":"substitution",
                   "typeErreur":"ch → s (langue trop en avant)","fois":2,"mots":["chat"]}]}""");
        });
        moteur.start();
        videos = Files.createTempDirectory("nutq-videos");
        proprietes.add("nutq.ai.engine.url", () -> "http://127.0.0.1:" + moteur.getAddress().getPort());
        proprietes.add("nutq.videos.dossier", () -> videos.toString());
    }

    @AfterAll
    static void arreter() {
        moteur.stop(0);
    }

    /** Un faux MP3 : « MP3 langue texte ». */
    private static void voix(HttpExchange e) throws IOException {
        Map<String, String> q = requete(e.getRequestURI().getRawQuery());
        lecturesVoix.computeIfAbsent(q.get("texte"), t -> new AtomicInteger()).incrementAndGet();
        byte[] mp3 = ("MP3 " + q.get("langue") + " " + q.get("texte")).getBytes(StandardCharsets.UTF_8);
        e.getResponseHeaders().set("Content-Type", "audio/mpeg");
        e.sendResponseHeaders(200, mp3.length);
        e.getResponseBody().write(mp3);
        e.close();
    }

    /** Niveau 1 : syllabes, 2 : mots, 3 : phrases (lignes au format de LecteurProgramme). */
    private static void parcours(HttpExchange e) throws IOException {
        Map<String, String> q = requete(e.getRequestURI().getRawQuery());
        String son = q.get("son");
        String lignes = switch (q.get("niveau")) {
            case "1" -> son.equals("s") ? "\"saka\",\"siko\"" : "\"chaka\",\"chiko\""; // une syllabe par exercice
            case "2" -> son.equals("s") ? "\"sac\",\"soleil\"" : "\"chat\",\"vache\"";
            default -> "\"chat\",\"Le chat dort\"";
        };
        repondre(e, 200, """
            {"langue":"%s","son":"%s","cle":"x","niveau":%s,"niveaux":3,"lignes":[%s]}"""
            .formatted(q.get("langue"), son, q.get("niveau"), lignes));
    }

    /** Audio « SILENCE » : aucune voix (422). Audio « FAUTE » : le premier mot est raté. Sinon tout est réussi. */
    private static void analyser(HttpExchange e) throws IOException {
        String corps = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String offre = champ(corps, "offre");
        String mots = champ(corps, "mots");
        derniereOffre.set(offre);
        derniersMots.set(mots);
        dernierSon.set(champ(corps, "son"));
        dernierNiveau.set(champ(corps, "niveauHabituel"));
        if (corps.contains("SILENCE")) {
            repondre(e, 422, "{\"detail\":\"aucune voix\"}");
            return;
        }
        int nombre = mots.split("\",\"").length;
        if (corps.contains("DOUTE")) { // pas sûr d'avoir bien entendu : on fait relire
            repondre(e, 200, """
                {"offre":"%s","confiance":0.6,"motsStatuts":[%s],"feedbackMessage":"Redis","astuceTactile":"",
                 "erreurDetectee":false,"details":[],"messagesFautes":[],"videoConseil":null,"niveauVoix":-30.0,
                 "retour":{"genre":"doute","titre":"Je ne suis pas sûr d'avoir bien entendu « ch ». Redis le mot, s'il te plaît.",
                   "mots":[{"mot":"x","morceaux":[{"etat":"incertain","texte":"ch"},{"etat":"juste","texte":"a"}]}]}}"""
                .formatted(offre, String.join(",", java.util.Collections.nCopies(nombre, "\"doute\""))));
            return;
        }
        boolean faute = corps.contains("FAUTE");
        StringBuilder statuts = new StringBuilder();
        for (int i = 0; i < nombre; i++) {
            statuts.append(i == 0 ? "" : ",").append(faute && i == 0 ? "\"erreur\"" : "\"ok\"");
        }
        String video = faute && "payante".equals(offre)
            ? "{\"idYoutube\":\"nUu2udV0PKU\",\"url\":\"https://www.youtube.com/watch?v=nUu2udV0PKU\","
              + "\"urlIntegration\":\"https://www.youtube-nocookie.com/embed/nUu2udV0PKU\",\"titre\":\"Le son ch\","
              + "\"son\":\"ʃ\",\"sonDit\":\"s\",\"precise\":true,\"choisieParOrthophoniste\":false}"
            : "null";
        String details = faute
            ? "[{\"mot\":\"chat\",\"statut\":\"erreur\",\"motSaute\":false,\"sonsAttendus\":[\"ʃ\",\"a\"],\"entendu\":[\"s\",\"a\"],"
              + "\"fautes\":[{\"son\":\"ʃ\",\"lettre\":\"ch\",\"sonDit\":\"s\",\"lettreDite\":\"s\",\"operation\":\"substitution\","
              + "\"typeErreur\":\"ch → s\",\"position\":0,\"message\":\"Dans « chat », tu as dit « s » au lieu de « ch ».\"}]}]"
            : "[]";
        repondre(e, 200, """
            {"offre":"%s","confiance":0.95,"motsStatuts":[%s],"feedbackMessage":"%s","astuceTactile":"Astuce",
             "erreurDetectee":%s,"details":%s,"messagesFautes":[%s],"videoConseil":%s,"niveauVoix":-21.5,
             "retour":{"genre":"%s","titre":"%s","mots":[{"mot":"chat","morceaux":[{"etat":"%s","texte":"ch"},{"etat":"juste","texte":"at"}]}],
               "messages":[%s],"conseil":"%s","entendu":"Entendu : /s a/   —   attendu : /ʃ a/"}}"""
            .formatted(offre, statuts, faute ? "Presque !" : "Bravo !", faute, details,
                faute ? "\"Dans « chat », tu as dit « s » au lieu de « ch ».\"" : "", video,
                faute ? "presque" : "bravo", faute ? "Presque ! Regarde où est l'erreur, puis redis tout le mot." : "Bravo ! Tout le mot est bien dit.",
                faute ? "remplace" : "juste", faute ? "\"À la place de « ch », j'ai entendu « s ».\"" : "",
                faute ? "💡 Garde les lèvres en avant" : ""));
    }

    private static String champ(String corps, String nom) {
        int debut = corps.indexOf("name=\"" + nom + "\"");
        if (debut < 0) {
            return "";
        }
        int valeur = corps.indexOf("\r\n\r\n", debut) + 4;
        return corps.substring(valeur, corps.indexOf("\r\n", valeur));
    }

    private static Map<String, String> requete(String brute) {
        Map<String, String> q = new HashMap<>();
        for (String paire : brute.split("&")) {
            String[] kv = paire.split("=", 2);
            q.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8), URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
        }
        return q;
    }

    private static void repondre(HttpExchange e, int code, String json) throws IOException {
        byte[] octets = json.getBytes(StandardCharsets.UTF_8);
        e.getResponseHeaders().set("Content-Type", "application/json");
        e.sendResponseHeaders(code, octets.length);
        e.getResponseBody().write(octets);
        e.close();
    }

    @Test
    void leSiteVerifieLeMoteurEtLitLesMotsAvecLaVoixModele() throws Exception {
        mvc.perform(get("/etat-moteur")).andExpect(jsonPath("$.actif").value(true)).andExpect(jsonPath("$.disponible").value(true));

        entrer(enfant, "adam-9162");
        mvc.perform(post("/enfant/nouvelle").param("langue", "fr").session(enfant));
        String page = mvc.perform(get("/exercice").session(enfant)).andReturn().getResponse().getContentAsString();
        assertTrue(!page.contains("moteur-en-panne"), "le moteur répond : pas de message à l'enfant");
        List<String> mots = new ArrayList<>();
        Matcher m = Pattern.compile("data-mot=\"([^\"]+)\"").matcher(page);
        while (m.find()) {
            mots.add(m.group(1));
        }
        assertTrue(!mots.isEmpty());
        String mot = mots.get(0);
        String phrase = String.join(" ", mots);

        // Un mot, puis l'exercice entier : le MP3 du moteur, dans la langue de la séance
        mvc.perform(get("/exercice/voix").param("texte", mot).session(enfant))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("audio/mpeg"))
            .andExpect(content().bytes(("MP3 fr " + mot).getBytes(StandardCharsets.UTF_8)));
        mvc.perform(get("/exercice/voix").param("texte", " " + phrase + " ").session(enfant))
            .andExpect(content().bytes(("MP3 fr " + phrase).getBytes(StandardCharsets.UTF_8)));
        // Déjà lu : gardé par le site, le moteur n'est pas rappelé
        mvc.perform(get("/exercice/voix").param("texte", mot).session(enfant)).andExpect(status().isOk());
        assertEquals(1, lecturesVoix.get(mot).get());

        // Seulement les textes de la séance : ni un autre mot, ni sans être connecté comme enfant
        mvc.perform(get("/exercice/voix").param("texte", "bonjour & {x} +").session(enfant)).andExpect(status().isNotFound());
        mvc.perform(get("/exercice/voix").param("texte", "").session(enfant)).andExpect(status().isNotFound());
        assertTrue(!lecturesVoix.containsKey("bonjour & {x} +"));
        mvc.perform(get("/exercice/voix").param("texte", mot)).andExpect(status().is3xxRedirection());
    }

    @Test
    void lEnfantVoitLeRetourDeLaPremiereVersionEtUnDouteNeComptePas() throws Exception {
        MockHttpSession nour = new MockHttpSession(); // Nour : formule de son orthophoniste, mots du parcours
        entrer(nour, "nour-6475");
        mvc.perform(post("/enfant/nouvelle").param("langue", "fr").session(nour));
        mvc.perform(get("/exercice").session(nour)).andExpect(content().string(containsString("id=\"retour-mots\"")));

        // Pas sûr d'avoir bien entendu : le mot est gris, rien n'est compté, l'enfant redit
        analyser(nour, 1, "DOUTE")
            .andExpect(jsonPath("$.motsStatuts[0]").value("doute"))
            .andExpect(jsonPath("$.retour.genre").value("doute"))
            .andExpect(jsonPath("$.retour.mots[0].morceaux[0].etat").value("incertain"))
            .andExpect(jsonPath("$.etoiles").value(0))
            .andExpect(jsonPath("$.niveauVoix").doesNotExist()); // gardé par le serveur, jamais montré
        assertEquals("ch", dernierSon.get());
        assertEquals("", dernierNiveau.get()); // pas encore de voix habituelle

        // Le mot réussi apprend la voix habituelle de l'enfant, renvoyée au moteur à l'essai suivant
        analyser(nour, 1, "OK")
            .andExpect(jsonPath("$.retour.titre").value("Bravo ! Tout le mot est bien dit."))
            .andExpect(jsonPath("$.etoiles").value(3));
        analyser(nour, 2, "FAUTE")
            .andExpect(jsonPath("$.retour.messages[0]").value("À la place de « ch », j'ai entendu « s »."))
            .andExpect(jsonPath("$.retour.conseil").value("💡 Garde les lèvres en avant"))
            .andExpect(jsonPath("$.retour.mots[0].morceaux[0].etat").value("remplace"));
        assertEquals("-21.5", dernierNiveau.get());
    }

    @Test
    void lesMotsDeLOrthophonisteSontDecoupesPourAllerALaDifficulte() throws Exception {
        connecter(ortho, "orthophoniste", motDePasseOrtho);
        mvc.perform(post("/orthophoniste/patients/p3/programme").param("langue", "ar").param("son", "ch")
            .param("exercices", "chapeau\nvache\nLe chat dort").session(ortho));
        // L'orthophoniste voit toujours ses mots
        mvc.perform(get("/orthophoniste/patients/p3").session(ortho)).andExpect(content().string(containsString("chapeau")));

        MockHttpSession adam = new MockHttpSession();
        entrer(adam, "adam-9162");
        mvc.perform(post("/enfant/nouvelle").param("langue", "ar").session(adam));
        List<String> exercices = new ArrayList<>();
        for (int etape = 1; etape <= 5; etape++) {
            String page = mvc.perform(get("/exercice").param("etape", String.valueOf(etape)).session(adam))
                .andReturn().getResponse().getContentAsString();
            Matcher m = Pattern.compile("data-mot=\"([^\"]+)\"").matcher(page);
            List<String> mots = new ArrayList<>();
            while (m.find()) {
                mots.add(m.group(1));
            }
            exercices.add(String.join(" ", mots));
        }
        // « cha » avant « chapeau » ; « vache » d'une syllabe reste seul ; la phrase ne change pas
        assertEquals(List.of("cha", "chapeau", "vache", "Le chat dort", "Le chat dort"), exercices);
        analyser(adam, 1, "OK").andExpect(jsonPath("$.motsStatuts[0]").value("ok"));
        assertEquals("[\"cha\"]", derniersMots.get());
        // La voix modèle lit aussi la syllabe
        mvc.perform(get("/exercice/voix").param("texte", "cha").session(adam)).andExpect(status().isOk());
    }

    @Test
    void laFormuleGratuiteMonteDeNiveauEtDitLesFautesSansVideo() throws Exception {
        // Le parent inscrit un enfant avec la formule gratuite
        connecter(parent, "parent", motDePasseParent);
        mvc.perform(post("/parents/inscription").session(parent).param("prenom", "Zaid").param("nom", "Test")
            .param("naissance", LocalDate.now().minusYears(8).toString()));
        String page = mvc.perform(post("/parents/inscription/formule").param("accord", "true").session(parent))
            .andReturn().getResponse().getRedirectedUrl();
        String id = page.substring(page.indexOf("enfant=") + 7);

        // Les sons viennent du moteur ; l'enfant commence au niveau 1, les syllabes
        mvc.perform(get(page).session(parent))
            .andExpect(content().string(containsString("Français : s")))
            .andExpect(content().string(containsString("niveau 1 sur 3 : les syllabes")))
            .andExpect(content().string(containsString("chaka")));
        mvc.perform(post("/parents/enfants/" + id + "/seance").param("son", "fr-s").session(parent))
            .andExpect(redirectedUrl(page + "#seance"));
        mvc.perform(get(page).session(parent)).andExpect(content().string(containsString("saka")));
        mvc.perform(post("/parents/enfants/" + id + "/seance").param("son", "fr-x").session(parent)).andExpect(status().isNotFound());
        mvc.perform(post("/parents/enfants/" + id + "/video-bouche").param("accord", "true").session(parent))
            .andExpect(status().isNotFound()); // la vidéo de la bouche fait partie de Nutq Plus

        // L'enfant joue sur l'appareil du parent : il voit sa faute, sans vidéo YouTube, puis réessaie et réussit
        MockHttpSession enfant = parent;
        mvc.perform(post("/parents/jouer").param("enfant", id).session(enfant)).andExpect(redirectedUrl("/enfant"));
        mvc.perform(get("/enfant").session(enfant)).andExpect(content().string(containsString("Niveau 1 sur 3 : les syllabes")));
        mvc.perform(get("/exercice").session(enfant))
            .andExpect(content().string(containsString("data-mot=\"saka\"")))
            .andExpect(content().string(not(containsString("camera-bouche"))));
        analyser(enfant, 1, "FAUTE")
            // Formule gratuite : juste ou faux et l'endroit de l'erreur, sans le détail des fautes ni la vidéo
            .andExpect(jsonPath("$.motsStatuts[0]").value("erreur"))
            .andExpect(jsonPath("$.retour.titre").value("Pas encore. Écoute le modèle, puis réessaie."))
            .andExpect(jsonPath("$.retour.mots[0].morceaux[0].texte").value("ch"))
            .andExpect(jsonPath("$.retour.mots[0].morceaux[0].etat").value("souligne"))
            .andExpect(jsonPath("$.retour.mots[0].morceaux[1].etat").value("neutre"))
            .andExpect(jsonPath("$.retour.messages").isEmpty())
            .andExpect(jsonPath("$.retour.conseil").value(""))
            .andExpect(jsonPath("$.retour.entendu").value(""))
            .andExpect(jsonPath("$.messagesFautes").isEmpty())
            .andExpect(jsonPath("$.astuceTactile").value(""))
            .andExpect(jsonPath("$.videoConseil").value(nullValue()));
        assertEquals("gratuite", derniereOffre.get());
        assertEquals("[\"saka\"]", derniersMots.get());
        assertEquals("s", dernierSon.get()); // le son travaillé part au moteur, comme dans la première version
        analyser(enfant, 1, "OK").andExpect(jsonPath("$.etoiles").value(3));
        analyser(enfant, 2, "OK");
        mvc.perform(post("/bilan").session(enfant)).andExpect(redirectedUrl("/bilan"));
        mvc.perform(get("/bilan").session(enfant)).andExpect(content().string(containsString("Niveau réussi")));

        // Séance suivante : niveau 2, les mots
        mvc.perform(get("/enfant").session(enfant))
            .andExpect(content().string(containsString("Prochaine séance : niveau 2 sur 3 : les mots")));
        mvc.perform(post("/enfant/nouvelle").param("langue", "fr").session(enfant));
        mvc.perform(get("/enfant").session(enfant)).andExpect(content().string(containsString("Niveau 2 sur 3 : les mots")));
        mvc.perform(get("/exercice").session(enfant)).andExpect(content().string(containsString("data-mot=\"sac\"")));

        // Le niveau est gardé dans la base : un parcours relu, comme après un redémarrage, le retrouve
        Parcours relu = new Parcours(moteurClient, etatMoteur, sauvegardes);
        assertEquals(new Parcours.Etat("fr", "s", 2, 1), relu.etat(id, "fr"));
    }

    @Test
    void leParentChoisitSyllabesMotsOuPhrasesDansLesDeuxFormules() throws Exception {
        connecter(parent, "parent", motDePasseParent);
        mvc.perform(post("/parents/inscription").session(parent).param("prenom", "Nour").param("nom", "Test")
            .param("naissance", LocalDate.now().minusYears(8).toString()));
        String page = mvc.perform(post("/parents/inscription/formule").param("accord", "true").session(parent))
            .andReturn().getResponse().getRedirectedUrl();
        String gratuit = page.substring(page.indexOf("enfant=") + 7);

        for (String id : java.util.List.of(gratuit, YOUSSEF)) { // gratuite, puis Nutq Plus
            String suivi = "/parents?enfant=" + id;
            mvc.perform(get(suivi).session(parent)).andExpect(content().string(containsString("Selon son niveau")));
            mvc.perform(post("/parents/enfants/" + id + "/type").param("type", "2").session(parent))
                .andExpect(redirectedUrl(suivi + "#type"));
            mvc.perform(get(suivi).session(parent)).andExpect(content().string(containsString("Son niveau ne change pas.")));
            mvc.perform(post("/parents/enfants/" + id + "/type").param("type", "4").session(parent)).andExpect(status().isNotFound());
        }
        mvc.perform(post("/parents/enfants/p2/type").param("type", "2").session(parent)).andExpect(status().isNotFound());

        // Seulement des mots, sans les syllabes ; une séance réussie ne change pas le niveau
        Parcours.Etat avant = parcours.etat(gratuit, "fr");
        MockHttpSession jeu = parent;
        mvc.perform(post("/parents/jouer").param("enfant", gratuit).session(jeu));
        mvc.perform(get("/enfant").session(jeu)).andExpect(content().string(containsString(" : les mots")));
        mvc.perform(get("/exercice").session(jeu)).andExpect(content().string(org.hamcrest.Matchers.matchesPattern("(?s).*data-mot=\"(chapeau|cheval)\".*")));
        analyser(jeu, 1, "OK");
        analyser(jeu, 2, "OK");
        mvc.perform(post("/bilan").session(jeu));
        mvc.perform(get("/bilan").session(jeu)).andExpect(content().string(containsString("Séance réussie")))
            .andExpect(content().string(not(containsString("Niveau réussi"))));
        assertEquals(avant.niveau(), parcours.etat(gratuit, "fr").niveau());

        // Le choix est gardé dans la base ; « selon son niveau » le retire
        assertEquals(2, new Parcours(moteurClient, etatMoteur, sauvegardes).type(gratuit));
        parcours.choisirType(YOUSSEF, Parcours.SELON_NIVEAU);
        assertEquals(0, new Parcours(moteurClient, etatMoteur, sauvegardes).type(YOUSSEF));
    }

    @Test
    void uneSeanceRateeResteAuMemeNiveau() throws Exception {
        entrer(enfant, "youssef-2741");
        mvc.perform(post("/enfant/nouvelle").param("langue", "ar").session(enfant));
        mvc.perform(get("/enfant").session(enfant)).andExpect(content().string(containsString("Niveau 1 sur 3")));
        analyser(enfant, 1, "FAUTE");
        mvc.perform(post("/exercice/suite").param("etape", "2").session(enfant));
        mvc.perform(get("/bilan").session(enfant))
            .andExpect(content().string(containsString("Encore une séance à ce niveau")));
        mvc.perform(get("/enfant").session(enfant)).andExpect(content().string(containsString("Prochaine séance : niveau 1 sur 3")));
    }

    @Test
    void nutqPlusVideoYoutubeEtBoucheFilmeeAvecLAccordDuParent() throws Exception {
        // Sans accord : pas de caméra, mais la vidéo YouTube de Nutq Plus
        entrer(enfant, "youssef-2741");
        mvc.perform(post("/enfant/nouvelle").param("langue", "fr").session(enfant));
        mvc.perform(get("/exercice").session(enfant)).andExpect(content().string(not(containsString("camera-bouche"))));
        analyser(enfant, 1, "FAUTE")
            .andExpect(jsonPath("$.videoConseil.urlIntegration").value("https://www.youtube-nocookie.com/embed/nUu2udV0PKU"))
            .andExpect(jsonPath("$.videoConseil.titre").value("Le son ch"));
        assertEquals("payante", derniereOffre.get());

        // Le parent donne son accord écrit
        connecter(parent, "parent", motDePasseParent);
        String page = "/parents?enfant=" + YOUSSEF;
        mvc.perform(get(page).session(parent)).andExpect(content().string(containsString("Donner mon accord")));
        mvc.perform(post("/parents/enfants/" + YOUSSEF + "/video-bouche").param("accord", "true").session(parent))
            .andExpect(redirectedUrl(page + "#video-bouche"));
        mvc.perform(get(page).session(parent)).andExpect(content().string(containsString("Accord donné le")));

        // La caméra s'ouvre ; la vidéo du dernier essai analysé est gardée pour l'orthophoniste
        mvc.perform(get("/exercice").session(enfant))
            .andExpect(content().string(containsString("id=\"camera-bouche\"")))
            .andExpect(content().string(containsString("/nutq/enregistreur/nutq-enregistreur.js")));
        byte[] bouche = "WEBM-bouche".getBytes(StandardCharsets.UTF_8);
        mvc.perform(multipart("/api/analyser-audio")
                .file(new MockMultipartFile("audio", "lecture.wav", "audio/wav", "OK".getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("video", "bouche.webm", "video/webm", bouche))
                .param("etape", "1").session(enfant))
            .andExpect(status().isOk());
        // Pas de voix : la vidéo n'est pas gardée. Puis un essai analysé sans vidéo.
        mvc.perform(multipart("/api/analyser-audio")
                .file(new MockMultipartFile("audio", "lecture.wav", "audio/wav", "SILENCE".getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("video", "bouche.webm", "video/webm", bouche))
                .param("etape", "2").session(enfant))
            .andExpect(jsonPath("$.confiance").value(0.0));
        analyser(enfant, 2, "OK");
        mvc.perform(post("/bilan").session(enfant));
        FeedbackSeance seance = suivi.feedbacks(YOUSSEF).get(0);
        assertEquals(java.util.Set.of(1), videosBouche.etapes(YOUSSEF, seance.id()));

        connecter(ortho, "orthophoniste", motDePasseOrtho);
        String verification = "/orthophoniste/patients/" + YOUSSEF + "/seances/" + seance.id();
        mvc.perform(get(verification).session(ortho))
            .andExpect(content().string(containsString(verification + "/videos/1")))
            .andExpect(content().string(containsString("Pas de vidéo de la bouche")));
        byte[] recue = mvc.perform(get(verification + "/videos/1").session(ortho))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("video/webm"))
            .andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(bouche, recue);
        mvc.perform(get(verification + "/videos/2").session(ortho)).andExpect(status().isNotFound());
        mvc.perform(get(verification + "/videos/1").session(parent)).andExpect(status().is3xxRedirection()); // espace orthophoniste

        // Une séance abandonnée, remplacée par une autre : sa vidéo reste visible, sans lien de vérification
        videosBouche.enregistrer(YOUSSEF, "abandonnee", 2, bouche);
        String fiche = "/orthophoniste/patients/" + YOUSSEF;
        mvc.perform(get(fiche).session(ortho)).andExpect(content().string(containsString("séance non terminée")))
            .andExpect(content().string(containsString(fiche + "/seances/abandonnee/videos/2")))
            .andExpect(content().string(not(containsString(fiche + "/seances/abandonnee\""))));
        mvc.perform(get(fiche + "/seances/abandonnee/videos/2").session(ortho)).andExpect(status().isOk());
        mvc.perform(get("/orthophoniste/patients/p2/seances/abandonnee/videos/2").session(ortho)).andExpect(status().isNotFound());

        // Le parent retire son accord : les vidéos sont supprimées et la caméra ne s'ouvre plus
        mvc.perform(post("/parents/enfants/" + YOUSSEF + "/video-bouche").param("accord", "false").session(parent));
        assertTrue(videosBouche.etapes(YOUSSEF, seance.id()).isEmpty());
        videosBouche.enregistrer(YOUSSEF, seance.id(), 1, bouche);
        assertFalse(Files.exists(videos.resolve(YOUSSEF).resolve(seance.id()).resolve("etape-1.webm")));
        mvc.perform(get(verification + "/videos/1").session(ortho)).andExpect(status().isNotFound());
        mvc.perform(get("/exercice").session(enfant)).andExpect(content().string(not(containsString("camera-bouche"))));
    }

    @Test
    void sansVoixLEnfantRelitEtLesMotsDeLOrthophonistePassentAvant() throws Exception {
        MockHttpSession adam = new MockHttpSession();
        entrer(adam, "adam-9162");
        mvc.perform(post("/enfant/nouvelle").param("langue", "fr").session(adam));
        analyser(adam, 1, "SILENCE") // niveau 1 : « chaka » ; personne n'a parlé : rien n'est compté
            .andExpect(jsonPath("$.confiance").value(0.0))
            .andExpect(jsonPath("$.motsStatuts[0]").value("doute"))
            .andExpect(jsonPath("$.retour.genre").value("rien"))
            .andExpect(jsonPath("$.retour.titre").value("Je n'ai pas entendu ta voix. Approche-toi du micro, appuie et parle."))
            .andExpect(jsonPath("$.etoiles").value(0));
        entrer(enfant, "youssef-2741");

        connecter(ortho, "orthophoniste", motDePasseOrtho);
        mvc.perform(post("/orthophoniste/propositions").param("langue", "fr").param("son", "ch").param("type", "mots").session(ortho))
            .andExpect(jsonPath("$[0]").value("chapeau"));
        mvc.perform(post("/orthophoniste/patients/" + YOUSSEF + "/programme").param("langue", "fr").param("son", "r")
            .param("exercices", "rou/g(e)\nLe ra(t) rit").session(ortho));
        mvc.perform(post("/enfant/nouvelle").param("langue", "fr").session(enfant));
        mvc.perform(get("/enfant").session(enfant)).andExpect(content().string(not(containsString("sur 3 :"))));
        mvc.perform(get("/exercice").session(enfant)).andExpect(content().string(containsString("data-mot=\"rouge\"")));
    }

    @Test
    void lOrthophonisteVoitLesFautesLesVideosEtFaitLeBilan() throws Exception {
        MockHttpSession lina = new MockHttpSession();
        entrer(lina, "lina-5308");
        mvc.perform(post("/enfant/nouvelle").param("langue", "fr").session(lina));
        analyser(lina, 1, "FAUTE").andExpect(jsonPath("$.details").doesNotExist()); // le détail reste sur le serveur
        mvc.perform(post("/bilan").session(lina));

        // Fiche : statistiques calculées par le moteur à partir des essais gardés
        connecter(ortho, "orthophoniste", motDePasseOrtho);
        mvc.perform(get("/orthophoniste/patients/p2").session(ortho))
            .andExpect(content().string(containsString("Statistiques des fautes")))
            .andExpect(content().string(containsString("Lettres difficiles")))
            .andExpect(content().string(containsString("s ×2")))
            .andExpect(content().string(containsString("ch → s ×2")))
            .andExpect(content().string(containsString("Vidéos de prononciation")))
            .andExpect(content().string(containsString("Faire le bilan")));
        assertTrue(dernierBilan.get().contains("\"mot\":\"chat\""), dernierBilan.get());
        assertTrue(dernierBilan.get().contains("|"), "clé de séance datée");

        // Bilan : tout voir, puis écrire une observation lue par les parents
        String bilan = "/orthophoniste/patients/p2/bilan";
        mvc.perform(get(bilan).session(ortho))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Bilan de")))
            .andExpect(content().string(containsString("« ch » dit « s »")))
            .andExpect(content().string(containsString("value=\"Son « ch »\"")))
            .andExpect(content().string(containsString("Imprimer ou enregistrer en PDF")));
        mvc.perform(post(bilan + "/observations").session(ortho).param("son", "Son « ch »").param("statut", "a-travailler")
                .param("explication", "Lina dit souvent « s » à la place de « ch » dans chat.").param("conseil", "Le jeu du train."))
            .andExpect(redirectedUrl(bilan + "#observations"));
        mvc.perform(post(bilan + "/observations").session(ortho).param("son", " ").param("statut", "inconnu").param("explication", ""))
            .andExpect(redirectedUrl(bilan + "#observations"));
        mvc.perform(get(bilan).session(ortho)).andExpect(content().string(containsString("Lina dit souvent")));

        MockHttpSession parent2 = new MockHttpSession();
        connecter(parent2, "parent2", "exemple-parent2");
        mvc.perform(get("/parents?enfant=p2").session(parent2))
            .andExpect(content().string(containsString("Lina dit souvent « s » à la place de « ch » dans chat.")))
            .andExpect(content().string(containsString("À travailler")));
        mvc.perform(post(bilan + "/observations/0/retrait").session(ortho));
        mvc.perform(get("/parents?enfant=p2").session(parent2)).andExpect(content().string(not(containsString("Lina dit souvent"))));
        mvc.perform(get("/orthophoniste/patients/p4/bilan").session(ortho)).andExpect(status().isNotFound()); // patient d'un autre
    }

    private void connecter(MockHttpSession session, String identifiant, String motDePasse) throws Exception {
        mvc.perform(post("/connexion").param("identifiant", identifiant).param("motDePasse", motDePasse)
            .param("espace", "orthophoniste").session(session));
    }

    private void entrer(MockHttpSession session, String identifiant) throws Exception {
        mvc.perform(post("/enfant/entree").param("identifiant", identifiant).session(session)).andExpect(redirectedUrl("/enfant"));
    }

    private ResultActions analyser(MockHttpSession session, int etape, String audio) throws Exception {
        return mvc.perform(multipart("/api/analyser-audio")
                .file(new MockMultipartFile("audio", "lecture.webm", "audio/webm", audio.getBytes(StandardCharsets.UTF_8)))
                .param("etape", String.valueOf(etape)).session(session))
            .andExpect(status().isOk());
    }
}
