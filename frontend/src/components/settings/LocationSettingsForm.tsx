import { useState } from 'react';
import { Save, Loader2, Gauge, Target, Timer, Ruler, Activity, Satellite } from 'lucide-react';
import type { LocationSettings } from '../../types';
import { FIELD_CLS, LABEL_CLS, HINT_CLS } from '../geofence/formStyles';

/**
 * Хост SUPL: IPv4 или hostname (недоверенный ввод — проверяем до отправки).
 * §2 `04-security-mdm.md`: значение с панели не считается доверенным.
 */
function isHostLike(host: string): boolean {
  const value = host.trim();
  if (value.length === 0 || value.length > 253) return false;
  return /^[A-Za-z0-9]([A-Za-z0-9-]{0,62})?(\.[A-Za-z0-9]([A-Za-z0-9-]{0,62})?)*$/.test(value);
}

/**
 * Форма настроек геолокации/трека.
 *
 * <p>Два несекретных параметра: порог серверного «скоростного» фильтра трека (отброс
 * точек-«телепортов» на карте) и порог точности фикса, который передаётся устройству
 * (грубые сетевые фиксы не ставятся в очередь). Применяются без пересборки.
 */
export interface LocationSettingsFormProps {
  /** Текущие значения (с сервера). */
  value: LocationSettings;
  /** Идёт сохранение. */
  saving: boolean;
  /** Пользователь — администратор (иначе форма только для чтения). */
  canEdit: boolean;
  /** Вызывается кнопкой «Сохранить». */
  onSubmit: (next: LocationSettings) => void;
}

