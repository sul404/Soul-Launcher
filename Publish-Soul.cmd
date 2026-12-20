@echo off
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || exit /b 1
set "DEST=https://github.com/sul404/Soul-Launcher.git"
set "BASE=b9b237149b8fa799fb4f7e1972257e4dffc3fe75"
set "STAGE=%TEMP%\SoulLauncher-%RANDOM%-%RANDOM%-%RANDOM%"
set "rc=1"
where git.exe >nul 2>nul || goto fail
if not exist "gradle\wrapper\gradle-wrapper.jar" goto fail
if not exist ".github\workflows\android.yml" goto fail
if exist "%STAGE%" goto fail
echo This helper is optional. Use Build-on-Windows.cmd for a local APK.
echo Destination is the PUBLIC repository sul404/Soul-Launcher on GitHub.
echo Use a fresh extraction. Only the listed project files will be staged.
choice /C YN /N /M "Check main and prepare the changes for review? [Y/N] "
if errorlevel 2 goto end
if not errorlevel 1 goto end
git clone --no-checkout --single-branch --branch main "%DEST%" "%STAGE%" || goto fail
set "GIT_DIR=%STAGE%\.git"
set "GIT_WORK_TREE=%CD%"
git rev-parse HEAD > "%STAGE%\revision.txt" || goto fail
set /p CURRENT=<"%STAGE%\revision.txt"
if not "%CURRENT%"=="%BASE%" goto changed
git read-tree HEAD || goto fail
git -c core.autocrlf=false add -f -- ".github/workflows/android.yml" ".gitignore" "Build-on-Windows.cmd" "Publish-Soul.cmd" "README.md" "Verify-on-Windows.cmd" "app/build.gradle" "app/src/androidTest/java/soul/home/HomeSmoke.java" || goto fail
git -c core.autocrlf=false add -f -- "app/src/main/AndroidManifest.xml" "app/src/main/assets/licenses/Lucide.txt" "app/src/main/java/soul/home/AppCatalog.java" "app/src/main/java/soul/home/AppEntry.java" "app/src/main/java/soul/home/AppPicker.java" "app/src/main/java/soul/home/Artwork.java" "app/src/main/java/soul/home/Board.java" "app/src/main/java/soul/home/BoardInput.java" || goto fail
git -c core.autocrlf=false add -f -- "app/src/main/java/soul/home/CellIndex.java" "app/src/main/java/soul/home/DragEdit.java" "app/src/main/java/soul/home/GridMetrics.java" "app/src/main/java/soul/home/Home.java" "app/src/main/java/soul/home/HomeUi.java" "app/src/main/java/soul/home/Layout.java" "app/src/main/java/soul/home/Panels.java" "app/src/main/java/soul/home/RemovalGuard.java" || goto fail
git -c core.autocrlf=false add -f -- "app/src/main/java/soul/home/SettingsUi.java" "app/src/main/java/soul/home/TileActions.java" "app/src/main/java/soul/home/TileRenderer.java" "app/src/main/java/soul/home/WidgetController.java" "app/src/main/java/soul/home/WidgetHost.java" "app/src/main/java/soul/home/WorkspaceCodec.java" "app/src/main/java/soul/home/WorkspaceStore.java" "app/src/main/res/drawable/ic_arrow_down.xml" || goto fail
git -c core.autocrlf=false add -f -- "app/src/main/res/drawable/ic_arrow_left.xml" "app/src/main/res/drawable/ic_arrow_right.xml" "app/src/main/res/drawable/ic_arrow_up.xml" "app/src/main/res/drawable/ic_check.xml" "app/src/main/res/drawable/ic_clock.xml" "app/src/main/res/drawable/ic_hand.xml" "app/src/main/res/drawable/ic_home_line.xml" "app/src/main/res/drawable/ic_menu.xml" || goto fail
git -c core.autocrlf=false add -f -- "app/src/main/res/drawable/ic_palette.xml" "app/src/main/res/drawable/ic_search.xml" "app/src/main/res/drawable/ic_settings.xml" "app/src/main/res/drawable/ic_shapes.xml" "app/src/main/res/drawable/ic_swap.xml" "app/src/main/res/drawable/ic_undo_2.xml" "app/src/main/res/drawable/soul_mark.xml" "app/src/main/res/values-ar/strings.xml" || goto fail
git -c core.autocrlf=false add -f -- "app/src/main/res/values/strings.xml" "app/src/main/res/xml/panels.xml" "app/src/test/java/soul/home/CellIndexTest.java" "app/src/test/java/soul/home/DragEditTest.java" "app/src/test/java/soul/home/HomeGridTest.java" "app/src/test/java/soul/home/LayoutTest.java" "app/src/test/java/soul/home/WorkspaceTest.java" "build.gradle" || goto fail
git -c core.autocrlf=false add -f -- "build_local.py" "gradle.properties" "gradle/LICENSE" "gradle/wrapper/gradle-wrapper.jar" "gradle/wrapper/gradle-wrapper.properties" "gradlew" "gradlew.bat" "settings.gradle" || goto fail
git update-index --chmod=+x -- gradlew || goto fail
git diff --cached --stat || goto fail
echo Review the changes above. This will publish to main and start Android APK.
choice /C YN /N /M "Publish the listed changes publicly? [Y/N] "
if errorlevel 2 goto end
if not errorlevel 1 goto end
git -c user.name="Soul Launcher" -c user.email="noreply@localhost" commit -m "Restructure Soul Launcher 0.4.0 and improve workspace recovery" || goto fail
git -c credential.useHttpPath=true push origin HEAD:refs/heads/main || goto fail
set "rc=0"
echo Check https://github.com/sul404/Soul-Launcher/actions
goto end
:changed
echo The remote project has changed. No push was made. Merge the changes using Git.
goto end
:fail
echo The operation did not finish. Check Git for Windows, the extraction and GitHub permissions.
:end
popd
pause
exit /b %rc%
