# HACKDAUPH — Nutq (نُطق), Hackathon Dauphine 2026 « AI for Inclusion »

Coach de prononciation pour les enfants qui ont du mal à dire certains sons, en **français** et en
**arabe**, avec l'**orthophoniste dans la boucle** : l'enfant s'entraîne (voix modèle, analyse de sa
prononciation lettre par lettre, conseil, vidéo de correction), l'orthophoniste suit ses progrès, les
lettres difficiles et revoit le mouvement de sa bouche (avec l'accord du parent). Pas de diagnostic.

## Organisation du dépôt

| Dossier | Contenu |
|---|---|
| [`backend/`](backend/) | moteur Python + **API REST** (FastAPI) — voir [backend/README.md](backend/README.md) |
| [`backend/API.md`](backend/API.md) | **contrat de l'API pour le frontend** (routes, JSON, exemples) |
| [`frontend/`](frontend/) | pages Thymeleaf et fichiers statiques du serveur **Spring Boot** (enfant, parents, orthophoniste) |
| [`docs/`](docs/) | notes de l'équipe, description de l'interface Streamlit |

## Démarrage rapide

```powershell
cd backend
installer.bat        # une seule fois
lancer_api.bat       # API sur http://localhost:8000  (docs : /docs, exemple : /static/enregistreur/)
```

Le serveur Spring Boot appelle le moteur Python (voir `backend/API.md`) :
`/api/analyser-audio` → `POST /analyser`, `/orthophoniste/propositions` → `GET /propositions`,
bilan des lettres → `POST /bilan`. Pour filmer la bouche, les pages incluent
`<script src="http://localhost:8000/static/enregistreur/nutq-enregistreur.js"></script>`.

## Protection des enfants

Pseudonymes uniquement · vidéo de la **seule zone de la bouche**, et seulement avec l'**accord écrit du
parent** · données sur le serveur, jamais sur GitHub ni chez un service extérieur · suppression possible ·
cadre : CDPH (art. 5, 9, 22), WCAG, UNDIS 2.0.
