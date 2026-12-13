package tn.nutq.web.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.nutq.web.compte.CompteBase;
import tn.nutq.web.compte.ComptesEnBase;
import tn.nutq.web.compte.EnvoiCode;
import tn.nutq.web.compte.VerificationContact;
import tn.nutq.web.model.Compte;
import tn.nutq.web.saisie.LecteurCompte;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.service.CompteService;

import java.util.Optional;

/** Connexion des parents et des orthophonistes, et création de leur compte. Le compte détermine l'espace ouvert. */
@Controller
public class ConnexionController {

    /** Attribut de session : identifiant du compte qui attend son code de vérification. */
    private static final String A_VERIFIER = "aVerifier";
    private static final String VERIFICATION = "redirect:/inscription/verification";

    private final CompteService comptes;
    /** Comptes en base de données, avec la vérification de l'e-mail ou du téléphone (nutq.verification.active). */
    private final ObjectProvider<CompteBase> base;
    private final ObjectProvider<VerificationContact> verification;
    private final ObjectProvider<ComptesEnBase> table;

    public ConnexionController(CompteService comptes, ObjectProvider<CompteBase> base,
                               ObjectProvider<VerificationContact> verification, ObjectProvider<ComptesEnBase> table) {
        this.comptes = comptes;
        this.base = base;
        this.verification = verification;
        this.table = table;
    }

    /** Vrai si un nouveau compte doit confirmer son e-mail ou son téléphone avant de s'ouvrir. */
    private boolean verificationActive() {
        CompteBase b = base.getIfAvailable();
        return b != null && b.isVerificationActive() && comptes == b;
    }

    @GetMapping("/connexion")
    public String page(@RequestParam(name = "espace", defaultValue = "parent") String espace, Model model) {
        model.addAttribute("espace", "orthophoniste".equals(espace) ? "orthophoniste" : "parent");
        return "compte/connexion";
    }

    @PostMapping("/connexion")
    public String connecter(@RequestParam("identifiant") String identifiant,
                            @RequestParam("motDePasse") String motDePasse,
                            @RequestParam(name = "espace", defaultValue = "parent") String espace,
                            HttpServletRequest requete, RedirectAttributes messages) {
        Optional<Compte> compte = comptes.verifier(identifiant.strip(), motDePasse);
        if (compte.isEmpty() && verificationActive()
                && base.getObject().enAttenteDeVerification(identifiant.strip(), motDePasse).isPresent()) {
            // Bon mot de passe, mais l'adresse n'est pas encore vérifiée : un nouveau code part
            requete.getSession().setAttribute(A_VERIFIER, identifiant.strip());
            messages.addFlashAttribute("pasEncoreVerifie", true);
            return envoyerCode(identifiant.strip(), messages);
        }
        if (compte.isEmpty()) {
            messages.addFlashAttribute("erreur", true);
            messages.addFlashAttribute("identifiant", identifiant);
            messages.addAttribute("espace", espace);
            return "redirect:/connexion";
        }
        HttpSession session = ouvrirSession(requete, compte.get());

        // Page demandée avant la connexion, si elle appartient à l'espace de ce compte
        String espaceDuCompte = compte.get().role().espace();
        boolean aDestination = session.getAttribute(AccesEspaces.DESTINATION) instanceof String page
            && page.startsWith(espaceDuCompte + "/");
        String destination = aDestination ? (String) session.getAttribute(AccesEspaces.DESTINATION) : espaceDuCompte;
        session.removeAttribute(AccesEspaces.DESTINATION);
        return "redirect:" + destination;
    }

    @GetMapping("/inscription")
    public String pageCreation(@RequestParam(name = "espace", defaultValue = "parent") String espace, Model model) {
        model.addAttribute("espace", "orthophoniste".equals(espace) ? "orthophoniste" : "parent");
        model.addAttribute("verification", verificationActive());
        return "compte/creation";
    }

