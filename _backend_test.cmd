@echo off
cd /d C:\qmdm\backend
call gradlew.bat test bootJar --console=plain
echo GRADLE_EXIT:%errorlevel%
