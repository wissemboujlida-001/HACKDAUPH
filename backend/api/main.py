"""Application FastAPI de Nutq : assemble les routes, autorise le frontend (CORS) et sert
l'enregistreur de la bouche (fichiers JavaScript à inclure dans le frontend)."""
from __future__ import annotations

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles

from . import config
from .routes import analyse, exercices, orthophonie, suivi

app = FastAPI(
    title="Nutq — API",
    version="1.0",
    description="Coach de prononciation (français / arabe) pour enfants, avec l'orthophoniste dans la boucle. "
                "Routes « orthophoniste » : en-tête X-Cle-Orthophoniste si NUTQ_CLE_ORTHOPHONISTE est défini.",
)
app.add_middleware(CORSMiddleware, allow_origins=config.ORIGINES_FRONTEND, allow_credentials=False,
                   allow_methods=["GET", "POST", "PUT", "DELETE"], allow_headers=["*"])

app.include_router(analyse.routeur)
app.include_router(exercices.routeur)
app.include_router(orthophonie.routeur)
app.include_router(suivi.routeur)

# Enregistreur de la bouche pour le frontend, et les fichiers du modèle de visage qu'il charge
app.mount("/static/face_mesh", StaticFiles(directory=config.DOSSIER_BACKEND / "nutq" / "composants" / "camera_bouche"),
          name="face_mesh")
app.mount("/static/enregistreur", StaticFiles(directory=config.DOSSIER_BACKEND / "static" / "enregistreur", html=True),
          name="enregistreur")
