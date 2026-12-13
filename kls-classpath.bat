@echo off
setlocal
cd /d "%~dp0" || exit /b 1
if not exist ".gradle" mkdir ".gradle"
rem fwcd reads only a UTF-8 classpath on stdout. Keep Gradle messages separate.
call gradlew.bat -q --console=plain --no-configuration-cache -I ".vscode\kls.init.gradle" :app:exportKlsClasspath >".gradle\kls-gradle.log" 2>&1
if errorlevel 1 (
    echo Could not refresh the Kotlin classpath. See .gradle\kls-gradle.log. 1>&2
    if not exist ".gradle\kls-classpath.txt" exit /b 1
)
type ".gradle\kls-classpath.txt"
