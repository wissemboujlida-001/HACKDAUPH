"""Réglages de l'API, modifiables par variables d'environnement (voir .env.example)."""
from __future__ import annotations

import os
from pathlib import Path
from dotenv import load_dotenv

DOSSIER_BACKEND = Path(__file__).resolve().parent.parent
load_dotenv(DOSSIER_BACKEND / ".env", override=False)

# Données des enfants (séances, accords, vidéos) : sur ce serveur uniquement, jamais sur GitHub.
DOSSIER_ENFANTS = Path(os.environ.get("NUTQ_DONNEES") or DOSSIER_BACKEND / "data" / "enfants")

# Clé des routes réservées à l'orthophoniste (en-tête « X-Cle-Orthophoniste »).
# Les routes du cabinet restent indisponibles tant que cette clé est vide.
CLE_ORTHOPHONISTE = os.environ.get("NUTQ_CLE_ORTHOPHONISTE", "")

# Adresses du frontend autorisées à appeler l'API depuis le navigateur (CORS).
ORIGINES_FRONTEND = [o.strip() for o in os.environ.get(
    "NUTQ_CORS_ORIGINS",
    "http://localhost:3000,http://localhost:5173,http://localhost:4200,http://localhost:8080,"
    "http://127.0.0.1:5500,http://localhost:5500").split(",") if o.strip()]

TAILLE_MAX_AUDIO = 15 * 1024 * 1024      # 15 Mo
TAILLE_MAX_VIDEO = 30 * 1024 * 1024      # 30 Mo
LANGUES = ("fr", "ar")

# Clé partagée entre Spring Boot et ce moteur (en-tête « X-Cle-Serveur »). Si elle est définie, seules les
# requêtes qui la portent sont acceptées : les offres payantes ne peuvent pas être contournées depuis le navigateur.
CLE_SERVEUR = os.environ.get("NUTQ_CLE_SERVEUR", "")

# Offres : « gratuite » = exercices, niveaux, fautes affichées, nouvel essai ;
#          « payante » = en plus, vidéo YouTube de correction, vidéo de la bouche, suivi par un orthophoniste.
OFFRES = {"gratuite": "gratuite", "payante": "payante", "premium": "payante"}
