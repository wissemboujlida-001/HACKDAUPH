package tn.nutq.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.mock.env.MockEnvironment;
import tn.nutq.web.compte.CompteBase;
import tn.nutq.web.compte.ComptesEnBase;
import tn.nutq.web.compte.ContactTelephone;
import tn.nutq.web.compte.MotsDePasse;
import tn.nutq.web.model.Compte;
import tn.nutq.web.saisie.LecteurCompte;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ContactTelephoneTest {
    private static final String SECRET = "rivages du soir en octobre";
    private static final String NUMERO = "+21622123456";
    private final EmbeddedDatabase db = new EmbeddedDatabaseBuilder().generateUniqueName(true)
        .setType(EmbeddedDatabaseType.H2).build();
    private final ComptesEnBase table = new ComptesEnBase(JdbcClient.create(db));
    private final CompteBase service = new CompteBase(table, new MockEnvironment(), true);

    @AfterEach
    void fermer() {
        db.shutdown();
    }

    @Test
    void inscriptionAvecLeNumeroNationalEtConnexionInternationale() {
        for (String saisie : List.of("22 123 456", "21622123456", "00216 22-123-456", "٢٢١٢٣٤٥٦", NUMERO)) {
            assertEquals(Optional.of(NUMERO), ContactTelephone.international(saisie));
            assertDoesNotThrow(() -> LecteurCompte.verifier("Parent Essai", saisie, SECRET));
        }
        assertEquals(Optional.of("+33612345678"), ContactTelephone.international("00 33 6 12 34 56 78"));
        for (String invalide : List.of("+2162212345", "+2160022123456", "++21622123456", "33612345678", "22abc123456")) {
            assertTrue(ContactTelephone.international(invalide).isEmpty());
        }
        var parent = service.creerParent("Parent Essai", "22 123 456", SECRET);
        var enAttente = service.enAttenteDeVerification("0021622123456", SECRET).orElseThrow();
        assertEquals(NUMERO, enAttente.contact());
        assertEquals(NUMERO, parent.identifiant());
        assertThrows(IllegalArgumentException.class, () -> service.creerOrthophoniste("Ortho", NUMERO, SECRET));
        table.verifie(enAttente.id());
        assertEquals(Optional.of(parent), service.verifier("٢٢ ١٢٣ ٤٥٦", SECRET));
    }

    @Test
    void lesAnciensComptesGardentLeursLiensSansConfondreDeuxDossiers() {
        String motDePasse = MotsDePasse.hacher(SECRET);
        table.creer("22123456", "Parent", Compte.Role.PARENT, motDePasse, "22123456",
            ComptesEnBase.TypeContact.TELEPHONE, true);
        assertEquals("22123456", service.verifier(NUMERO, SECRET).orElseThrow().identifiant());
        assertThrows(IllegalArgumentException.class, () -> service.creerParent("Autre", NUMERO, SECRET));

        // Une base antérieure pouvait contenir simultanément les formes locale et internationale.
        table.creer(NUMERO, "Ortho", Compte.Role.ORTHOPHONISTE, motDePasse, NUMERO,
            ComptesEnBase.TypeContact.TELEPHONE, false);
        assertEquals("22123456", service.verifier("22123456", SECRET).orElseThrow().identifiant());
        assertEquals(NUMERO, service.enAttenteDeVerification(NUMERO, SECRET).orElseThrow().identifiant());
        assertTrue(table.parIdentifiant("00216 22 123 456").isEmpty());
        assertTrue(table.pris("22 123 456"));
    }
}
