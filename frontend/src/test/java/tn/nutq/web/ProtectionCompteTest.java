package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.mock.env.MockEnvironment;
import tn.nutq.web.compte.CompteBase;
import tn.nutq.web.compte.ComptesEnBase;
import tn.nutq.web.compte.CourrielVerification;
import tn.nutq.web.compte.EnvoiCode;
import tn.nutq.web.compte.MotsDePasse;
import tn.nutq.web.compte.SmsTransactionnel;
import tn.nutq.web.model.Compte;
import tn.nutq.web.saisie.LecteurCompte;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class ProtectionCompteTest {
    private static final String ANCIENNE_EMPREINTE =
        "pbkdf2$60000$AAECAwQFBgcICQoLDA0ODw$E6KrsAwXGukLlWvGtuJcMlntBG2L8vUjzGmfEK+vl18";

    @Test
    void phrasesDePasseUnicodeEtLimites() {
        String identifiant = "parent@exemple.tn";
        for (String accepte : new String[]{"regarder les vagues", "قراءة كتاب في الصباح", "🌻".repeat(127) + "é"}) {
            assertDoesNotThrow(() -> LecteurCompte.verifierMotDePasse(identifiant, accepte));
        }
        for (String refuse : new String[]{"courte", "🌻".repeat(13) + "é", "x".repeat(128) + "é", "Password123456789",
                identifiant.toUpperCase(), "1234567890123456", "a".repeat(32), " ".repeat(18)}) {
            assertThrows(IllegalArgumentException.class, () -> LecteurCompte.verifierMotDePasse(identifiant, refuse));
        }
    }

    @Test
    void uneConnexionValideModerniseUnAncienMotDePasseEtConserveLesAccents() {
        EmbeddedDatabase db = new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.H2).build();
        try {
            ComptesEnBase table = new ComptesEnBase(JdbcClient.create(db));
            CompteBase comptes = new CompteBase(table, new MockEnvironment(), true);
            table.creer("sami@exemple.tn", "Sami", Compte.Role.PARENT, ANCIENNE_EMPREINTE, null, null, true);
            assertTrue(comptes.verifier("sami@exemple.tn", "faux").isEmpty());
            assertEquals(ANCIENNE_EMPREINTE, table.parIdentifiant("sami@exemple.tn").orElseThrow().motDePasse());
            assertTrue(comptes.verifier("sami@exemple.tn", "ancien-e\u0301").isPresent());
            String empreinte = table.parIdentifiant("sami@exemple.tn").orElseThrow().motDePasse();
            assertTrue(empreinte.startsWith("pbkdf2-nfc$600000$"));
            assertTrue(MotsDePasse.verifier("ancien-é", empreinte));

            table.comptesDeDemonstration("parent", "ancien-exemple", "Famille", Compte.Role.PARENT, empreinte);
            assertTrue(comptes.verifier("ancien-exemple", "ancien-é").isEmpty());
            MockEnvironment local = new MockEnvironment().withProperty("server.address", "127.0.0.1")
                .withProperty("nutq.demo.comptes-actifs", "true");
            assertTrue(new CompteBase(table, local, true).verifier("ancien-exemple", "ancien-é").isPresent());
        } finally {
            db.shutdown();
        }
    }

    @Test
    void sansTransportLaPagePeutAfficherLeCodeUniquementEnDemonstrationLocale() {
        var smtp = mock(CourrielVerification.class);
        var sms = mock(SmsTransactionnel.class);
        var local = new MockEnvironment().withProperty("server.address", "127.0.0.1");
        var reseau = new MockEnvironment().withProperty("server.address", "0.0.0.0");
        var type = ComptesEnBase.TypeContact.EMAIL;
        assertTrue(new EnvoiCode(smtp, sms, true, local).envoyer("s@exemple.tn", type, "123456").isDemonstration());
        assertThrows(IllegalStateException.class, () -> new EnvoiCode(smtp, sms, true, reseau).envoyer("s@exemple.tn", type, "123456"));
        assertThrows(IllegalStateException.class, () -> new EnvoiCode(smtp, sms, false, local).envoyer("s@exemple.tn", type, "123456"));
    }
}
