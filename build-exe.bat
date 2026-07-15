@echo off
REM Update the path below if your launch4j.exe is in a different location
set LAUNCH4J_PATH="C:\Program Files (x86)\Launch4j\launch4j.exe"

%LAUNCH4J_PATH% "E:\eclipse directory\shareapp\launch4j-unified.xml"
echo Unified EXE build complete. Check the target folder.
pause