    /** Connecté tout de suite, le parent passe à l'inscription de son enfant, l'orthophoniste à son profil. */
    @PostMapping("/inscription")
    public String creerCompte(@RequestParam("nom") String nom,
                              @RequestParam("identifiant") String identifiant,
                              @RequestParam("motDePasse") String motDePasse,
                              @RequestParam(name = "espace", defaultValue = "parent") String espace,
                              HttpServletRequest requete, Model model, RedirectAttributes messages) {
        boolean orthophoniste = "orthophoniste".equals(espace);
        try {
            LecteurCompte.verifier(nom, identifiant.strip(), motDePasse);
            Compte compte = orthophoniste
                ? comptes.creerOrthophoniste(nom.strip(), identifiant.strip(), motDePasse)
                : comptes.creerParent(nom.strip(), identifiant.strip(), motDePasse);
            if (verificationActive()) {
                // Le compte existe, mais ne s'ouvre qu'avec le code envoyé à l'e-mail ou au téléphone
                requete.getSession().setAttribute(A_VERIFIER, compte.identifiant());
                return envoyerCode(compte.identifiant(), messages);
            }
            ouvrirSession(requete, compte).removeAttribute(AccesEspaces.DESTINATION);
            return orthophoniste ? "redirect:/orthophoniste/profil" : "redirect:/parents/inscription";
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage()); // la page réaffiche la saisie, sauf le mot de passe
            return pageCreation(espace, model);
        }
    }

    /** Saisie du code reçu par e-mail ou par SMS (ou affiché en démonstration). */
    @GetMapping("/inscription/verification")
    public String pageVerification(HttpSession session, Model model) {
        if (!(session.getAttribute(A_VERIFIER) instanceof String identifiant) || !verificationActive()) {
            return "redirect:/connexion";
        }
        model.addAttribute("contact", verification.getObject().contactMasque(identifiant));
        boolean orthophoniste = table.getObject().parIdentifiant(identifiant)
            .map(l -> l.role() == Compte.Role.ORTHOPHONISTE).orElse(false);
        model.addAttribute("espace", orthophoniste ? "orthophoniste" : "parent");
        model.addAttribute("validite", VerificationContact.VALIDITE.toMinutes());
        return "compte/verification";
    }

    @PostMapping("/inscription/verification")
    public String verifierCode(@RequestParam(name = "code", defaultValue = "") String code,
                               HttpServletRequest requete, RedirectAttributes messages) {
        HttpSession session = requete.getSession();
        if (!(session.getAttribute(A_VERIFIER) instanceof String identifiant) || !verificationActive()) {
            return "redirect:/connexion";
        }
        VerificationContact.Resultat resultat = verification.getObject().verifier(identifiant, code);
        if (!resultat.isReussi()) {
            messages.addFlashAttribute("erreurCode", resultat.erreur());
            return VERIFICATION;
        }
        // Compte vérifié : il s'ouvre, comme après une connexion
        Compte compte = resultat.compte();
        ouvrirSession(requete, compte).removeAttribute(AccesEspaces.DESTINATION);
        return compte.role() == Compte.Role.ORTHOPHONISTE ? "redirect:/orthophoniste/profil" : "redirect:/parents/inscription";
    }

    @PostMapping("/inscription/verification/renvoi")
    public String renvoyerCode(HttpSession session, RedirectAttributes messages) {
        if (!(session.getAttribute(A_VERIFIER) instanceof String identifiant) || !verificationActive()) {
            return "redirect:/connexion";
        }
        return envoyerCode(identifiant, messages);
    }

    /** Envoie un nouveau code. En démonstration, il est montré sur la page suivante. */
    private String envoyerCode(String identifiant, RedirectAttributes messages) {
        try {
            EnvoiCode.Envoi envoi = verification.getObject().envoyer(identifiant);
            messages.addFlashAttribute("envoye", true);
            if (envoi.isDemonstration()) {
                messages.addFlashAttribute("codeDemonstration", envoi.affiche());
            }
        } catch (IllegalStateException e) {
            messages.addFlashAttribute("erreurCode", e.getMessage());
        }
        return VERIFICATION;
    }

    /** Change le numéro de session : un ancien numéro connu d'un tiers ne donne pas accès au compte. */
    private static HttpSession ouvrirSession(HttpServletRequest requete, Compte compte) {
        requete.getSession();
        requete.changeSessionId();
        HttpSession session = requete.getSession();
        session.setAttribute(AccesEspaces.COMPTE, compte);
        session.removeAttribute(AccesEspaces.INSCRIPTION); // commencée par un autre compte
        session.removeAttribute(A_VERIFIER);
        return session;
    }

    @PostMapping("/deconnexion")
    public String deconnecter(HttpSession session) {
        session.removeAttribute(AccesEspaces.COMPTE); // la séance de l'enfant continue
        return "redirect:/";
    }
}
