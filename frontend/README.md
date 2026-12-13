# Nutq (نُطق) — site Spring Boot

Site d'aide à la prononciation en français et en arabe, pour les enfants de 6 à 12 ans, leurs parents et leur
orthophoniste. Il garde toutes les données et appelle le moteur IA Python (`../backend`) pour écouter la voix.

## Les deux formules

| Formule | Contenu |
|---|---|
| Nutq (gratuite) | Exercices par niveaux (syllabes, mots, phrases) et voix modèle. Après chaque lecture : chaque mot **juste ou faux**, l'endroit de l'erreur est souligné, l'enfant réessaie. Le parent choisit le son, et s'il veut seulement des syllabes, des mots ou des phrases. |
| Nutq Plus (payante) | En plus : le détail de chaque faute (mot en couleurs, conseil, « Entendu »), la vidéo YouTube de correction, la vidéo de la bouche (accord écrit du parent) et un orthophoniste choisi parmi ceux qui correspondent aux critères du parent, qui suit l'enfant et fait le bilan. |

C'est le serveur qui décide de la formule, jamais la page : en formule gratuite, la page ne reçoit pas le détail.
Le prix affiché se règle dans `application.properties` (`nutq.formule.prix`). Aucun paiement réel n'est branché.

## Lancer le site

