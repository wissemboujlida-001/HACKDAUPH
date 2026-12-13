# HACKDAUPH — Nutq (نُطق), Hackathon Dauphine 2026 « AI for Inclusion »

Nutq aide les enfants de 6 à 12 ans qui ont du mal à prononcer certains sons, en **français** et en **arabe**.
L'enfant lit à voix haute, et l'IA écoute chaque son, dit ce qui est juste ou faux et l'aide à corriger.
L'**orthophoniste reste dans la boucle** : il suit les progrès et les fautes, revoit le mouvement de la bouche
(avec l'accord écrit du parent) et fait le bilan. **Nutq ne pose jamais de diagnostic.**

## Ce que fait Nutq

| | Nutq (gratuit) | Nutq Plus (payant) |
|---|:---:|:---:|
| Exercices par niveaux : syllabes, puis mots, puis phrases ; niveau suivant à 80 % de réussite, ou seulement le type choisi par le parent | ✅ | ✅ |
| Voix modèle du bouton « Écouter » (voix tunisienne en arabe, voix d'enfant en français) | ✅ | ✅ |
| Résultat : chaque mot **juste ou faux**, erreur soulignée, l'enfant réessaie jusqu'à réussir | ✅ | ✅ |
| Le détail : mot en couleurs lettre par lettre, chaque faute expliquée, un conseil, « Entendu : /…/ » | — | ✅ |
| Vidéo YouTube choisie pour corriger **cette** faute | — | ✅ |
| Vidéo de la **seule zone de la bouche** pendant la lecture (accord écrit du parent) | — | ✅ |
| Un orthophoniste, choisi parmi ceux qui correspondent aux critères du parent (langue, difficulté, gouvernorat), classés selon les avis et le diplôme vérifié | — | ✅ |
| Pour l'orthophoniste : statistiques des fautes par lettre et par mot, vidéos, bilan imprimable, exercices à choisir | — | ✅ |

Pour chaque son, le parcours suit la même progression en français et en arabe. Au niveau 1, l'enfant lit
une syllabe par exercice. Au niveau 2, il lit un mot entier par exercice. Au niveau 3, il lit les deux phrases
du lexique pour ce son, une par exercice.

Dans une séance personnalisée par l'orthophoniste, un mot peut être précédé d'une syllabe préparatoire
si elle garde la même prononciation à la lecture isolée.

**Comment l'IA juge.** Un modèle de reconnaissance des sons (wav2vec2) écoute la voix brute de l'enfant, sans
réduction de bruit du navigateur, qui déforme les « s » et les « ch ». Le moteur compare ensuite chaque son à la
prononciation attendue, vérifiée à la main dans le lexique, en jugeant d'abord le son travaillé. Quand il n'est
pas sûr, il le dit (« Je ne suis pas sûr d'avoir bien entendu… Redis le mot ») et ne compte rien : jamais un faux
résultat.

## Architecture

```
Navigateur (enfant, parents, orthophoniste)
        │
        ▼
frontend/ — Spring Boot (Java)            comptes vérifiés par e-mail, enfants, séances, étoiles, niveaux,
        │   base H2 (data/nutq-base)      accords vidéo, vidéos de la bouche, avis, profils des orthophonistes ;
        │                                 décide de la formule (gratuite ou Plus)
        │  HTTP + JSON (backend/API.md)
        ▼
backend/ — moteur IA Python (FastAPI)     analyse de la voix, niveaux et syllabes, voix modèle, vidéo de
                                          correction, statistiques des fautes ; n'enregistre rien
```

## Lancer Nutq (Windows)

1. **Le moteur IA**, une seule fois : `backend\installer.bat`. Ensuite : `backend\lancer_api.bat`
   (http://localhost:8000). Les modèles (≈ 1 Go par langue) se téléchargent au premier essai.
2. **Le site** : ouvrir `frontend/nutq.code-workspace` dans VS Code, puis *Exécuter* → « Lancer Nutq avec le
   moteur IA ». Le site s'ouvre sur http://localhost:8080. Java 17 ou plus.
3. **Vérifier** : http://localhost:8080/etat-moteur doit afficher `"disponible":true`.

Si le moteur est arrêté, les exercices déjà chargés ou prescrits restent consultables. Pour un nouveau parcours,
la carte invite l’enfant à réessayer après le redémarrage du moteur.

**Comptes de démonstration** (créés au premier démarrage) :

| Qui | Identifiant | Mot de passe |
|---|---|---|
| Parent | `parent` | `exemple-parent` |
| Orthophoniste | `orthophoniste` | `exemple-orthophoniste` |
| Enfant (Nutq Plus) | `youssef-2741` ou `lina-5308`, dans « Espace enfant » | aucun |

Un nouveau compte demande un e-mail ou un téléphone, et un code à 6 chiffres. Tant qu'aucun envoi d'e-mail n'est
configuré, le code s'affiche sur la page (démonstration).

**Repartir de zéro** : arrêter le site et supprimer `frontend/data/nutq-base.mv.db`.

## Test temporaire sur Render

Le [déploiement Render gratuit](https://render.com/deploy?repo=https%3A%2F%2Fgithub.com%2Fwissemboujlida-001%2FHACKDAUPH) lance le site avec des comptes fictifs. Les exercices en français et en arabe utilisent le moteur de prononciation sur le PC de test. Garde le PC allumé et le tunnel en marche pendant la séance.

Dans Render, renseigne `NUTQ_PREVIEW_ENGINE_URL` avec l’adresse HTTPS du tunnel et `NUTQ_CLE_SERVEUR` avec la clé privée de ce moteur de test. Si le tunnel redémarre avec une nouvelle adresse, mets à jour l’URL dans Render et redéploie le service.

À l’ouverture du site, utilise `tester` et le mot de passe `NUTQ_PREVIEW_PASSWORD` généré dans l’environnement Render. Les comptes de démonstration du tableau ci-dessus donnent ensuite accès aux espaces parent, enfant et orthophoniste. La base de test repart de zéro à chaque redémarrage. Utilise uniquement des données fictives et ta propre voix.

## Aperçu en ligne (GitHub Pages)

https://wissemboujlida-001.github.io/HACKDAUPH/ montre quelques pages de Nutq **telles que le serveur les rend**,
avec des données inventées : accueil, connexion, espace parents, espace orthophoniste (fiche et bilan d'un
patient), carte et exercice de l'enfant. C'est un aperçu : les formulaires, le micro et l'analyse de la voix ont
besoin de l'application complète (Spring Boot et moteur IA Python), et un bandeau le dit sur chaque page.

Le workflow `.github/workflows/pages.yml` le refait à chaque changement de `frontend/` sur `main` : il construit le
site, le lance en démonstration (sans moteur IA, base en mémoire) et enregistre les pages avec
`frontend/scripts/pages_statiques.py`. Réglage à faire une seule fois : *Settings → Pages → Build and deployment →
Source : GitHub Actions*.

Pour voir l'aperçu sur son PC avant de pousser (après avoir lancé le site en démonstration sur le port 8080) :

```powershell
python frontend\scripts\pages_statiques.py --serveur http://localhost:8080 --base / --sortie _site
python -m http.server 8000 --directory _site      # puis ouvrir http://localhost:8000
```

## Organisation du dépôt

| Dossier | Contenu |
|---|---|
| [`backend/`](backend/) | moteur IA Python et API REST (FastAPI) — [backend/README.md](backend/README.md) |
| [`backend/API.md`](backend/API.md) | contrat entre le site et le moteur : routes, champs, exemples |
| [`frontend/`](frontend/) | site Spring Boot : pages, contrôleurs, base de données — [frontend/README.md](frontend/README.md) |
| [`frontend/docs/BACKEND.md`](frontend/docs/BACKEND.md) | comment le site utilise le moteur et ce qu'il garde |
| [`docs/`](docs/) | notes de l'équipe, première version (Streamlit) |

## Tests

- Moteur : `cd backend` puis `.venv\Scripts\python.exe -m pytest tests -q` (51 tests, sans télécharger de modèle).
- Site : `cd frontend` puis `mvn test` (49 tests, dont un faux moteur et un moteur arrêté).

## Protection des enfants et cadre

- Pseudonymes et identifiants sans nom de famille ; aucune donnée d'enfant, vidéo, base ou mot de passe sur GitHub.
- Vidéo de la **seule zone de la bouche**, seulement avec l'**accord écrit du parent**, vue seulement par son
  orthophoniste ; retirer l'accord supprime les vidéos.
- La voix est analysée en mémoire par le moteur, puis oubliée.
- Les mots de passe sont hachés (PBKDF2), et les comptes sont vérifiés par code.
- Pas de diagnostic : l'orthophoniste valide et corrige l'avis de l'IA.
- Accessibilité : chaque couleur a aussi un soulignement différent et un texte ; voix modèle pour les enfants
  qui lisent difficilement.
- Cadre suivi : CDPH (art. 5, 9, 22), WCAG, UNDIS 2.0.

**Limites connues** : pas d'envoi de SMS (service payant à brancher) ; paiement non branché ; diplômes des
orthophonistes à faire vérifier par une personne avant de vraies familles ; modèle entraîné sur des voix
d'adultes, à valider sur des voix d'enfants.
