@echo off
chcp 65001 >nul
title Baguette — serveur
cd /d "%~dp0"

set "PY=C:\Users\franc\AI-Loop\runtime\python\python.exe"
if exist "%PY%" goto lancer
where py >nul 2>nul
if %errorlevel%==0 (
    set "PY=py -3"
    goto lancer
)
set "PY=python"

:lancer
echo.
echo   Baguette — serveur de souris
echo   ----------------------------------------
%PY% "%~dp0BaguetteServeur.py"
echo.
echo   Le serveur est arrete. Appuyez sur une touche pour fermer.
pause >nul
