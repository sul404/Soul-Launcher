@echo off
setlocal
pushd "%~dp0"
where py >nul 2>&1
if errorlevel 1 (
  python build_local.py %*
) else (
  py -3 build_local.py %*
)
if errorlevel 1 echo Build failed. Check Android Studio, SDK 35, Build Tools 35 and Python 3.
popd
pause
