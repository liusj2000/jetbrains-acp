@echo off
setlocal EnableExtensions DisableDelayedExpansion
rem No Gradle, Kotlin, npm or network downloads. Run from a JDK 11/17 command prompt.
if "%~2"=="" goto usage
if "%JAVA_HOME%"=="" goto usage
if not exist "%JAVA_HOME%\bin\javac.exe" goto usage
set "IDE=%~f2"
if not exist "%IDE%\build.txt" goto usage
if "%~1"=="11" (
  set "BASE=213"
  set "VER=2021.3"
) else if "%~1"=="17" (
  set "BASE=233"
  set "VER=2023.3"
) else goto usage
findstr /L /C:"-%BASE%." "%IDE%\build.txt" >nul || goto usage
set "OC=%~3"
pushd "%~dp0" || exit /b 1
set "OUT=build\local-%~1-%RANDOM%-%RANDOM%"
if exist "%OUT%" goto failed
mkdir "%OUT%\classes\META-INF" "%OUT%\tests" "%OUT%\stage\AgentPort\lib" || goto failed
set "J=%JAVA_HOME%\bin"
set "FLAGS=--release %~1 -encoding UTF-8 -proc:none"
"%J%\javac.exe" %FLAGS% -cp "%IDE%\lib\*" -d "%OUT%\classes" src\legacy\java\com\agentport\jetbrains\*.java || goto failed
set "CP=%OUT%\classes;%OUT%\tests;%IDE%\lib\*"
"%J%\javac.exe" %FLAGS% -cp "%CP%" -d "%OUT%\tests" src\legacyTest\java\com\agentport\jetbrains\*.java || goto failed
"%J%\java.exe" -Dfile.encoding=UTF-8 -cp "%CP%" com.agentport.jetbrains.ProtocolCheck || goto failed
powershell.exe -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; $xml=[IO.File]::ReadAllText('src\main\resources\META-INF\plugin.xml'); [IO.File]::WriteAllText($env:OUT+'\classes\META-INF\plugin.xml',$xml.Replace('@BUILD@',$env:BASE))" || goto failed
mkdir "%OUT%\classes\icons" || goto failed
copy /y "src\main\resources\icons\agentport.svg" "%OUT%\classes\icons\" >nul || goto failed
"%J%\jar.exe" cf "%OUT%\stage\AgentPort\lib\AgentPort.jar" -C "%OUT%\classes" . || goto failed
set "ZIP=build\AgentPort-IDEA-%VER%-jdk%~1-0.4.3-legacy.1.zip"
"%J%\jar.exe" cfM "%ZIP%" -C "%OUT%\stage" AgentPort || goto failed
echo Built %CD%\%ZIP%
if defined OC "%J%\java.exe" -Dfile.encoding=UTF-8 -cp "%CP%" com.agentport.jetbrains.OpenCodeProbe "%OC%"
if errorlevel 1 goto failed
popd
exit /b 0
:failed
echo Build or ACP check failed. See the first error above.
popd
exit /b 1
:usage
echo Set JAVA_HOME to a JDK. Use build-local.cmd 11 "IDEA 2021.3 folder" ["OpenCode.exe path"]
echo                          or build-local.cmd 17 "IDEA 2023.3 folder" ["OpenCode.exe path"]
exit /b 2
