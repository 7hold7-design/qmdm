@echo off
cd /d C:\qmdm
curl.exe -L --fail --retry 3 -o C:\qmdm\osrm\data\region.osm.pbf https://download.geofabrik.de/asia/kazakhstan-latest.osm.pbf
echo DOWNLOAD_EXIT:%errorlevel%
