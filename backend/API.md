# API Nutq — contrat entre le frontend (Spring Boot) et le moteur Python

Base : `http://localhost:8000` · Documentation interactive (essayer les routes) : **`/docs`** ·
Exemple d'intégration qui marche : **`/static/enregistreur/`**

Toutes les réponses sont en JSON (camelCase), sauf `/voix` (MP3) et les vidéos (webm).
Erreurs : `422` données invalides / audio illisible / aucune voix (jamais un faux résultat), `401` clé
orthophoniste manquante, `404` introuvable, `409` séance terminée, `413` fichier trop gros.

## Lancer

```powershell
cd backend
.venv\Scripts\python.exe -m api.initialiser_cles
.venv\Scripts\python.exe -m uvicorn api.main:app --port 8000      # ou : lancer_api.bat
```

Les routes métier exigent `X-Cle-Serveur`. Le lanceur local crée les deux clés dans `backend/.env` au premier démarrage. Garder ces clés côté serveur.

Réglages (variables d'environnement, voir `.env.example`) : `NUTQ_CLE_ORTHOPHONISTE` (clé des routes
orthophoniste), `NUTQ_CORS_ORIGINS` (adresses du frontend autorisées), `NUTQ_DONNEES` (dossier des données).

## Architecture

```
Navigateur (pages Thymeleaf, exercice.js)  ──►  Spring Boot (comptes, patients, programmes, séances, étoiles)
                                                     │  HTTP + JSON (cette API)
                                                     ▼
                                            Backend Python Nutq (ce dossier) : analyse de la voix, lexique,
                                            voix modèle, vidéos de correction, bilan des lettres
```

Spring Boot garde les données (base H2 : comptes, enfants, séances, étoiles, niveaux, essais analysés, accords
vidéo, vidéos de la bouche) ; le moteur Python **analyse et oublie** (routes « sans mémoire »).

