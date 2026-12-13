@echo off
cd /d "%~dp0"
.venv\Scripts\python.exe -m api.initialiser_cles || exit /b 1
echo Lancement de l'API Nutq sur http://localhost:8000  (documentation : http://localhost:8000/docs)
echo Exemple d'integration frontend : http://localhost:8000/static/enregistreur/
echo (fermer cette fenetre arrete l'API)
.venv\Scripts\python.exe -m uvicorn api.main:app --host 127.0.0.1 --port 8000
pause
