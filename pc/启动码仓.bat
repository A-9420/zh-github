@echo off
setlocal enabledelayedexpansion
chcp 437 >nul
set "DIR=%~dp0"
set "HTML="
for %%F in ("%DIR%*.html") do if not defined HTML set "HTML=%%~fF"
if not defined HTML (
  echo [Macang] No .html found next to this launcher.
  echo Put this .bat in the same folder as the Macang html file.
  pause
  exit /b 1
)
set "URL=file:///!HTML:\=/!"
set "PROF=%LOCALAPPDATA%\MacangDesktop"
if not exist "%PROF%" mkdir "%PROF%" >nul 2>nul
for %%B in (
  "%ProgramFiles%\Microsoft\Edge\Application\msedge.exe"
  "%ProgramFiles(x86)%\Microsoft\Edge\Application\msedge.exe"
  "%LOCALAPPDATA%\Microsoft\Edge\Application\msedge.exe"
  "%ProgramFiles%\Google\Chrome\Application\chrome.exe"
  "%ProgramFiles(x86)%\Google\Chrome\Application\chrome.exe"
  "%LOCALAPPDATA%\Google\Chrome\Application\chrome.exe"
) do (
  if exist %%B (
    start "" %%B --app="!URL!" --window-size=1280,900 --user-data-dir="%PROF%"
    exit /b 0
  )
)
rem Fallback: default browser
start "" "!HTML!"
exit /b 0