export default function LocationSettingsForm({
  value,
  saving,
  canEdit,
  onSubmit,
}: LocationSettingsFormProps) {
  const [speed, setSpeed] = useState(String(value.maxPlausibleSpeedMps));
  const [accuracy, setAccuracy] = useState(String(value.maxAccuracyM));
  const [intervalSec, setIntervalSec] = useState(String(value.locationIntervalSec));
  const [minDistance, setMinDistance] = useState(String(value.locationMinDistanceM));
  const [spike, setSpike] = useState(String(value.trackSpikeMinDeviationM));
  const [medianOutlier, setMedianOutlier] = useState(String(value.trackMedianOutlierM));
  const [trackAccuracy, setTrackAccuracy] = useState(String(value.trackMaxAccuracyM));
  const [gpsOnly, setGpsOnly] = useState(value.gpsOnly);
  const [freezeWhenStill, setFreezeWhenStill] = useState(value.locationFreezeWhenStill ?? true);
  const [stillnessSeconds, setStillnessSeconds] = useState(String(value.locationStillnessSeconds ?? 60));
  const [smoothLevel, setSmoothLevel] = useState(String(value.trackSmoothLevel ?? 0));
  const [suplEnabled, setSuplEnabled] = useState(value.suplEnabled ?? false);
  const [suplHost, setSuplHost] = useState(value.suplHost ?? '');
  const [suplPort, setSuplPort] = useState(String(value.suplPort ?? 7275));

  const parsedSpeed = Number.parseInt(speed, 10);
  const parsedAccuracy = Number.parseInt(accuracy, 10);
  const parsedInterval = Number.parseInt(intervalSec, 10);
  const parsedMinDistance = Number.parseInt(minDistance, 10);
  const parsedSpike = Number.parseInt(spike, 10);
  const parsedMedianOutlier = Number.parseInt(medianOutlier, 10);
  const parsedTrackAccuracy = Number.parseInt(trackAccuracy, 10);
  const parsedStillness = Number.parseInt(stillnessSeconds, 10);
  const parsedSmooth = Number.parseInt(smoothLevel, 10);
  const parsedSuplPort = Number.parseInt(suplPort, 10);
  const speedValid = Number.isFinite(parsedSpeed) && parsedSpeed >= 0 && parsedSpeed <= 300;
  const accuracyValid = Number.isFinite(parsedAccuracy) && parsedAccuracy >= 0 && parsedAccuracy <= 10000;
  const intervalValid = Number.isFinite(parsedInterval) && parsedInterval >= 5 && parsedInterval <= 600;
  const minDistanceValid = Number.isFinite(parsedMinDistance) && parsedMinDistance >= 0 && parsedMinDistance <= 1000;
  const spikeValid = Number.isFinite(parsedSpike) && parsedSpike >= 0 && parsedSpike <= 5000;
  const medianOutlierValid = Number.isFinite(parsedMedianOutlier) && parsedMedianOutlier >= 0 && parsedMedianOutlier <= 5000;
  const trackAccuracyValid = Number.isFinite(parsedTrackAccuracy) && parsedTrackAccuracy >= 0 && parsedTrackAccuracy <= 1000;
  const stillnessValid = Number.isFinite(parsedStillness) && parsedStillness >= 10 && parsedStillness <= 600;
  const smoothValid = Number.isFinite(parsedSmooth) && parsedSmooth >= 0 && parsedSmooth <= 3;
  const suplPortValid = Number.isFinite(parsedSuplPort) && parsedSuplPort >= 1 && parsedSuplPort <= 65535;
  const suplHostValid = !suplEnabled || isHostLike(suplHost);
  const valid = speedValid && accuracyValid && intervalValid && minDistanceValid && spikeValid
    && medianOutlierValid && trackAccuracyValid && stillnessValid && smoothValid
    && suplPortValid && suplHostValid;

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!valid) return;
    onSubmit({
      maxPlausibleSpeedMps: parsedSpeed,
      maxAccuracyM: parsedAccuracy,
      locationIntervalSec: parsedInterval,
      locationMinDistanceM: parsedMinDistance,
      trackSpikeMinDeviationM: parsedSpike,
      trackMedianOutlierM: parsedMedianOutlier,
      trackMaxAccuracyM: parsedTrackAccuracy,
      gpsOnly,
      locationFreezeWhenStill: freezeWhenStill,
      locationStillnessSeconds: parsedStillness,
      trackSmoothLevel: parsedSmooth,
      suplEnabled,
      suplHost: suplHost.trim().length > 0 ? suplHost.trim() : null,
      suplPort: parsedSuplPort,
    });
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <div>
          <label className={LABEL_CLS}>
            <Gauge className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Порог скорости трека, м/с
          </label>
          <input
            type="number"
            min={0}
            max={300}
            value={speed}
            disabled={!canEdit}
            onChange={(e) => setSpeed(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            На карте отбрасываются точки, требующие средней скорости выше порога («телепорты»
            грубых фиксов). 55 м/с ≈ 198 км/ч; 0 — фильтр отключён. Сырые данные в БД сохраняются.
          </p>
        </div>

        <div>
          <label className={LABEL_CLS}>
            <Target className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Точность фикса на устройстве, м
          </label>
          <input
            type="number"
            min={0}
            max={10000}
            value={accuracy}
            disabled={!canEdit}
            onChange={(e) => setAccuracy(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            Устройство не отправляет точки грубее порога (сетевые фиксы «прыгают» на километры).
            0 — не фильтровать. Применяется при следующей синхронизации конфигурации.
          </p>
        </div>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div>
          <label className={LABEL_CLS}>
            <Timer className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Интервал опроса, с
          </label>
          <input
            type="number"
            min={5}
            max={600}
            value={intervalSec}
            disabled={!canEdit}
            onChange={(e) => setIntervalSec(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            Как часто устройство запрашивает фиксы: меньше — плотнее трек, но выше расход батареи.
            60 с по умолчанию.
          </p>
        </div>

        <div>
          <label className={LABEL_CLS}>
            <Ruler className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Мин. смещение, м
          </label>
          <input
            type="number"
            min={0}
            max={1000}
            value={minDistance}
            disabled={!canEdit}
            onChange={(e) => setMinDistance(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            Не отправлять точку, если устройство сдвинулось меньше порога (0 — без ограничения).
            Убирает дубли на стоянке.
          </p>
        </div>

        <div>
          <label className={LABEL_CLS}>
            <Target className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Отброс выбросов трека, м
          </label>
          <input
            type="number"
            min={0}
            max={5000}
            value={spike}
            disabled={!canEdit}
            onChange={(e) => setSpike(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            Серверный фильтр одиночных «языков» GPS на карте (0 — выключен). Сырые точки в БД
            сохраняются.
          </p>
        </div>

        <div>
          <label className={LABEL_CLS}>
            <Target className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Робастный фильтр выбросов, м
          </label>
          <input
            type="number"
            min={0}
            max={5000}
            value={medianOutlier}
            disabled={!canEdit}
            onChange={(e) => setMedianOutlier(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            Отбрасывает точки, ушедшие от локальной медианы соседей больше порога и больше
            1.5× размаха окна (ловит многоточечные «самосогласованные» выбросы; 0 — выключен).
          </p>
        </div>

        <div>
          <label className={LABEL_CLS}>
            <Target className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Точность фикса на карте, м
          </label>
          <input
            type="number"
            min={0}
            max={1000}
            value={trackAccuracy}
            disabled={!canEdit}
            onChange={(e) => setTrackAccuracy(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            На карте отбрасываются точки с точностью хуже порога (грубые фиксы «уезжают» в сторону;
            0 — выключен). Сырые точки в БД сохраняются.
          </p>
        </div>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div>
          <label className={LABEL_CLS}>
            <Activity className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Подтверждение покоя, с
          </label>
          <input
            type="number"
            min={10}
            max={600}
            value={stillnessSeconds}
            disabled={!canEdit || !freezeWhenStill}
            onChange={(e) => setStillnessSeconds(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            Сколько секунд покоя (по акселерометру) должно подтвердиться, прежде чем координата
            «замрётся» (10..600, по умолчанию 60).
          </p>
        </div>

        <div>
          <label className={LABEL_CLS}>
            <Activity className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Сглаживание трека
          </label>
          <select
            value={smoothLevel}
            disabled={!canEdit}
            onChange={(e) => setSmoothLevel(e.target.value)}
            className={FIELD_CLS}
          >
            <option value="0">Выключено</option>
            <option value="1">Слабое</option>
            <option value="2">Среднее</option>
            <option value="3">Сильное</option>
          </select>
          <p className={HINT_CLS}>
            α–β сглаживание линии трека на карте (только отображение; сырые точки в БД не меняются).
          </p>
        </div>
      </div>

      <label className="flex items-start space-x-3 cursor-pointer">
        <input
          type="checkbox"
          checked={freezeWhenStill}
          disabled={!canEdit}
          onChange={(e) => setFreezeWhenStill(e.target.checked)}
          className="mt-0.5 rounded border-border-strong text-primary-600 focus:ring-indigo-500"
        />
        <span>
          <span className="text-sm font-medium text-gray-800">Заморозка при покое (по акселерометру)</span>
          <span className={HINT_CLS}>
            Пока устройство стоит, новые фиксы не отправляются — координата не «дрожит» в помещении.
            Датчик разрешений не требует; данные не подменяются.
          </span>
        </span>
      </label>

      <label className="flex items-start space-x-3 cursor-pointer">
        <input
          type="checkbox"
          checked={gpsOnly}
          disabled={!canEdit}
          onChange={(e) => setGpsOnly(e.target.checked)}
          className="mt-0.5 rounded border-border-strong text-primary-600 focus:ring-indigo-500"
        />
        <span>
          <span className="text-sm font-medium text-gray-800">Только GPS (без сетевого провайдера)</span>
          <span className={HINT_CLS}>
            Для устройств без интернета: сетевые фиксы бесполезны и лишь засоряют трек.
            Устройство подписывается только на GPS-провайдер.
          </span>
        </span>
      </label>

      <div className="rounded-lg border border-border p-4 space-y-3">
        <label className="flex items-start space-x-3 cursor-pointer">
          <input
            type="checkbox"
            checked={suplEnabled}
            disabled={!canEdit}
            onChange={(e) => setSuplEnabled(e.target.checked)}
            className="mt-0.5 rounded border-border-strong text-primary-600 focus:ring-indigo-500"
          />
          <span>
            <span className="text-sm font-medium text-gray-800">
              Использовать SUPL-сервер (A-GPS в закрытой сети)
            </span>
            <span className={HINT_CLS}>
              Указывает устройству SUPL-сервер (`Settings.Global` supl_host/supl_port), достижимый
              в сети без интернета — спутниковый фикс берётся быстрее. Нужно право
              WRITE_SECURE_SETTINGS; без него настройка не применяется, устройство не падает.
              Изменение адреса может вступить в силу после рестарта GNSS/телефонии.
            </span>
          </span>
        </label>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <div className="sm:col-span-2">
            <label className={LABEL_CLS}>
              <Satellite className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
              Хост SUPL-релея
            </label>
            <input
              type="text"
              value={suplHost}
              disabled={!canEdit || !suplEnabled}
              placeholder="10.79.6.195 или supl.example.local"
              onChange={(e) => setSuplHost(e.target.value)}
              className={FIELD_CLS}
            />
            <p className={HINT_CLS}>IPv4-адрес или имя хоста релея. Пусто — настройка не задана.</p>
          </div>
          <div>
            <label className={LABEL_CLS}>
              <Satellite className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
              Порт
            </label>
            <input
              type="number"
              min={1}
              max={65535}
              value={suplPort}
              disabled={!canEdit || !suplEnabled}
              onChange={(e) => setSuplPort(e.target.value)}
              className={FIELD_CLS}
            />
            <p className={HINT_CLS}>7275 — plain SUPL, 7276 — SUPL/TLS (по умолчанию 7275).</p>
          </div>
        </div>
      </div>

      {!valid ? (
        <p className="text-xs text-red-600 dark:text-red-300">
          Проверьте значения: скорость 0..300 м/с, точность на устройстве 0..10000 м, интервал 5..600 с,
          мин. смещение 0..1000 м, отброс выбросов 0..5000 м, робастный фильтр 0..5000 м,
          точность на карте 0..1000 м, подтверждение покоя 10..600 с, сглаживание 0..3,
          порт SUPL 1..65535, хост SUPL — IPv4/hostname.
        </p>
      ) : null}

      {canEdit ? (
        <div className="flex items-center gap-2 pt-1">
          <button
            type="submit"
            disabled={saving || !valid}
            className="inline-flex items-center px-4 py-2 gradient-primary text-white rounded-lg
                       hover:opacity-90 text-sm font-medium disabled:opacity-50"
          >
            {saving ? <Loader2 className="w-4 h-4 mr-2 animate-spin" /> : <Save className="w-4 h-4 mr-2" />}
            Сохранить
          </button>
          <span className={HINT_CLS}>
            Применяется к следующим запросам панели и синхронизациям устройства
          </span>
        </div>
      ) : (
        <p className={HINT_CLS}>Изменение доступно только администратору.</p>
      )}
    </form>
  );
}
