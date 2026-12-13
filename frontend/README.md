# Nutq (نُطق) — site Spring Boot

Site d'aide à la prononciation en français et en arabe, pour les enfants de 6 à 12 ans, leurs parents et leur
orthophoniste. Il garde toutes les données et appelle le moteur IA Python (`../backend`) pour écouter la voix.

## Les deux formules

| Formule | Contenu |
|---|---|
| Nutq (gratuite) | Exercices par niveaux (syllabes, mots, phrases) et voix modèle. Après chaque lecture : chaque mot **juste ou faux**, l'endroit de l'erreur est souligné, l'enfant réessaie. Le parent choisit le son, et s'il veut seulement des syllabes, des mots ou des phrases. |
| Nutq Plus (payante) | En plus : le détail de chaque faute (mot en couleurs, conseil, « Entendu »), la vidéo YouTube de correction, la vidéo de la bouche (accord écrit du parent) et un orthophoniste choisi parmi ceux qui correspondent aux critères du parent, qui suit l'enfant et fait le bilan. |

C'est le serveur qui décide de la formule, jamais la page : en formule gratuite, la page ne reçoit pas le détail.
Nutq Plus est une formule payante. Son tarif sera fixé après étude du marché. En attendant, la démonstration permet d'activer le suivi et de choisir un orthophoniste ou de saisir un code du cabinet. L’historique des paiements commence lorsqu’un montant est défini et qu’un paiement simulé est confirmé.

## Lancer le site

1. Lancer le moteur IA : `backend\lancer_api.bat` (http://localhost:8000).
2. Ouvrir `nutq.code-workspace` dans VS Code et appuyer sur F5 (« Lancer Nutq avec le moteur IA »).
   Le site s'ouvre sur http://localhost:8080.
3. Vérifier : http://localhost:8080/etat-moteur doit dire `"disponible":true`.

Si le moteur s’arrête, les exercices déjà chargés ou prescrits restent consultables. La carte invite l’enfant
à réessayer si son parcours est indisponible. La configuration « Lancer Nutq (démonstration, sans moteur IA) »
utilise les exercices et résultats simulés.

- **Données** : base H2 dans `data/nutq-base.mv.db` (jamais sur GitHub). Comptes, enfants, séances, étoiles,
  niveaux, accords vidéo, avis et profils y restent après un redémarrage. Supprimer ce fichier repart de zéro.
- Les configurations F5 activent les comptes de démonstration sur la boucle locale. Les identifiants adultes sont
  `parent` / `exemple-parent` et `orthophoniste` / `exemple-orthophoniste`. Chaque adulte associe son application d’authentification lors de la première connexion et conserve les codes de secours. Les parents retrouvent les identifiants de jeu sur la fiche de leurs enfants.
- À l’inscription, le parent ou l’orthophoniste choisit un mot de passe de 15 à 128 caractères et confirme son contact. L’affichage du code de contact nécessite le mode de démonstration local. Pour activer la réception réelle, renseigner les identifiants SMTP pour l’e-mail et les accès Infobip ou Brevo pour le SMS. [Configurer les deux canaux](docs/BACKEND.md#comptes--base-de-données-et-vérification-de-le-mail-ou-du-téléphone).
- Le moteur charge ses clés depuis l’environnement ou `backend/.env`. Le lanceur local crée ce fichier privé au premier démarrage. Le site charge la même clé serveur depuis ce fichier lorsque son répertoire de travail est `frontend`.
- Sur un hébergement public, servir le site en HTTPS, activer les cookies sécurisés (`server.servlet.session.cookie.secure=true`), garder l’API sur le réseau privé et désactiver les options de démonstration. La double authentification est active par défaut. Conserver la clé maître MFA avec les sauvegardes protégées ou fournir `NUTQ_MFA_CLE` (32 octets aléatoires encodés en Base64) depuis le gestionnaire de secrets du déploiement.
- Les limites de tentatives du mot de passe et du code enfant s’appliquent par instance du site. Pour plusieurs instances, utiliser une limitation partagée. Les blocages du second facteur sont enregistrés en base.
- Tests du site : `mvn test`. Le CSS Tailwind est servi depuis le site. Pour le régénérer après un changement de classes, exécuter depuis `frontend` la commande `npx tailwindcss@3.4.17 -c tailwind.config.cjs -o src/main/resources/static/css/tailwind.css --minify`.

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
| `parents/code.html`, `parents/invitation-plus.html` | Vérifier le code du cabinet et confirmer Nutq Plus auprès de l'orthophoniste affiché | `/parents/code`, `/parents/code/confirmer` |
| `orthophoniste/paiements.html` | Historique des paiements simulés et gains de l'orthophoniste connecté (85 % avec code du cabinet, 60 % pour un choix sur Nutq) | `/orthophoniste/paiements` |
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
