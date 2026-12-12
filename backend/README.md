# Backend Nutq (Python)

Le moteur d'analyse de la prononciation et l'**API REST** qu'appelle le serveur Spring Boot du frontend
(il garde les comptes et les séances ; le moteur Python analyse et oublie).
Contrat complet des routes : **[API.md](API.md)** · documentation interactive : `http://localhost:8000/docs`.

## Organisation

```
backend/
├── api/                    API REST (FastAPI) : ce que le frontend appelle
│   ├── main.py             l'application : routes, CORS, fichiers de l'enregistreur
│   ├── config.py           réglages (variables d'environnement)
│   ├── securite.py         clé de l'orthophoniste, pseudonymes et noms de fichiers sûrs
│   ├── modeles.py          schémas JSON échangés avec le frontend
│   ├── moteur.py           audio + mots attendus -> résultat détaillé (utilisé par les routes)
│   └── routes/
│       ├── analyse.py      /sante, /analyser
│       ├── exercices.py    /lexique, /voix, /videos-youtube/suggestion
│       ├── orthophonie.py  /propositions, /bilan : sans mémoire, pour le Spring Boot du frontend
│       └── suivi.py        /patients/... : mode autonome (séances, essais, accord vidéo, vidéos)
├── nutq/                   le moteur (indépendant du web)
│   ├── recognizer.py       sons reconnus par wav2vec2 (français / arabe)
│   ├── align.py, analyse.py   comparaison aux sons attendus, classement des fautes
│   ├── preuve.py           réécoute de l'enregistrement pour confirmer une faute
│   ├── phonetics.py, lettres.py, lexique.py, bkt.py, crosscheck.py, bruit.py, audio_io.py
│   ├── suivi.py            séances, essais, bilan des lettres
│   ├── camera.py           accord du parent et vidéos de la bouche
│   ├── youtube.py          vidéo YouTube pour chaque erreur
│   └── voix.py             voix modèle (arabe tunisien, français enfant)
├── static/enregistreur/    enregistreur de la bouche pour le frontend (+ page d'exemple)
├── data/                   lexiques FR/AR et choix de vidéos ; data/enfants/ (données) hors GitHub
├── tests/                  python -m pytest
├── app.py                  interface Streamlit de démonstration (autonome)
├── requirements.txt, installer.bat, lancer_api.bat, lancer.bat, .env.example
└── API.md
```

## Installer et lancer (Windows)

1. `installer.bat` : crée `.venv` (Python 3.12) et installe les bibliothèques (torch : quelques minutes).
2. `lancer_api.bat` : l'API sur `http://localhost:8000` (le frontend l'appelle).
3. Facultatif : `lancer.bat` : l'interface Streamlit de démonstration sur `http://localhost:8501`.

Les modèles de reconnaissance (≈ 1 Go chacun) se téléchargent au premier essai. La voix modèle a besoin
d'internet la première fois pour chaque mot (ensuite en cache).

Linux / macOS : `python3.12 -m venv .venv && .venv/bin/pip install -r requirements.txt`
puis `.venv/bin/python -m uvicorn api.main:app --port 8000`.

## Tests

```powershell
cd backend
.venv\Scripts\python.exe -m pytest tests -q
```

Les tests de l'API remplacent le modèle de reconnaissance par un faux : ils ne téléchargent rien.

## Données des enfants

Tout ce qui concerne un enfant (séances, accord du parent, vidéos de la bouche) est dans
`data/enfants/<pseudonyme>_suivi/`, sur ce serveur uniquement, et exclu de GitHub par `.gitignore`.
