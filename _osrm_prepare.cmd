@echo off
cd /d C:\qmdm
set OSM_PBF_URL=https://download.geofabrik.de/asia/kazakhstan-latest.osm.pbf
set OSRM_PROFILES=car foot
docker pull ghcr.io/project-osrm/osrm-backend:latest
echo PULL_EXIT:%errorlevel%
docker compose --profile matching-prepare run --rm osrm-prepare
echo PREPARE_EXIT:%errorlevel%
