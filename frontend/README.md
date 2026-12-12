# Nutq (نُطق)

Site d'aide à la prononciation en français et en arabe, pour les enfants de 6 à 12 ans, leurs parents et leur orthophoniste.

**Version de démonstration :** l'analyse de la voix, les propositions de l'IA et les données sont simulées.

## Les deux formules

| Formule | Contenu |
|---|---|
| Nutq (gratuite) | L'IA seule : elle prépare les mots et analyse la lecture. Les parents voient les progrès. |
| Nutq Plus (payante) | La même aide, plus un orthophoniste choisi par les parents. |

Le prix affiché se règle dans `application.properties` (`nutq.formule.prix`). Aucun paiement réel n'est branché.

## Lancer le site

Ouvrir `nutq.code-workspace` dans VS Code, puis appuyer sur F5. Le site s'ouvre sur http://localhost:8080.

Le site utilise le moteur IA par défaut : lancer d'abord `backend\lancer_api.bat`, puis choisir « Lancer Nutq avec
le moteur IA » dans le menu Exécuter. Vérifier : http://localhost:8080/etat-moteur doit dire `"disponible":true`.
Sans moteur, le site marche quand même (mots de démonstration, et l'enfant est prévenu que l'écoute ne marche pas). Voir `docs/BACKEND.md`, partie « Moteur IA Python branché ».
Les comptes de démonstration sont dans `src/main/resources/application.properties`.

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
| `compte/connexion.html` | Connexion des adultes | `/connexion` |
| `compte/creation.html` | Création d'un compte parent ou orthophoniste | `/inscription`, `/inscription?espace=orthophoniste` |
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

### Le style, les scripts et les images : `src/main/resources/static`

| Fichier | Contenu |
|---|---|
| `css/commun.css` | Polices, étoiles, avis, aides à la lecture |
| `css/adulte.css` | Style des pages d'adultes : couleurs, boutons (`.btn`), blocs (`.bloc`), champs (`.champ`), accueil |
| `css/enfant.css` | Carte, exercice, coffre |
| `css/orthophoniste.css` | Fiche d'un patient, correction |
| `js/exercice.js` | Écoute, micro et résultat de l'exercice |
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
| `demo` | Fausses données, à remplacer par le back-end |

## Documents

- `docs/BACKEND.md` : comment brancher le back-end
- `docs/Nutq-Architecture.pdf` : présentation technique
