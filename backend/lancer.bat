@echo off
cd /d "%~dp0"
echo Lancement de Nutq... le navigateur va s'ouvrir dans quelques secondes.
echo (le detail s'ecrit dans lancer_log.txt)
start "" cmd /c "timeout /t 10 >nul & start http://localhost:8501"
.venv\Scripts\python.exe -m streamlit run app.py --server.headless true --server.port 8501 > lancer_log.txt 2>&1
echo.
echo L'application s'est arretee. Voir lancer_log.txt
type lancer_log.txt
pause
