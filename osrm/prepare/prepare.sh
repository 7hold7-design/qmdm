#!/bin/sh
#
# Подготовка датасетов OSRM для привязки трека к дорогам (map matching).
#
# Запуск (из корня репозитория):
#   docker compose --profile matching-prepare run --rm osrm-prepare
#
# Идемпотентность: если датасет профиля уже собран (есть .osrm.mldgr), шаг
# пропускается. Чтобы пересобрать (например, «город → страна»), удалите каталог
# ./osrm/data/<профиль> и повторите запуск.
#
# ВАЖНО (почему город, а не страна по умолчанию): датасет OSRM — это файлы
# в единицы-десятки ГБ и заметная нагрузка на CPU при сборке. Городской экстракт
# собирается минуты и работает на слабом железе; расширение до страны — это лишь
# замена входного .pbf и повторный прогон (код и API не меняются).
#
# Файл .pbf кладётся в ./osrm/data/region.osm.pbf (или задаётся OSM_PBF_URL).
# Пример получения городского экстракта (bbox Алматы) через osmium:
#   osmium extract --bbox 76.75,43.10,77.15,43.40 kazakhstan-latest.osm.pbf \
#     -o region.osm.pbf --overwrite

set -eu

DATA_DIR=/data
PROFILES="${OSRM_PROFILES:-car foot}"
OSM_FILE="${OSRM_OSM_FILE:-region.osm.pbf}"
BASE_NAME="${OSM_FILE%.osm.pbf}"
SOURCE_PBF="${DATA_DIR}/${OSM_FILE}"

if [ ! -f "${SOURCE_PBF}" ]; then
  if [ -z "${OSM_PBF_URL:-}" ]; then
    echo "ОШИБКА: не найден ${SOURCE_PBF}, и OSM_PBF_URL не задан." >&2
    echo "  Положите экстракт в ./osrm/data/${OSM_FILE} или задайте OSM_PBF_URL." >&2
    exit 1
  fi
  # В образе osrm-backend нет ни curl, ни wget (проверено на
  # ghcr.io/project-osrm/osrm-backend): качать нужно на хосте, иначе шаг невозможен.
  # Сообщаем об этом прямо, а не «command not found» в середине сборки.
  if command -v curl >/dev/null 2>&1; then
    echo "Скачивание ${OSM_PBF_URL} …"
    curl -fL --retry 3 -o "${SOURCE_PBF}.part" "${OSM_PBF_URL}"
  elif command -v wget >/dev/null 2>&1; then
    echo "Скачивание ${OSM_PBF_URL} (wget) …"
    wget -O "${SOURCE_PBF}.part" "${OSM_PBF_URL}"
  else
    echo "ОШИБКА: в контейнере нет curl/wget — скачать экстракт нельзя." >&2
    echo "  Скачайте файл на хост и положите его в ./osrm/data/${OSM_FILE}, затем" >&2
    echo "  повторите запуск без OSM_PBF_URL:" >&2
    echo "    PowerShell: curl.exe -L --fail -o osrm\\data\\${OSM_FILE} ${OSM_PBF_URL}" >&2
    exit 1
  fi
  mv "${SOURCE_PBF}.part" "${SOURCE_PBF}"
fi

for profile in ${PROFILES}; do
  case "${profile}" in
    car) lua=/opt/car.lua ;;
    foot) lua=/opt/foot.lua ;;
    bicycle) lua=/opt/bicycle.lua ;;
    *)
      echo "ОШИБКА: неизвестный профиль '${profile}' (допустимо: car, foot, bicycle)." >&2
      exit 1
      ;;
  esac

  work_dir="${DATA_DIR}/${profile}"
  mkdir -p "${work_dir}"

  if [ -f "${work_dir}/${BASE_NAME}.osrm.mldgr" ]; then
    echo "Профиль ${profile}: датасет уже собран — пропускаю."
    continue
  fi

  # osrm-extract пишет результат рядом с входным файлом, поэтому каждый профиль
  # получает свой каталог. Копируем .pbf (а не делаем жёсткую ссылку): при работе
  # на Windows bind-mount (Docker Desktop, virtiofs) hardlink может не поддерживаться,
  # а символическая ссылка — не разрешаться внутри контейнера. Копия удаляется после
  # обработки, поэтому лишнего места не остаётся.
  if [ ! -f "${work_dir}/${OSM_FILE}" ]; then
    cp -f "${SOURCE_PBF}" "${work_dir}/${OSM_FILE}"
  fi

  echo "Профиль ${profile}: extract (${lua}) …"
  osrm-extract -p "${lua}" "${work_dir}/${OSM_FILE}"

  echo "Профиль ${profile}: partition …"
  osrm-partition "${work_dir}/${BASE_NAME}.osrm"

  echo "Профиль ${profile}: customize …"
  osrm-customize "${work_dir}/${BASE_NAME}.osrm"

  # Копия .pbf больше не нужна: датасет уже собран (экономит ~размер экстракта на профиль).
  rm -f "${work_dir}/${OSM_FILE}"

  echo "Профиль ${profile}: готово (${work_dir}/${BASE_NAME}.osrm)."
done

echo "Все профили готовы. Запуск: docker compose --profile matching up -d osrm-car osrm-foot"
