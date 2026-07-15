@echo off
REM Download Gradle Wrapper
setlocal
set GRADLE_VERSION=8.5
set WRAPPER_URL=https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip
set WRAPPER_ZIP=gradle-%GRADLE_VERSION%-bin.zip
set WRAPPER_DIR=gradle-%GRADLE_VERSION%

REM Download Gradle
powershell -Command "Invoke-WebRequest -Uri %WRAPPER_URL% -OutFile %WRAPPER_ZIP%"

REM Extract
powershell -Command "Expand-Archive -Path %WRAPPER_ZIP% -DestinationPath ."

REM Copy wrapper files
copy %WRAPPER_DIR%\bin\gradle.bat gradlew.bat
copy %WRAPPER_DIR%\bin\gradle gradlew
xcopy %WRAPPER_DIR%\lib .\gradle\lib\ /E /I /Y

REM Clean up
del %WRAPPER_ZIP%
rmdir /S /Q %WRAPPER_DIR%

echo Gradle wrapper setup complete.
