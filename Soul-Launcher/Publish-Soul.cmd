@echo off
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0"
if errorlevel 1 exit /b 1
set "DEST=https://sul404@github.com/sul404/Soul-Launcher.git"
set "ACTIONS=https://github.com/sul404/Soul-Launcher/actions"
set "STAGE=%TEMP%\SoulLauncher-%RANDOM%-%RANDOM%-%RANDOM%"
echo Soul Launcher - publish project and start Android APK build.
echo Destination: https://github.com/sul404/Soul-Launcher (PUBLIC)
echo Only the 39 named project files are staged. No APK or signing key is included.
echo Please use a fresh extraction. Choose sul404 in the GitHub sign-in window.
where git.exe >nul 2>nul
if errorlevel 1 goto noGit
if not exist ".github\workflows\android.yml" goto notExtracted
if not exist "gradle\wrapper\gradle-wrapper.jar" goto notExtracted
if exist "%STAGE%" goto fail
mkdir "%STAGE%" || goto fail
git ls-remote --heads --tags "%DEST%" > "%STAGE%\remote.txt"
if errorlevel 1 goto fail
for %%I in ("%STAGE%\remote.txt") do if %%~zI GTR 0 goto occupied
choice /C YN /N /M "Publish this source to sul404/Soul-Launcher and start the build? [Y/N] "
if errorlevel 2 goto cancelled
if not errorlevel 1 goto cancelled
git init --quiet --initial-branch=main "%STAGE%"
if errorlevel 1 goto fail
set "GIT_DIR=%STAGE%\.git"
set "GIT_WORK_TREE=%CD%"
set "GIT_INDEX_FILE=%STAGE%\.git\index"
git -c core.autocrlf=false add -f -- ".github/workflows/android.yml" ".gitignore" "Build-on-Windows.cmd" "README.md" "app/build.gradle" "app/src/main/AndroidManifest.xml" "app/src/main/assets/licenses/Lucide.txt" "app/src/main/java/soul/home/Home.java" "app/src/main/java/soul/home/Layout.java" "app/src/main/java/soul/home/Panels.java" "app/src/main/res/drawable/ic_arrow_down.xml" "app/src/main/res/drawable/ic_arrow_left.xml" "app/src/main/res/drawable/ic_arrow_right.xml" "app/src/main/res/drawable/ic_arrow_up.xml" "app/src/main/res/drawable/ic_check.xml" "app/src/main/res/drawable/ic_clock.xml" "app/src/main/res/drawable/ic_hand.xml" "app/src/main/res/drawable/ic_home_line.xml" "app/src/main/res/drawable/ic_menu.xml" "app/src/main/res/drawable/ic_palette.xml" "app/src/main/res/drawable/ic_search.xml" "app/src/main/res/drawable/ic_settings.xml" "app/src/main/res/drawable/ic_shapes.xml" "app/src/main/res/drawable/ic_swap.xml" "app/src/main/res/drawable/ic_undo_2.xml" "app/src/main/res/drawable/soul_mark.xml" "app/src/main/res/values-ar/strings.xml" "app/src/main/res/values/strings.xml" "app/src/main/res/xml/panels.xml" "app/src/test/java/soul/home/LayoutTest.java" "build.gradle" "build_local.py" "gradle.properties" "gradle/LICENSE" "gradle/wrapper/gradle-wrapper.jar" "gradle/wrapper/gradle-wrapper.properties" "gradlew" "gradlew.bat" "settings.gradle"
if errorlevel 1 goto fail
git update-index --chmod=+x -- gradlew
if errorlevel 1 goto fail
git -c user.name="Soul Launcher" -c user.email="noreply@localhost" commit --quiet -m "Build Soul Launcher 0.2.0 with home grid, widgets and gestures"
if errorlevel 1 goto fail
git -c credential.useHttpPath=true push "%DEST%" HEAD:refs/heads/main
if errorlevel 1 goto fail
echo Published. Check the Android APK job and download its Soul-Launcher artifact.
echo %ACTIONS%
start "" "%ACTIONS%"
goto end
:noGit
echo Git for Windows is required. Install it from https://git-scm.com/download/win and try again.
goto end
:notExtracted
echo Extract the complete ZIP first. Run this file inside the extracted Soul-Launcher directory.
goto end
:occupied
echo Stopped. GitHub already has a branch or tag. No existing work was changed.
goto end
:cancelled
echo Cancelled.
goto end
:fail
echo Could not confirm a successful push. Read the Git message above and check the repository.
echo No force push is used. Never paste credentials into chat.
:end
popd
pause
endlocal
