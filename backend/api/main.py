"""Application FastAPI de Nutq : assemble les routes, autorise le frontend (CORS) et sert
l'enregistreur de la bouche (fichiers JavaScript à inclure dans le frontend)."""
from __future__ import annotations

import hmac

from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from fastapi.staticfiles import StaticFiles

from . import config
from .routes import analyse, exercices, orthophonie, suivi

app = FastAPI(
    title="Nutq — API",
    version="1.0",
    description="Coach de prononciation (français / arabe) pour enfants, avec l'orthophoniste dans la boucle. "
                "Les routes métier sont réservées au serveur Nutq. Les routes de suivi du cabinet exigent aussi sa clé.",
)
app.add_middleware(CORSMiddleware, allow_origins=config.ORIGINES_FRONTEND, allow_credentials=False,
                   allow_methods=["GET", "POST", "PUT", "DELETE"], allow_headers=["*"])

LIBRES = {"/sante", "/docs", "/docs/oauth2-redirect", "/openapi.json"}


@app.middleware("http")
async def cle_serveur(requete: Request, suite):
    """Authentifie les appels du serveur avant de lire des données de patients."""
    chemin = requete.url.path
    if requete.method != "OPTIONS" and chemin not in LIBRES and not chemin.startswith("/static/"):
        if not config.CLE_SERVEUR:
            return JSONResponse({"detail": "Clé serveur à configurer."}, status_code=503)
        if not hmac.compare_digest(requete.headers.get("x-cle-serveur", "").encode(), config.CLE_SERVEUR.encode()):
            return JSONResponse({"detail": "Clé serveur incorrecte ou absente."}, status_code=401)
    return await suite(requete)


app.include_router(analyse.routeur)
app.include_router(exercices.routeur)
app.include_router(orthophonie.routeur)
app.include_router(suivi.routeur)

# Enregistreur de la bouche pour le frontend, et les fichiers du modèle de visage qu'il charge
app.mount("/static/face_mesh", StaticFiles(directory=config.DOSSIER_BACKEND / "nutq" / "composants" / "camera_bouche"),
          name="face_mesh")
app.mount("/static/enregistreur", StaticFiles(directory=config.DOSSIER_BACKEND / "static" / "enregistreur", html=True),
          name="enregistreur")
