-- Точность/скорость/курс фикса в точках геолокации (Этап C).
--
-- Зачем. До этой миграции точка состояла только из координаты и времени, поэтому
-- «разброс» GPS приходилось угадывать по скорости (устройство «стоит», а линия
-- зигзагует), а привязка к дорогам искала дорогу в фиксированном радиусе. Точность
-- фикса (accuracy) — часть измерения: она прямо говорит, насколько точке можно
-- доверять, и служит радиусом поиска дороги для движка map matching.
--
-- Совместимость. Колонки nullable: у уже сохранённых точек и у старых APK их нет
-- (устройства обновляются не одновременно с сервером), и это нормально —
-- отсутствие метаданных не делает измерение недействительным.

ALTER TABLE device_locations ADD COLUMN IF NOT EXISTS accuracy DOUBLE PRECISION;
ALTER TABLE device_locations ADD COLUMN IF NOT EXISTS speed DOUBLE PRECISION;
ALTER TABLE device_locations ADD COLUMN IF NOT EXISTS bearing DOUBLE PRECISION;

COMMENT ON COLUMN device_locations.accuracy IS
    'Радиус неточности фикса, метры (недоверенный ввод: санитизируется в LocationService)';
COMMENT ON COLUMN device_locations.speed IS
    'Скорость по данным провайдера, м/с (для контроля «телепортов» на клиенте/сервере)';
COMMENT ON COLUMN device_locations.bearing IS
    'Курс, градусы 0..360 (уточняет направление трека там, где движок не привязал линию)';
