@echo off
cd /d C:\qmdm
docker compose up -d --build backend
echo BACKEND_EXIT:%errorlevel%
docker compose logs --tail=40 backend
echo LOGS_DONE
