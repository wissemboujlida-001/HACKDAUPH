@echo off
chcp 65001 >nul
cd /d "%~dp0"
if not "%~1"=="__log" (
  echo Installation de Nutq en cours... ne fermez pas cette fenetre.
  echo Le detail s'ecrit dans installer_log.txt
  call "%~f0" __log > installer_log.txt 2>&1
  type installer_log.txt
  echo.
  pause
  exit /b
)
echo === Installation de Nutq ===

call :trouver_python
if not defined PY (
  echo [1/4] Python 3.12 absent : installation via winget...
  winget install -e --id Python.Python.3.12 --scope user --accept-package-agreements --accept-source-agreements
  call :trouver_python
)
if not defined PY (
  echo Python 3.12 introuvable apres installation. Relancez installer.bat.
  exit /b 1
)
echo [1/4] Python utilise : %PY%

echo [2/4] Creation de l'environnement .venv (Python 3.12)...
if not exist .venv\Scripts\python.exe "%PY%" -m venv .venv

echo [3/4] Installation des bibliotheques (torch est gros, quelques minutes)...
.venv\Scripts\python.exe -m pip install --upgrade pip
.venv\Scripts\python.exe -m pip install -r requirements.txt
if errorlevel 1 (
  echo ERREUR pendant l'installation des bibliotheques.
  exit /b 1
)

echo [4/4] Verification du moteur...
.venv\Scripts\python.exe tests\test_moteur.py
echo.
echo === Termine. API pour le frontend : lancer_api.bat   -   demo Streamlit : lancer.bat ===
exit /b 0

:trouver_python
set "PY="
if exist "%LOCALAPPDATA%\Programs\Python\Python312\python.exe" set "PY=%LOCALAPPDATA%\Programs\Python\Python312\python.exe"
if not defined PY if exist "%ProgramFiles%\Python312\python.exe" set "PY=%ProgramFiles%\Python312\python.exe"
if not defined PY (
  for /f "delims=" %%i in ('py -3.12 -c "import sys;print(sys.executable)" 2^>nul') do set "PY=%%i"
)
exit /b 0
