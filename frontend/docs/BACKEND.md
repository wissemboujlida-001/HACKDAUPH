# Brancher le back-end de Nutq

L'interface fonctionne aujourd'hui avec des données de démonstration. Ce document décrit ce que le back-end doit fournir pour les remplacer, sans modifier les pages.

## Qui s'occupe de quoi

Chemins à partir de `src/main/java/tn/nutq/web`, sauf `resources` (`src/main/resources`).

| Dossier | Contenu | Équipe |
|---|---|---|
| `resources/templates`, `resources/static` | Pages, style, scripts | Front-end |
| `controller` | Lien entre les pages et les services | Front-end |
| `saisie` | Lecture de la saisie de l'orthophoniste | Front-end |
| `jeu` | Règles du jeu : étoiles, niveaux, badges, coupes, carte | Front-end |
| `model` | Données échangées | Les deux : prévenir l'autre équipe avant de changer |
| `service` | Interfaces à fournir | Les deux : c'est le contrat |
| `demo` | Fausses données | À remplacer par le back-end |

## Comment brancher

1. Créer une classe pour chacune des 8 interfaces du dossier `service`, avec `@Service` et `@Profile("backend")`. Elle peut lire une base de données ou appeler une API distante.
2. Lancer le site avec le profil `backend` : `--spring.profiles.active=backend`. Les classes de `demo` sont alors désactivées.

Sans ce profil, le site reste en démonstration. Avec ce profil, il ne démarre pas tant qu'une des 8 classes manque.

## Les 8 interfaces

| Interface | Rôle | Utilisée par |
|---|---|---|
| `CompteService` | Vérifier un identifiant et un mot de passe, créer un compte parent ou orthophoniste | Parents, orthophoniste |
| `PatientService` | Inscrire les enfants dans la base de données, les relier à leurs parents et à leur orthophoniste, les retrouver par leur identifiant. Passer un enfant à Nutq Plus. Conserver le profil des orthophonistes | Tous |
| `ProgrammeService` | Lire et enregistrer les mots donnés à l'enfant | Enfant, orthophoniste, parents (formule gratuite) |
| `PropositionService` | L'IA propose des mots ou des phrases | Orthophoniste, parents (formule gratuite) |
| `AnalyseVocaleService` | L'IA compare la voix aux mots attendus | Enfant |
| `ProgressionService` | Conserver les étoiles, les coupes et les badges | Enfant |
| `SuiviService` | Feedbacks de séance, message et rendez-vous, observations | Orthophoniste, parents |
| `AvisService` | Notes et commentaires des parents, réponses des orthophonistes | Parents, orthophoniste |

Le détail de chaque méthode est en commentaire dans les interfaces.

### Connexion

`CompteService.verifier(identifiant, motDePasse)` renvoie le compte et son rôle (`PARENT` ou `ORTHOPHONISTE`), ou rien si la connexion est refusée. Le rôle détermine l'espace ouvert, et `AccesEspaces` bloque l'autre. L'espace enfant s'ouvre avec l'identifiant de l'enfant, ou depuis l'espace parents.

Les comptes de démonstration sont dans `application.properties`, en clair ; au démarrage, ils sont ajoutés à la base avec un mot de passe haché (voir « Comptes » plus haut). Il reste à limiter les essais de connexion répétés.

### Qui ouvre le site

Le parent l'ouvre la première fois pour créer son compte et inscrire l'enfant. Ensuite, l'enfant l'ouvre seul.

- `AppareilEnfant` garde l'identifiant de l'enfant dans un cookie (`nutq-joueur`, 180 jours, illisible par JavaScript). « Ce n'est pas moi » et « Changer de joueur » l'effacent. Le back-end pourra y mettre un jeton aléatoire à la place de l'identifiant.
- Dès que l'espace enfant s'ouvre, l'adulte connecté sur le même navigateur est déconnecté.

### Vérification de l'IA par l'orthophoniste

Depuis la fiche d'un patient, l'orthophoniste ouvre une séance et confirme ou corrige chaque mot. La page appelle `SuiviService.enregistrerVerification(patientId, seance)`.

- `avisIa` garde l'avis de l'IA, `motsARevoir` contient la décision finale. Conserver les deux permet de mesurer les erreurs de l'IA.
- Le bilan, les mots à revoir et l'espace parents utilisent toujours `motsARevoir`. Les étoiles de l'enfant ne changent pas.
- Avec Nutq Plus et l'accord du parent, chaque exercice montre la vidéo de la bouche du dernier essai analysé (voir « Vidéo de la bouche » plus haut). Le back-end devra en limiter la durée de conservation.

### Avis sur les orthophonistes