Routes appelées par le site Spring : `/sante`, `/analyser`, `/parcours/sons`, `/parcours`, `/syllabes`,
`/propositions`, `/bilan`, `/voix`. Les routes `/patients/...` du mode autonome (plus bas) ne sont **pas utilisées par le site** :
elles servent seulement à essayer le moteur seul (page d'exemple), sans Spring Boot.

## Offres : gratuite et payante

Spring Boot sait si le parent est abonné ; il l'indique au moteur avec le champ **`offre`**
(`gratuite` par défaut, ou `payante`). Le moteur ne renvoie que ce que l'offre permet.

| Service | Gratuite | Payante | Où |
|---|:---:|:---:|---|
| Exercices, niveaux, étoiles, nouvel essai jusqu'à réussir | ✅ | ✅ | Spring Boot (programme, étapes, `etoiles`) |
| Juste ou faux, mot par mot (`motsStatuts`) | ✅ | ✅ | `/analyser` |
| Le détail : mot en couleurs, chaque faute expliquée, un conseil, « Entendu : /…/ » (`retour`) | — | ✅ | `/analyser` ; **retiré par Spring Boot en formule gratuite** |
| **Vidéo YouTube** qui corrige la faute | — | ✅ | `/analyser` → `videoConseil` (null en gratuite) |
| **Vidéo de la bouche** pendant la prononciation (avec l'accord du parent) | — | ✅ | enregistreur dans la page → Spring Boot la garde |
| **Suivi par un orthophoniste** : vidéos, statistiques des fautes **par mot** et **par lettre**, progrès | — | ✅ | Spring Boot (comptes) + `POST /bilan` → `motsDifficiles`, `lettresDifficiles` |

Le moteur renvoie toujours `retour` et `details` : Spring Boot garde `details` pour les statistiques, et ne
montre `retour` qu'en Nutq Plus (en gratuite, la page reçoit seulement juste ou faux et un message court).

Important : c'est **Spring Boot** qui décide de l'offre. Pour qu'un navigateur ne puisse pas demander
`offre=payante` lui-même, le moteur ne doit être appelé **que par Spring Boot** : lancer l'API sur
`127.0.0.1` (c'est le cas de `lancer_api.bat`) et définir `NUTQ_CLE_SERVEUR` ; Spring Boot envoie alors
l'en-tête `X-Cle-Serveur` à chaque appel (sinon : 401). `/sante`, `/docs` et `/static/` restent libres.

## Les routes utilisées par le frontend Spring Boot

| Appel du frontend (Spring Boot) | Route Python | Rôle |
|---|---|---|
| `POST /api/analyser-audio` (exercice.js) | `POST /analyser` | analyser la lecture : statut par mot, message, astuce, **fautes lettre par lettre**, vidéo de correction |
| `POST /orthophoniste/propositions` (orthophoniste.js) | `GET /propositions?langue=fr&son=ch&type=mots` | mots / syllabes / phrases à proposer pour un son (`type` = `mots`, `syllabes` ou `phrases`) |
| fiche patient : lettres difficiles | `POST /bilan` | lettres difficiles + fautes fréquentes, à partir des `details` gardés de chaque essai |
| bouton « Écouter » : `GET /exercice/voix?texte=…` (exercice.js) | `GET /voix?texte=…&langue=ar` | voix modèle **tunisienne** (ar) / voix d'enfant (fr), MP3 — utile car la voix arabe manque souvent sur les appareils. Seulement les mots de la séance en cours ; sans réponse en 6 s, la voix de l'appareil |
| vérification au démarrage, puis au plus toutes les 15 s ; `GET /etat-moteur` | `GET /sante` | le moteur répond-il ? Sinon : mots de démonstration et message à l'enfant, jamais une fausse analyse |
| encadré `schema-bouche-box` | `videoConseil` dans la réponse d'`/analyser` | vidéo YouTube qui corrige **cette** faute (`<iframe src="urlIntegration">`) |
| séances de l'enfant, niveau par niveau | `GET /parcours?langue=fr&son=ch&niveau=1&graine=0` | Une ligne par exercice au format de `LecteurProgramme`. Le niveau 1 puise dans `syllabes`, le niveau 2 dans `mots` et le niveau 3 présente les deux entrées de `phrases` du son travaillé. |
| mots choisis par l'orthophoniste | `POST /syllabes` | découpage du mot et liste des syllabes contenant le son ciblé dont la prononciation isolée correspond à celle du mot |
| choix du son par le parent | `GET /parcours/sons` | les sons du parcours, dans l'ordre, pour les deux langues |
| — | `GET /sante` | le moteur répond ? |
| — | `GET /lexique/{langue}` | tous les sons du lexique, avec syllabes, mots et phrases |
| — | `GET /videos-youtube/suggestion?langue=ar&son=k&sonDit=w` | vidéo pour une erreur donnée |

### `POST /analyser` (multipart/form-data)

| Champ | Détail |
|---|---|
| `audio` | fichier webm, ogg, mp4 ou wav (tel que le navigateur l'envoie) |
| `langue` | `fr` ou `ar` |
| `mots` | liste JSON des mots attendus, dans l'ordre : `["Le","chat","dort"]` (sans les `/` ni les `( )` du programme) |
| `etape`, `essai` | entiers à partir de 1 |
| `offre` | `gratuite` (par défaut) ou `payante` : la vidéo YouTube n'est renvoyée qu'en `payante` |
| `son` | le son travaillé (`ch`, `ʃ`, `ش`…) : ses fautes comptent d'abord, comme dans la première version |
| `niveauHabituel` | facultatif : volume habituel de la voix de l'enfant (dB), le `niveauVoix` de ses mots réussis ; une voix bien plus faible n'est pas jugée (422) |

**Un seul mot** (ou une syllabe) : jugé comme l'onglet « Mot » d'`app.py` (`analyser_mot`).
**Plusieurs mots** : jugés comme l'onglet « Phrase » (`analyser_phrase`).

Spring Boot ajoute ensuite `etoiles` et `etoilesSeance` avant de répondre au navigateur, et **garde le champ
`details`** de chaque essai : c'est ce qu'il renverra à `/bilan`.

### Réponse d'`/analyser`

```json
{
  "offre": "payante",
  "confiance": 0.91,
  "motsStatuts": ["erreur"],
  "feedbackMessage": "Presque ! Regarde où est l'erreur, puis redis tout le mot.",
  "astuceTactile": "💡 Arrondis les lèvres comme pour un bisou et recule un peu la langue : chhhh.",
  "erreurDetectee": true,
  "retour": {
    "genre": "presque",
    "titre": "Presque ! Regarde où est l'erreur, puis redis tout le mot.",
    "mots": [{"mot": "chat", "morceaux": [{"etat": "remplace", "texte": "ch"}, {"etat": "juste", "texte": "at"}], "explication": ""}],
    "messages": ["À la place de « ch », j'ai entendu « s »."],
    "conseil": "💡 Arrondis les lèvres comme pour un bisou et recule un peu la langue : chhhh.",
    "pourOrthophoniste": "Pour l'orthophoniste : ch → s (langue trop en avant)",
    "introVideo": "📺 Tu as dit « s » au lieu de « ch » : regarde cette vidéo",
    "noteGris": "",
    "entendu": "Entendu : /s a/   —   attendu : /ʃ a/"
  },
  "niveauVoix": -21.5,
  "details": [{
    "mot": "chat", "statut": "erreur", "motSaute": false,
    "sonsAttendus": ["ʃ", "a"], "entendu": ["s", "a"],
    "fautes": [{"son": "ʃ", "lettre": "ch", "sonDit": "s", "lettreDite": "s",
                "operation": "substitution", "typeErreur": "ch → s (langue trop en avant)", "position": 0,
                "message": "Dans « chat », tu as dit « s » au lieu de « ch »."}]
  }],
  "messagesFautes": ["À la place de « ch », j'ai entendu « s »."],
  "videoConseil": {
    "idYoutube": "nUu2udV0PKU", "url": "https://www.youtube.com/watch?v=nUu2udV0PKU",
    "urlIntegration": "https://www.youtube-nocookie.com/embed/nUu2udV0PKU",
    "titre": "Apprendre à prononcer le son « ch » à son enfant — conseils d'une orthophoniste",
    "son": "ʃ", "sonDit": "s", "precise": true, "choisieParOrthophoniste": false
  }
}
```

- `motsStatuts` : `ok`, `erreur`, ou `doute` (pas sûr d'avoir bien entendu : l'enfant redit, **rien n'est compté**).
- `retour` : ce que la page affiche, avec les phrases exactes de la première version.
  - `genre` : `bravo`, `presque`, `autre_mot`, `doute`, `rien` (mot seul) ou `phrase`.
  - `mots[].morceaux[].etat` : `juste` (vert), `remplace` (orange), `oublie` (rouge), `ajoute` (violet, en exposant),
    `incertain` (gris) ou `neutre` ; chaque état a aussi son soulignement.
  - Phrase : `titre` = « 3/5 mots bien lus », `messages` = « mot : explication » pour chaque mot fautif.
- `details` : pour les statistiques de l'orthophoniste (`POST /bilan`) ; son `message` cite le mot
  (« Dans « chat », tu as dit… »).
- `videoConseil` : seulement en `payante`, et seulement s'il existe une vidéo vraiment adaptée à la faute.
- `operation` : `substitution` (une autre lettre dite), `oubli` (`sonDit` = null), `ajout` (`son` = null).

### `POST /syllabes` (JSON)

```json
{ "langue": "fr", "son": "ch", "mots": ["chapeau", "vache", "machine"] }
```

Réponse : `[{"mot": "chapeau", "syllabes": ["cha", "peau"], "aTravailler": ["cha"]}, {"mot": "vache",
"syllabes": ["vache"], "aTravailler": []}, {"mot": "machine", "syllabes": ["ma", "chine"], "aTravailler": ["chine"]}]`.
Le champ `syllabes` donne le découpage complet du mot. Le champ `aTravailler` peut être vide, par exemple
pour un mot d'une seule syllabe ou pour « maison » avec le son /z/. Dans ce dernier cas, « son » se prononce
/sɔ̃/ isolément et /zɔ̃/ dans « maison ». Un son cible inconnu renvoie le statut HTTP 404.

En mode autonome, la réponse d'un essai (`/patients/.../essais`) contient en plus `seance`, `essai` (numéro), `videoEnregistree` et `raisonVideo`.

### `POST /bilan` (JSON)

```json
{ "essais": [ { "langue": "fr", "seance": "2026-12-12T10:15", "details": [ ...champ details reçu de /analyser... ] } ] }
```

Réponse : `{ "nbSeances", "nbEssais", "lettresDifficiles": [...], "motsDifficiles": [...], "fautesFrequentes": [...] }`.
`motsDifficiles[i]` : `{ "mot": "chat", "dit": 9, "rate": 5, "saute": 0, "reussite": 44,
"fautes": [{ "lettre": "ch", "lettreDite": "s", "operation": "substitution", "fois": 5 }], "debut": 0, "fin": 67 }`
— les statistiques des fautes **pour chaque mot**, pour l'orthophoniste (offre payante).
(même forme que plus bas dans « Côté orthophoniste »). Rien n'est gardé côté Python.

### Exemple Java (Spring Boot 3, `RestClient`)

```java
RestClient nutq = RestClient.builder().baseUrl("http://127.0.0.1:8000")
        .defaultHeader("X-Cle-Serveur", cleServeur)
        .build();

MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
form.add("audio", new MultipartInputStreamFileResource(fichier.getInputStream(), fichier.getOriginalFilename()));
form.add("langue", seance.getLangue());
form.add("mots", objectMapper.writeValueAsString(motsDeLEtape));   // ["Le","chat","dort"]
form.add("etape", etape);
form.add("essai", numeroEssai);
form.add("offre", parent.isAbonne() ? "payante" : "gratuite");     // décidé par Spring Boot, jamais par le navigateur
JsonNode resultat = nutq.post().uri("/analyser").contentType(MediaType.MULTIPART_FORM_DATA)
        .body(form).retrieve().body(JsonNode.class);
// 422 = audio illisible ou sans voix : demander à l'enfant de relire (jamais un faux résultat)

List<String> mots = nutq.get().uri("/propositions?langue={l}&son={s}&type={t}", langue, son, type)
        .retrieve().body(new ParameterizedTypeReference<>() {});
```

(`MultipartInputStreamFileResource` : une `InputStreamResource` qui renvoie le nom du fichier — ou
`new ByteArrayResource(fichier.getBytes()) { getFilename() { return "lecture.webm"; } }`.)

## Mode autonome : le Python garde aussi les séances (moteur seul, sans Spring Boot)

**Non utilisé par le site Spring**, qui garde lui-même les séances, les accords et les vidéos. Ces routes servent
à essayer le moteur seul, depuis une page d'exemple. Les données qu'elles écrivent restent dans `data/enfants/`
(ignoré par Git) et ne sont jamais lues par le site.

| | Route | Qui | Rôle |
|---|---|---|---|
| POST | `/patients/{patient}/seances` | enfant | commencer une séance → `seance` |
| POST | `/patients/{patient}/seances/{seance}/essais` | enfant | envoyer un essai : analyse + suivi + vidéo de la bouche |
| POST | `/patients/{patient}/seances/{seance}/terminer` | enfant | bouton « Terminer la séance » |
| GET | `/patients/{patient}/accord-video` | enfant | le parent a-t-il accepté qu'on filme la bouche ? |
| GET | `/patients` | ortho 🔑 | liste des patients |
| GET | `/patients/{patient}/seances` | ortho 🔑 | séances et essais |
| PUT | `/patients/{patient}/seances/{seance}/notes` | ortho 🔑 | notes de l'orthophoniste |
| GET | `/patients/{patient}/bilan` | ortho 🔑 | progrès, lettres difficiles, fautes fréquentes |
| POST / DELETE | `/patients/{patient}/accord-video` | ortho 🔑 | enregistrer / retirer l'accord écrit du parent |
| GET | `/patients/{patient}/videos/{nom}` | ortho 🔑 | revoir la vidéo de la bouche d'un essai |
| DELETE | `/patients/{patient}/videos` | ortho 🔑 | supprimer toutes ses vidéos |
| PUT / DELETE | `/videos-youtube` | ortho 🔑 | choisir la vidéo d'un son ou d'une erreur |

🔑 = en-tête supplémentaire obligatoire `X-Cle-Orthophoniste: <clé>`.
`patient` = **pseudonyme** (lettres, chiffres, `_`, `-`), jamais le vrai nom de l'enfant.

### Parcours d'un exercice en mode autonome (JavaScript)

```js
const API = "http://localhost:8000";
// 1. exercices disponibles
const lexique = await (await fetch(`${API}/lexique/fr`)).json();      // lexique.sons[i].mots[j].texte
// 2. la voix modèle
new Audio(`${API}/voix?texte=${encodeURIComponent("chat")}&langue=fr`).play();
// 3. une séance
const { seance } = await (await fetch(`${API}/patients/lina_07/seances`, { method: "POST" })).json();
// 4. l'enregistreur de la bouche (voir plus bas), puis l'envoi de l'essai
const form = new FormData();
form.append("audio", audio, "voix.wav");             // obligatoire
if (video) form.append("video", video, "bouche.webm"); // facultatif : gardée seulement avec l'accord du parent
form.append("langue", "fr");
form.append("mots", JSON.stringify(["chat"]));      // mots attendus, dans l'ordre
form.append("son", "ʃ");                            // son travaillé (facultatif)
form.append("niveau", "mot");                       // syllabe | mot | phrase
const resultat = await (await fetch(`${API}/patients/lina_07/seances/${seance}/essais`, { method: "POST", body: form })).json();
// 5. fin de visite
await fetch(`${API}/patients/lina_07/seances/${seance}/terminer`, { method: "POST" });
```

## L'enregistreur de la bouche (offre payante, à inclure dans la page d'exercice)

> **Déjà branché dans le frontend** (`frontend/src/main/resources/static/nutq/`) : la page d'exercice garde son
> bouton « Je lis » et pilote l'enregistreur avec `boutonInterne: false`, `rec.demarrer()` et `rec.arreter()`.

Seulement si le parent est abonné **et** a donné son accord écrit. La page envoie la vidéo à Spring Boot
avec l'audio ; Spring Boot la garde pour l'orthophoniste et n'envoie que l'audio au moteur.
Le site Spring Boot sert les ressources livrées dans `frontend/src/main/resources/static/nutq/`.
Le dossier `enregistreur/` contient l’enregistreur et son module audio. Les deux variantes WebAssembly de
`face_mesh/` utilisent des adaptateurs JavaScript statiques compatibles avec la politique de sécurité du site.
L’exemple ci-dessous illustre l’intégration indépendante du composant servi par l’API locale.


```html
<script src="http://localhost:8000/static/enregistreur/nutq-enregistreur.js"></script>
<div id="zone"></div>
<script>
  const rec = NutqEnregistreur.creer(document.getElementById("zone"), {
    langue: "fr", maxSecondes: 8,            // 20 pour une phrase
    filmer: accord.accord,                   // GET /patients/{p}/accord-video ; false = micro seul
    onEnregistrement: ({ audio, video }) => envoyerEssai(audio, video),
    boutonInterne: true,                     // false : la page garde son bouton et appelle rec.demarrer() / rec.arreter()
  });
  // rec.pret.then(ok => ...) : true quand la caméra et le micro sont ouverts, false s'ils sont refusés
  // rec.fermer() en quittant l'écran : libère la caméra et le micro
</script>
```

Tout se passe dans le navigateur : la bouche est trouvée automatiquement (MediaPipe, fichiers servis par
l'API, sans internet), **seule la zone de la bouche est filmée**, la vidéo est coupée sur le moment où
l'enfant parle, la voix est enregistrée brute en WAV (sans réduction de bruit). Le navigateur n'ouvre la
caméra qu'en `localhost` ou en **HTTPS**.

## Côté orthophoniste

```js
const h = { "X-Cle-Orthophoniste": cle };
const bilan = await (await fetch(`${API}/patients/lina_07/bilan`, { headers: h })).json();
// bilan.lettresDifficiles[i] : { lettre: "ch", dite: 12, fausse: 7, reussite: 42,
//                                aLaPlace: [{ lettre: "s", fois: 6 }], oubliee: 1, mots: [...], debut: 0, fin: 60 }
// bilan.fautesFrequentes[i]  : { lettre: "ch", lettreDite: "s", operation: "substitution", fois: 6, mots: [...] }
// bilan.progression[i]       : { seance: "S03 · 12/12 10:15", son: "fr:ʃ", taux: 60, essais: 5 }
const seances = await (await fetch(`${API}/patients/lina_07/seances`, { headers: h })).json();
// seances[i].essais[j].video -> <video src> : récupérer en blob (fetch avec l'en-tête) puis URL.createObjectURL
```

Accord du parent (obligatoire avant toute vidéo) :
`POST /patients/{p}/accord-video` avec `{"donnePar": "Mme B.", "accordEcrit": true}`.

## Protection des enfants

- Vidéo **seulement** avec l'accord écrit du parent (refusée sinon, `raisonVideo` explique pourquoi).
- Seule la zone de la bouche est filmée ; les points du visage ne sont pas gardés.
- Données sur le serveur uniquement (`data/enfants/`, exclu de GitHub) ; aucun envoi à un service
  extérieur ; vidéos supprimables. L'audio d'`/analyser` est analysé en mémoire puis oublié.
- En production : HTTPS, `NUTQ_CLE_ORTHOPHONISTE` défini, `NUTQ_CORS_ORIGINS` limité à l'adresse du frontend.

## Limite connue

Les seuils du moteur (`nutq/analyse.py`, `PREUVE_…`) ont été réglés sur des voix de synthèse et des voix
d'adultes : à valider avec de vraies voix d'enfants.
