@echo off
rem Starts the local backend and, for a USB phone, forwards the phone's port 8787 to this computer.
rem Run this again after you unplug/replug the phone. Keep the window open while using the app.
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"

"%ADB%" reverse tcp:8787 tcp:8787
if errorlevel 1 echo WARNING: adb reverse failed. Connect the phone with USB debugging on, then run this again.

cd /d "%~dp0backend"
call npm start
pause