Un parent compare les orthophonistes et donne une note de 1 à 5, avec un commentaire facultatif (500 caractères). L'orthophoniste peut répondre, mais pas supprimer un avis.

- Seul un parent dont l'enfant est suivi peut noter. La page le vérifie avec `PatientService.orthophonistesDe(compte)`, qui renvoie aussi à un orthophoniste sa propre fiche.
- Un seul avis par parent et par orthophoniste. Le modifier efface la réponse, car elle concernait l'ancien texte.
- Le nom du parent n'est jamais affiché, car il révélerait que son enfant est suivi. Le back-end garde le lien entre l'avis et le compte sans le transmettre aux pages.
- `Reputation` calcule la moyenne et le classement. Pour le classement, chaque orthophoniste reçoit 3 avis fictifs à 3,5 : un seul avis à 5 étoiles ne suffit pas pour être premier. La moyenne affichée reste la vraie. Sur la page « Avis », ceux qui n'ont pas encore d'avis sont à la fin, sans rang.

### Choix de l'orthophoniste dans Nutq Plus : classement par recommandation

Après avoir créé son compte, un orthophoniste remplit son profil (ville, débuts, diplôme, spécialités, langues).
Dès qu'il est enregistré, les parents qui choisissent Nutq Plus le trouvent dans la liste (`parents/choix`),
classée par `Recommandation` :

| Critère | Points | Quand il compte |
|---|---|---|
| Avis des parents (moyenne prudente de `Reputation`, 3,5 sans avis) | 40 | toujours |
| Spécialité demandée (« Articulation » par défaut, c'est le travail de Nutq) | 20 | si le parent en choisit une |
| Parle la langue de l'enfant (langue des dernières séances pour un enfant déjà inscrit) | 20 | si le parent en choisit une |
| Cabinet dans la ville choisie | 10 | si le parent en choisit une |
| Diplôme vérifié | 10 | toujours |

- Le score est ramené sur 100. Ceux qui ne parlent pas la langue choisie sont montrés à part, à la fin.
  À score égal : le plus d'avis, puis l'ordre alphabétique.
- Chaque orthophoniste a sa liste « Pourquoi cette place » (✓ pour, ✗ contre, • neutre, toujours avec un texte),
  et la page explique le barème. Aucun orthophoniste ne paie pour monter. Un nouveau sans avis a sa chance.
- Les critères viennent de la page (`langue`, `besoin`, `ville`) et ne sont pas enregistrés. Seules les valeurs
  proposées par la page sont gardées.
- Un profil pas encore vérifié est proposé, avec « Diplôme pas encore vérifié » et 10 points de moins.
  Avec de vraies familles, ne proposer que les diplômes vérifiés (voir `PatientService.orthophonistes()`).
- **Tests :** `RecommandationTest`.


### Création d'un compte parent

Depuis la page `/inscription`, `LecteurCompte` vérifie la saisie, puis la page appelle `CompteService.creerParent(nom, identifiant, motDePasse)`. Le back-end enregistre le compte avec un mot de passe haché et refuse un identifiant déjà pris. Le parent est connecté aussitôt.

### Compte et profil d'un orthophoniste

Depuis `/inscription?espace=orthophoniste`, la page appelle `CompteService.creerOrthophoniste`, puis ouvre le profil. `LecteurProfil` le vérifie et la page appelle `PatientService.enregistrerProfil(compte, profil)`, à la création comme à chaque modification.

| Donnée | Règle |
|---|---|
| `ville`, `diplome`, `presentation` | 60, 120 et 600 caractères au maximum |
| `debut` | Année des débuts, pour que l'expérience affichée reste juste |
| `specialites`, `langues` | Au moins une, dans les listes de `ProfilOrthophoniste` |

- Sans profil, l'orthophoniste n'apparaît pas chez les parents et ne peut pas ajouter de patient.
- **N'importe qui peut remplir ce formulaire et se dire orthophoniste.** `Orthophoniste.verifie` indique qu'une personne a contrôlé le diplôme. La démonstration affiche aussi les profils non vérifiés, avec la mention « Diplôme pas encore vérifié ». Avec de vraies familles, `orthophonistes()` ne doit renvoyer que les profils vérifiés, et un compte non vérifié ne doit pas pouvoir ajouter de patient.
- Changer l'année des débuts ou le diplôme retire la vérification.
- L'expérience est affichée aux parents, mais elle ne compte pas dans le classement (avis, spécialité, langue, ville, diplôme vérifié : voir « Choix de l'orthophoniste dans Nutq Plus »).

### Qui voit quoi

- `PatientService.patientsDe(compte)` renvoie les enfants d'un parent ou les patients d'un orthophoniste. **Toute la confidentialité repose sur cette liste** : demander un patient qui n'y est pas donne une erreur 404.
- Les autres services reçoivent l'identifiant du patient (`patientId`). Cet identifiant apparaît dans les adresses : il ne doit contenir ni nom ni information personnelle.