1. Lancer le moteur IA : `backend\lancer_api.bat` (http://localhost:8000).
2. Ouvrir `nutq.code-workspace` dans VS Code et appuyer sur F5 (« Lancer Nutq avec le moteur IA »).
   Le site s'ouvre sur http://localhost:8080.
3. Vérifier : http://localhost:8080/etat-moteur doit dire `"disponible":true`.

Sans moteur, le site marche quand même (mots de démonstration, et l'enfant est prévenu que l'écoute ne marche
pas). La configuration « Lancer Nutq (démonstration, sans moteur IA) » invente l'analyse de la voix.

- **Données** : base H2 dans `data/nutq-base.mv.db` (jamais sur GitHub). Comptes, enfants, séances, étoiles,
  niveaux, accords vidéo, avis et profils y restent après un redémarrage. Supprimer ce fichier repart de zéro.
- **Comptes de démonstration** : `parent` / `exemple-parent`, `orthophoniste` / `exemple-orthophoniste`
  (`src/main/resources/application.properties`) ; enfants `youssef-2741`, `lina-5308`, `adam-9162`, `nour-6475`.
- **Nouveau compte** : un e-mail ou un téléphone, puis un code à 6 chiffres. Sans envoi d'e-mail configuré, le code
  s'affiche sur la page (`nutq.verification.demo=true`). Envoi réel : voir `docs/BACKEND.md`, partie « Comptes ».
- **Tests** : `mvn test` (49 tests).

Ce qui se passe entre le site et le moteur : `docs/BACKEND.md` et `../backend/API.md`.

## Où trouver quoi

### Les pages : `src/main/resources/templates`

| Fichier | Page | Adresse |
|---|---|---|
| `accueil.html` | Présentation aux parents et aux orthophonistes, entrée de l'enfant | `/` |
| `error.html` | Page introuvable ou erreur | |
| `fragments/layout.html` | Polices et styles, pied de page, niveau du jeu, en-tête de l'enfant | toutes les pages |
| `fragments/adulte.html` | Barre de navigation, icônes, étapes de l'inscription, graphique des progrès | accueil, connexion, espaces parents et orthophoniste |
| `fragments/profil.html` | Expérience, spécialités et diplôme d'un orthophoniste | choix, avis, profil |
| `fragments/formules.html` | Contenu et prix des deux formules | accueil, inscription |
| `fragments/avis.html` | Étoiles, répartition des notes, un avis | pages des avis |
| `fragments/recommandation.html` | Un orthophoniste dans le classement, avec ses points clés | choix de l'orthophoniste |
| `fragments/statistiques.html` | Statistiques des fautes et vidéos de la bouche | fiche et bilan d'un patient |
| `compte/connexion.html` | Connexion des adultes | `/connexion` |
| `compte/creation.html` | Création d'un compte parent ou orthophoniste | `/inscription`, `/inscription?espace=orthophoniste` |
| `compte/verification.html` | Code reçu par e-mail ou téléphone | `/inscription/verification` |
| `enfant/entree.html` | Entrée avec l'identifiant | `/enfant/entree` |
| `enfant/carte.html` | Carte de la séance | `/enfant` |
| `enfant/exercice.html` | Exercice de lecture | `/exercice` |
| `enfant/bilan.html` | Coffre et bilan | `/bilan` |
| `parents/suivi.html` | Avancement de l'enfant | `/parents` |
| `parents/inscription.html` | Inscription, étape 1 : l'enfant | `/parents/inscription` |
| `parents/formule.html` | Inscription, étape 2 : Nutq gratuit ou Nutq Plus | `/parents/inscription/formule` |
| `parents/choix.html` | Nutq Plus : classement, avis et choix de l'orthophoniste | `/parents/inscription/orthophoniste`, `/parents/enfants/{id}/orthophoniste` |
| `parents/code.html` | Rejoindre un enfant avec le code de l'orthophoniste | `/parents/code` |
| `parents/orthophonistes.html` | Orthophonistes classés selon leurs avis | `/parents/orthophonistes` |
| `parents/avis.html` | Avis sur un orthophoniste, donner le sien | `/parents/orthophonistes/{id}` |
| `orthophoniste/patients.html` | Liste des patients | `/orthophoniste` |
| `orthophoniste/profil.html` | Expérience et présentation, lues par les parents | `/orthophoniste/profil` |
| `orthophoniste/ajout.html` | Ajout d'un patient du cabinet | `/orthophoniste/ajout` |
| `orthophoniste/invitation.html` | Code à donner au parent | `/orthophoniste/patients/{id}/invitation` |
| `orthophoniste/avis.html` | Avis reçus et réponses | `/orthophoniste/avis` |
| `orthophoniste/fiche.html` | Fiche d'un patient | `/orthophoniste/patients/{id}` |
| `orthophoniste/verification.html` | Correction de l'avis de l'IA | `/orthophoniste/patients/{id}/seances/{seance}` |
| `orthophoniste/bilan.html` | Bilan imprimable : progrès, fautes, vidéos, observations pour les parents | `/orthophoniste/patients/{id}/bilan` |

### Le style, les scripts et les images : `src/main/resources/static`

| Fichier | Contenu |
|---|---|
| `css/commun.css` | Polices, étoiles, avis, aides à la lecture |
| `css/adulte.css` | Style des pages d'adultes : couleurs, boutons (`.btn`), blocs (`.bloc`), champs (`.champ`), accueil |
| `css/enfant.css` | Carte, exercice, coffre |
| `css/orthophoniste.css` | Fiche d'un patient, correction |
| `js/exercice.js` | Voix modèle, micro (voix brute en WAV), résultat de l'exercice |
| `nutq/enregistreur`, `nutq/face_mesh` | Vidéo de la seule zone de la bouche (Nutq Plus) |
| `js/orthophoniste.js` | Choix des mots |
| `img/` | Logo et icônes |

### Le code Java : `src/main/java/tn/nutq/web`

| Dossier | Contenu |
|---|---|
| `controller` | Un contrôleur par espace : accueil, connexion, enfant, parent, orthophoniste. `AvisController` est commun aux deux derniers, `ProfilController` gère le profil de l'orthophoniste |
| `saisie` | Vérification des formulaires |
| `jeu` | Étoiles, niveaux, badges, coffre, carte |
| `securite` | Qui a accès à quoi |
| `model` | Données échangées |
| `service` | Les 8 interfaces que le back-end doit fournir |
| `demo` | Données de démonstration au premier démarrage, gardées ensuite dans la base |
| `compte` | Comptes, profils des orthophonistes et avis dans la base H2 ; mots de passe hachés, code de vérification |
| `sauvegarde` | Garde l'état des services (enfants, séances, étoiles…) dans la base, relu au démarrage |
| `moteur` | Appels au moteur IA : analyse, niveaux, syllabes, voix modèle, état du moteur |
| `bouche` | Accord du parent et vidéos de la bouche |

## Documents

- `docs/BACKEND.md` : le moteur IA, les données gardées, et comment brancher un autre back-end
- `docs/Nutq-Architecture.pdf` : présentation technique