### Nutq gratuit et Nutq Plus

La formule appartient à l'enfant, pas au compte du parent : un parent peut avoir un enfant dans chaque formule.

| | Nutq (gratuit) | Nutq Plus (payant) |
|---|---|---|
| `Patient.orthophoniste` | Vide, `isSuivi()` renvoie `false` | Nom de l'orthophoniste |
| Mots de la séance | Le parent choisit un son, l'IA propose, les mots sont enregistrés aussitôt | Choisis par l'orthophoniste, avec l'aide de l'IA |
| Résultats | Le parent seulement | Le parent et l'orthophoniste |
| Après chaque lecture | Juste ou faux, mot par mot, avec l'endroit de l'erreur souligné | Le détail des fautes, le conseil et la vidéo (voir « Ce que voit l'enfant après un essai ») |

- **Formule gratuite :** `PatientService.inscrire` reçoit un `orthophonisteId` vide. Aucun orthophoniste ne doit voir cet enfant. Le bouton « Préparer avec l'IA » appelle `PropositionService.proposer` pour les mots puis pour les phrases, et `ProgrammeService.enregistrer`. À eux deux, ils doivent renvoyer 8 lignes au maximum.
- **Les propositions ne sont relues par aucun professionnel** dans cette formule. L'IA doit donc renvoyer seulement des mots qui conviennent à un enfant de 6 à 12 ans.
- **Passage à Nutq Plus :** `PatientService.choisirOrthophoniste(parent, patientId, orthophonisteId)`. L'enfant garde son identifiant et ses résultats. Le parent accepte que les séances passées soient transmises.
- **Paiement :** il est simulé, aucune page ne demande de carte. Le back-end devra passer par la page d'un service de paiement, ne jamais recevoir le numéro de carte, et relier l'enfant à l'orthophoniste seulement quand le paiement est confirmé.
- Un patient ajouté par son orthophoniste avec un code est suivi, donc dans Nutq Plus.

### Inscription d'un enfant

L'inscription se fait en étapes : le parent décrit son enfant, choisit sa formule, puis, avec Nutq Plus, choisit l'orthophoniste sur une page qui affiche le classement et les avis. Pendant ces étapes, la saisie reste dans la session et rien n'est enregistré. `LecteurInscription` vérifie chaque étape, puis la page appelle `PatientService.inscrire(parent, inscription)`. Le back-end enregistre l'enfant dans la base de données, crée son identifiant unique et renvoie le `Patient`. L'enfant apparaît aussitôt chez son parent et, avec Nutq Plus, chez l'orthophoniste choisi.

| Donnée | Règle |
|---|---|
| `prenom`, `nom` | Lettres (toutes langues), 40 caractères au maximum |
| `naissance` | L'enfant a entre 6 et 12 ans le jour de son inscription. Après 12 ans, il garde son accès. |
| `orthophonisteId` | Un identifiant renvoyé par `orthophonistes()`, ou vide avec la formule gratuite |
| Accord du parent | Obligatoire pour envoyer le formulaire. La date et le texte accepté doivent être conservés par le back-end. |

L'identifiant (`lina-5308` dans la démonstration) s'utilise sans mot de passe, pour rester simple pour un enfant. Il peut donc être deviné : le back-end doit limiter les essais. Il ne donne accès qu'au prénom, aux mots et au jeu, jamais au suivi.

### Patient ajouté par l'orthophoniste

Pour un enfant déjà suivi au cabinet, l'orthophoniste crée la fiche avec `PatientService.ajouter`. Le back-end renvoie le `Patient` et crée un code pour le parent. Le parent écrit ce code et la date de naissance de l'enfant, donne son accord, et la page appelle `PatientService.rejoindre`.

- Tant que le parent n'a pas rejoint, l'orthophoniste peut préparer les mots, mais `parIdentifiant` ne doit pas trouver l'enfant : **sans accord, sa voix ne doit pas être analysée**.
- `codeParent(patientId)` renvoie le code tant qu'il n'est pas utilisé. `annulerAjout` sert à corriger une erreur de saisie et doit aussi supprimer les mots préparés.
- Le code donne accès au suivi d'un enfant. Il ne marche qu'une fois et doit être tiré au hasard. Le back-end doit limiter les essais et le faire expirer, par exemple après 30 jours.
- Conserver la date et le texte de l'accord, comme pour une inscription par le parent.

### Jeu

Le front-end calcule tout : 1 étoile pour avoir lu, 2 si au moins la moitié des mots sont réussis, 3 s'ils le sont tous. Le meilleur essai compte et le score ne baisse jamais. En fin de séance, le coffre donne 5 à 30 coupes, en proportion des étoiles gagnées (`Coffre`). Le back-end stocke seulement le total d'étoiles, le total de coupes et la liste des badges (noms de l'énumération `Badge`).

Les étoiles servent à encourager l'enfant. Pour le suivi, l'orthophoniste s'appuie sur le feedback de séance.

### Format des mots

Un exercice par ligne. `/` sépare les syllabes, les parenthèses indiquent une lettre muette finale :

```text
Le cha(t) cher/ch(e) sa chaus/sur(e)
شَمْ/سٌ
```

Limites : 8 exercices par séance, 10 mots par exercice, 40 caractères par mot. Il suffit de stocker la langue, le son et ce texte : `LecteurProgramme.lire(langue, son, texte)` reconstruit le reste. Les propositions de l'IA doivent suivre le même format.

### Résultat de l'analyse de la voix

La page reçoit ce JSON (classe `ResultatAnalyse`) :

```json
{
  "confiance": 0.91,
  "motsStatuts": ["ok", "erreur", "ok", "ok", "ok"],
  "feedbackMessage": "Presque ! On reprend ensemble le mot « chat ».",
  "astuceTactile": "Clique sur le mot pour l'écouter, puis répète-le doucement.",
  "erreurDetectee": true
}
```

- `motsStatuts` contient exactement un statut par mot attendu, dans l'ordre : `ok`, `erreur` ou `doute`.
- Avec le moteur IA, la réponse contient aussi `retour` (voir « Ce que voit l'enfant après un essai »).
  Sans moteur (démonstration), si `confiance` est inférieure à 0,70, la page invite seulement à relire.
- La page ajoute elle-même `etoiles` et `etoilesSeance` à cette réponse : le back-end n'a pas à les calculer.
- L'audio arrive en WAV (voix brute, sans traitement du navigateur), avec ou sans la vidéo de la bouche.
- L'adresse du moteur Python est dans `application.properties` (`nutq.ai.engine.url`).

## Comptes : base de données et vérification de l'e-mail ou du téléphone

Les comptes des parents et des orthophonistes, les profils des orthophonistes et les avis des parents sont dans une base de données H2 (fichier `data/nutq-base.mv.db`,
ignoré par Git), avec Spring JDBC. Classes du dossier `compte` :

| Classe | Rôle |
|---|---|
| `ComptesEnBase` | La table `compte` (créée au démarrage si elle n'existe pas) |
| `CompteBase` | Le `CompteService` utilisé par le site : connexion, création, comptes de démonstration ajoutés à la base |
| `MotsDePasse` | Mots de passe hachés (PBKDF2-HMAC-SHA256, sel aléatoire) ; empreinte des codes |
| `VerificationContact` | Code à 6 chiffres : valable 15 minutes, 5 essais, nouveau code après 30 secondes |
| `EnvoiCode` | Acheminement par SMTP ou SMS transactionnel Infobip ou Brevo, simulation locale explicite |
| `OrthophonistesEnBase` | La table `fiche_orthophoniste` : les profils publics, gardés par `PatientDemo` |
| `AvisEnBase` | La table `avis` : l'`AvisService` utilisé par le site (avis de démonstration ajoutés au premier démarrage) |

- À l’inscription, le code confirme le contact de l’adulte. Le code de l’application d’authentification reste nécessaire pour ouvrir son espace. Une nouvelle connexion à un compte en attente reprend le code encore valable.
- Le code de contact expire après quinze minutes et cinq tentatives. Le renvoi est possible après trente secondes, dans la limite de cinq envois réussis par heure et par compte. Si le fournisseur refuse un renvoi, le code précédent garde sa durée de validité.
- Pour configurer le site local, copier [le modèle](../config/verification-locale.example.properties) dans `frontend/config/verification-locale.properties`, remplir le bloc du canal choisi et redémarrer le site. Cette copie est exclue de Git. En hébergement, utiliser les variables d’environnement du serveur.
- Pour l’e-mail, valider l’adresse d’expédition dans Brevo et renseigner le relais SMTP sur le port 587, le login SMTP, la clé SMTP et l’adresse d’expédition. Les variables équivalentes sont `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` et `NUTQ_MAIL_EXPEDITEUR`. Un autre relais SMTP compatible STARTTLS peut aussi être utilisé. [Configurer le relais SMTP](https://help.brevo.com/hc/en-us/articles/7924908994450-Send-transactional-emails-using-Brevo-SMTP).
- Pour tester des SMS avec Infobip, activer l’essai SMS et vérifier le téléphone de test dans le compte. Sélectionner `nutq.sms.fournisseur=infobip` et remplir le bloc Infobip du fichier privé avec l’URL attribuée au compte, la clé API et l’expéditeur de test. L’essai pour une inscription en libre-service inclut 15 SMS sur 14 jours. [Configurer l’essai SMS](https://www.infobip.com/docs/sms/get-started).
- Pour le SMS Brevo, sélectionner `nutq.sms.fournisseur=brevo`, activer le SMS transactionnel, enregistrer l’expéditeur pour la Tunisie et approvisionner les crédits. Les variables sont `NUTQ_SMS_BREVO_CLE` (clé API Brevo), `NUTQ_SMS_BREVO_EXPEDITEUR` (ID approuvé) et `NUTQ_SMS_INDICATIFS` (par défaut `+216`). Les numéros tunisiens à huit chiffres sont convertis au format international. [Couverture et crédits SMS](https://help.brevo.com/hc/fr/articles/208717449-Tarification-des-SMS-et-pays-pris-en-charge) · [Enregistrer un expéditeur SMS](https://help.brevo.com/hc/fr/articles/28255350696466-Enregistrer-un-ID-d-exp%C3%A9diteur-pour-envoyer-des-SMS).
- Le mode de démonstration explicite permet de simuler un canal sans fournisseur uniquement sur le site local. En cas d’erreur d’un fournisseur configuré, la page signale l’échec. Pour de vraies familles, laisser `nutq.verification.demo=false`.
- **Autre base :** changer `spring.datasource.url` (MySQL, PostgreSQL) et ajouter son pilote dans `pom.xml`.
  `nutq.comptes.base=false` rend la main au `CompteService` du back-end.
- **Tests :** `CompteTest` (vérification, essais, expiration, mots de passe hachés) et `CourrielTest` (envoi par e-mail).
  Les tests utilisent une base en mémoire (`src/test/resources/config/application.properties`).

## Moteur IA Python branché (`nutq.moteur.actif=true`, la valeur par défaut)

Le dossier `backend` du dépôt contient le moteur IA (FastAPI). Avec `nutq.moteur.actif=true` (valeur par défaut
depuis la mise en commun ; `false` pour une démonstration sans moteur, avec une analyse inventée), les classes du
dossier `moteur` remplacent la démonstration (`@Primary`), sans toucher aux autres services :

| Classe | Route du moteur | Rôle |
|---|---|---|
| `AnalyseVocaleMoteur` | `POST /analyser` | vraie analyse de la voix, jugée comme la première version (`app.py`) ; envoie le son travaillé et le volume habituel de la voix ; reçoit `retour`, `details` et la vidéo YouTube |
| `Decoupage` | `POST /syllabes` | mots choisis par l'orthophoniste : la syllabe difficile avant chaque mot, pour l'enfant |
| `PropositionMoteur` | `GET /propositions` | mots, syllabes et phrases du lexique vérifié à la main |
| `ProgrammeMoteur` + `Parcours` | `GET /parcours`, `GET /parcours/sons` | séances par niveaux : 1 syllabes, 2 mots, 3 phrases ; 80 % de mots réussis ouvre le niveau suivant, puis le son suivant |
| `VoixModele` | `GET /voix` | bouton « Écouter » : MP3 de la voix modèle (tunisienne en arabe, voix d'enfant en français), relayé par `GET /exercice/voix?texte=…` ; seulement les mots et exercices de la séance en cours ; 300 MP3 gardés en mémoire |
| `EtatMoteur` | `GET /sante` | le moteur répond-il ? Vérifié au démarrage (message dans le journal), puis au plus toutes les 15 s, et après chaque appel raté |
| `MoteurClient` | — | les appels HTTP, avec l'en-tête `X-Cle-Serveur` si `nutq.moteur.cle` est défini |

Le moteur ne garde rien pour le site : toutes les données sont dans la base de Spring Boot (partie suivante).
Les routes `/patients/...` du moteur (mode autonome) ne sont pas utilisées par le site.

- **Lancer :** `backend\lancer_api.bat` (port 8000), puis dans VS Code « Lancer Nutq avec le moteur IA ».
- **Niveaux :** le parent choisit le son (formule gratuite) et l'enfant repart du niveau 1. Les mots choisis par
  l'orthophoniste passent toujours avant le parcours. La carte et le bilan de l'enfant affichent le niveau.
- **Avant une démonstration :** `GET /etat-moteur` doit répondre `{"actif":true,"disponible":true}`.
- **Moteur arrêté :** la page d'exercice prévient l'enfant (« Nutq ne peut pas écouter ta voix en ce moment ») ;
  l'analyse répond 503 (la page propose de réessayer, jamais un faux résultat) ; les séances prennent les mots de
  démonstration ; l'orthophoniste n'a pas de propositions ni de statistiques ; « Écouter » prend la voix de l'appareil.
  Les pages n'attendent pas un moteur connu comme arrêté.
- **Voix modèle :** exercice.js demande d'abord le MP3 ; s'il ne joue pas en 6 secondes (moteur arrêté, pas
  d'internet à la première lecture d'un texte), la voix de l'appareil lit à la place. Le mot lu s'allume au fil du MP3.
- **Tests :** `MoteurTest` lance un faux moteur sur un port libre et vérifie tout le parcours, la voix modèle et
  `/etat-moteur` ; `MoteurEnPanneTest` vérifie le site avec un moteur arrêté.

### Données gardées par le site (base H2)

Spring Boot est le seul à garder les données. En plus des tables `compte`, `fiche_orthophoniste` et `avis`,
la table `sauvegarde` garde l'état de chaque service après chaque changement, relu au démarrage
(`sauvegarde/Sauvegardes`) :

| Clé | Service | Contenu |
|---|---|---|
| `patients` | `PatientDemo` | enfants, leur parent, leur orthophoniste, codes en attente, dernier numéro donné |
| `suivi` | `SuiviDemo` | séances envoyées, vérifications, messages et observations pour les parents |
| `progressions` | `ProgressionDemo` | étoiles, coupes et badges |
| `programmes` | `ProgrammeDemo` | mots choisis par l'orthophoniste |
| `parcours` | `Parcours` | niveau de chaque enfant, son par son |
| `accords-video` | `AccordsVideo` | date de l'accord écrit du parent (le texte accepté est `AccordsVideo.TEXTE`) |
| `essais/{patient}` | `EssaisAnalyses` | détail lettre par lettre des essais analysés (statistiques de l'orthophoniste) |

- Les données de démonstration ne sont créées qu'au tout premier démarrage (base vide).
- Les vidéos de la bouche restent des fichiers (`nutq.videos.dossier`). Une séance pas encore terminée reste
  dans la session du navigateur.
- Format : objets Java sérialisés, relus avec un filtre (seulement les classes du site, `java.util`, `java.time`).
  Un état qui ne peut plus être relu (classe changée) est ignoré : le service repart de la démonstration.
  Pour repartir de zéro : arrêter le site et supprimer `data/nutq-base.mv.db`.
- Un vrai back-end (`@Profile("backend")`) remplacera ces services par des tables à lui.
- **Tests :** `SauvegardeTest` crée de nouveaux services qui ne lisent que la base, comme après un redémarrage.

### Ce que voit l'enfant après un essai

Le moteur juge exactement comme la première version de Nutq (`app.py`, Streamlit), comparée sur 5 208 essais :
un mot ou une syllabe comme l'onglet « Mot », une phrase comme l'onglet « Phrase », toujours par rapport au son
travaillé (`Programme.son()`, envoyé au moteur).

| | Nutq (gratuit) | Nutq Plus |
|---|---|---|
| Couleur de chaque mot (juste / faux) | ✅ | ✅ |
| Message | court : « Bravo ! », « Pas encore. Écoute le modèle, puis réessaie. », « 3/5 mots bien lus » | celui de la première version : « Presque ! Regarde où est l'erreur… » |
| Mot en couleurs lettre par lettre, une phrase par faute, conseil 💡, « Entendu : /…/ » | — | ✅ |
| Vidéo YouTube qui corrige la faute | — | ✅ |

- **Formule gratuite** : `ResultatAnalyse.vraiOuFaux()` retire tout le détail **sur le serveur** ; la page ne le
  reçoit jamais. Le détail (`details`) reste gardé pour les statistiques.
- **Doute** (`motsStatuts` = `doute`) : « Je ne suis pas sûr d'avoir bien entendu… Redis le mot ». Le mot est gris,
  et **rien n'est compté** : ni étoiles, ni mots à revoir, ni statistiques.
- **Voix habituelle** : le volume (`niveauVoix`) des mots réussis est gardé pendant la visite de l'enfant ; sa médiane
  part au moteur (`niveauHabituel`). Une voix bien plus faible (quelqu'un au loin) n'est pas jugée.
- **Micro** : voix brute (sans réduction de bruit, annulation d'écho ni volume automatique, qui déforment les
  « s » et les « ch »), enregistrée en WAV, micro ouvert seulement pendant la lecture (`exercice.js`).
- **Tests** : `MoteurTest` (retour, doute, volume, formule gratuite).

### Exercices du parcours et séances personnalisées

- Le parcours automatique travaille un son dans une langue. Chaque exercice présente une syllabe au niveau 1,
  un mot entier au niveau 2 et une phrase au niveau 3. Le troisième niveau comprend les deux phrases du lexique.
- Pour les mots prescrits, `Decoupage` appelle `POST /syllabes`. Le moteur peut proposer une syllabe préparatoire
  issue du mot si sa prononciation est identique dans le mot et à la lecture isolée (par exemple « cha » de « chapeau »).
- **Tests** : `MoteurTest.lesMotsDeLOrthophonisteSontDecoupesPourAllerALaDifficulte`, et côté Python
  `test_syllabes_pour_aller_droit_a_la_difficulte`.

### Vidéo de la bouche (Nutq Plus, avec l'accord écrit du parent)

- Le parent donne ou retire son accord sur sa page (`POST /parents/enfants/{id}/video-bouche`, `AccordsVideo`).
  Retirer l'accord supprime toutes les vidéos de l'enfant.
- Avec l'accord, la page d'exercice ouvre la caméra (`static/nutq/enregistreur`, MediaPipe dans `static/nutq/face_mesh`) :
  seule la bouche est filmée, pendant que l'enfant parle. La vidéo part avec l'audio vers `POST /api/analyser-audio`
  (champ `video`) ; seul l'audio va au moteur.
- `VideosBouche` garde la vidéo du dernier essai analysé de chaque exercice dans `nutq.videos.dossier`
  (`data/videos-bouche`, ignoré par Git), rangée par patient et par séance (l'id de `Seance` devient celui du feedback).
- L'orthophoniste la regarde sur « Vérifier la séance » (`GET /orthophoniste/patients/{id}/seances/{seance}/videos/{n}`).
- La date de l'accord est gardée dans la base. À faire : limiter la durée de conservation des vidéos.

### Suivi par l'orthophoniste : fautes, vidéos et bilan

- **Statistiques des fautes** (fiche du patient et page Bilan) : chaque essai analysé par le moteur garde son détail
  lettre par lettre (`EssaisAnalyses`, jamais envoyé au navigateur de l'enfant). La page demande au moteur
  `POST /bilan`, qui calcule les lettres difficiles, les mots difficiles et les fautes fréquentes sans rien garder.
- **Vidéos de prononciation** : les dernières sur la fiche, toutes dans le bilan, chacune reliée à « Vérifier la séance ».
- **Bilan** (`/orthophoniste/patients/{id}/bilan`) : progrès, statistiques, séances, vidéos, et observations pour les
  parents. L'orthophoniste écrit une observation (son ou thème, statut, texte, conseil pour la maison) : elle apparaît
  aussitôt dans « Observations et conseils » de l'espace parents. Le bilan s'imprime ou s'enregistre en PDF.
- **Contrat :** `SuiviService` a deux méthodes de plus, `ajouterBilanParent` et `retirerBilanParent`
  (méthodes par défaut : un back-end qui ne les fournit pas compile toujours, mais refuse l'ajout).
  `EssaisAnalyses` est gardé dans la base (voir « Données gardées par le site »).

## Appels faits par les pages

| Adresse | Paramètres | Réponse |
|---|---|---|
| `POST /api/analyser-audio` | `audio` (fichier), `etape`, `video` (facultatif : la bouche, Nutq Plus avec accord) | JSON ci-dessus, plus `messagesFautes` et `videoConseil` |
| `GET /exercice/voix` | `texte` : un mot ou un exercice de la séance en cours | MP3 de la voix modèle ; 404 (texte hors séance) ou 503 (moteur) : voix de l'appareil |
| `GET /etat-moteur` | aucun | `{"actif": true, "disponible": true}` |
| `POST /parents/enfants/{id}/video-bouche` | `accord` (`true` ou `false`) | Retour à la page (Nutq Plus) |
| `POST /orthophoniste/patients/{id}/bilan/observations` | `son`, `statut` (`a-travailler`, `en-progres`, `acquis`), `explication`, `conseil` | Retour au bilan |
| `POST /orthophoniste/patients/{id}/bilan/observations/{n}/retrait` | aucun | Retour au bilan |
| `POST /orthophoniste/propositions` | `langue`, `son`, `type` (`mots` ou `phrases`) | Liste JSON de lignes |
| `POST /connexion` | `identifiant`, `motDePasse`, `espace` | Ouvre l'espace du compte, ou retour avec une erreur |
| `GET /inscription/verification` | aucun | Saisie du code (compte créé, pas encore vérifié) |
| `POST /inscription/verification` | `code` | Ouvre le compte, ou retour avec une erreur |
| `POST /inscription/verification/renvoi` | aucun | Envoie un nouveau code (30 secondes entre deux) |
| `POST /inscription` | `nom`, `identifiant`, `motDePasse`, `espace` (`parent` ou `orthophoniste`) | Inscription de l'enfant ou profil, ou retour avec une erreur |
| `POST /orthophoniste/profil` | `ville`, `debut`, `diplome`, `specialites`, `langues`, `presentation` | Retour à la page |
| `POST /deconnexion` | aucun | Retour à l'accueil |
| `POST /enfant/entree` | `identifiant` | Ouvre la carte de l'enfant, ou retour avec une erreur |
| `POST /enfant/sortie` | aucun | Change de joueur |
| `POST /parents/inscription` | `prenom`, `nom`, `naissance` (AAAA-MM-JJ) | Choix de la formule, ou formulaire avec une erreur |
| `POST /parents/inscription/formule` | `accord` | Inscription gratuite : page de l'enfant, ou retour avec une erreur |
| `POST /parents/enfants/{id}/orthophoniste` | `orthophoniste`, `accord` | Passage à Nutq Plus : page de l'enfant, ou choix avec une erreur |
| `POST /parents/enfants/{id}/seance` | `son` (par exemple `fr-ch`) | L'IA prépare les mots, retour à la page (formule gratuite) |
| `POST /parents/inscription/orthophoniste` | `orthophoniste`, `accord` | Page de l'enfant inscrit, ou choix avec une erreur |
| `POST /parents/orthophonistes/{id}/avis` | `note` (1 à 5), `commentaire` | Retour à la page |
| `POST /parents/orthophonistes/{id}/avis/suppression` | aucun | Retour à la page |
| `POST /orthophoniste/avis/{avis}` | `reponse` | Retour à la page |
| `POST /parents/code` | `code`, `naissance` (AAAA-MM-JJ) | Affiche l'enfant, son orthophoniste et le tarif de Nutq Plus |
| `POST /parents/code/confirmer` | `enfant`, `accord` | Confirme le paiement simulé et rattache la fiche du cabinet au parent |
| `GET /orthophoniste/paiements` | Compte orthophoniste connecté | Détail des abonnements et gains de ce compte |
| `POST /orthophoniste/ajout` | `prenom`, `nom`, `naissance` | Code du parent, ou formulaire avec une erreur |
| `POST /orthophoniste/patients/{id}/annulation` | aucun | Retour à la liste |
| `POST /parents/jouer` | `enfant` | Ouvre la carte de cet enfant |
| `POST /enfant/nouvelle` | `langue` | Nouvelle séance, retour à la carte |
| `POST /enfant/aides` | `syllabes`, `espacement`, `phraseEnAvant` | Retour à la carte |
| `POST /exercice/suite` | `etape` | Retour à la carte, ou fin de séance si tout est fait |
| `POST /bilan` | aucun | Termine la séance et envoie le feedback |
| `POST /orthophoniste/patients/{id}/programme` | `langue`, `son`, `exercices` | Retour à la page |
| `POST /orthophoniste/patients/{id}/suivi` | `prochaineSeance`, `messageParents` | Retour à la page |
| `POST /orthophoniste/patients/{id}/seances/{seance}` | `mot-{ligne}-{mot}` : `reussi` ou `a-revoir` | Retour à la page |
| `POST /orthophoniste/patients/{id}/feedbacks-lus` | aucun | Retour à la page |

Si un des deux appels JSON échoue, la page affiche un message et propose de réessayer.

## À décider ensemble

- **Gestion des comptes :** qui contrôle les diplômes des orthophonistes et avec quel document, comment vérifier l'adresse d'un parent, et que faire en cas de mot de passe oublié. Aucune page n'existe encore pour cela.
- **Nutq Plus :** quel prix, qui reçoit l'argent, quelle part pour l'orthophoniste, et les patients déjà suivis au cabinet paient-ils ? Aucune page ne permet encore d'arrêter Nutq Plus : que garde alors l'orthophoniste ?
- **Choix de l'orthophoniste :** aujourd'hui, le parent choisit et l'enfant est relié tout de suite. Faut-il que l'orthophoniste accepte d'abord ?
- **Enfant inscrit deux fois :** si le parent et l'orthophoniste créent chacun une fiche, il y en a deux. Faut-il pouvoir les réunir ?
- **Enfant avec deux parents :** un code ne relie qu'un seul compte. Faut-il en donner un deuxième ?
- **Faux avis :** un parent peut noter dès l'inscription, car l'enfant est relié tout de suite. Faut-il attendre une première séance avec l'orthophoniste ?
- **Avis abusifs :** qui retire un avis insultant ou qui contient une information de santé ? Aucun bouton de signalement n'existe encore. Les orthophonistes doivent aussi être informés que les avis sont publics pour les parents.
- **Voix des enfants :** où part l'audio, combien de temps il est gardé, et avec quel consentement. L'espace parents affirme aujourd'hui qu'aucun enregistrement n'est stocké sur un serveur externe et que le consentement est actif : ce texte devra correspondre à la réalité.
