import { useState } from 'react';
import { Save, Loader2, Info, Route, Ruler, SlidersHorizontal } from 'lucide-react';
import type { TrackMatchingSettings, TrackProfile } from '../../types';
import { FIELD_CLS, LABEL_CLS, HINT_CLS } from '../geofence/formStyles';

/**
 * Форма настроек привязки трека к дорогам (map matching).
 *
 * <p>Привязка — это <b>представление</b>, а не данные: она «притягивает» линию трека
 * к дорожной сети, чтобы маршрут читался глазами. Поэтому форма начинается с
 * предупреждения, а не с параметров: администратор должен понимать, что исходные
 * координаты в БД не меняются, а привязка может ошибаться (дворы, парковки, пешеходные
 * зоны — дорог в OSM там может не быть).
 *
 * <p>Адреса движка OSRM в форме отсутствуют: они задаются окружением сервера
 * (`QMDM_OSRM_CAR_URL`/`QMDM_OSRM_FOOT_URL`) и панели не нужны — здесь только признак
 * `engineConfigured`, чтобы было понятно, сработает ли включение.
 */
export interface TrackMatchingSettingsFormProps {
  /** Текущие значения (с сервера). */
  value: TrackMatchingSettings;
  /** Идёт сохранение. */
  saving: boolean;
  /** Пользователь — администратор (иначе форма только для чтения). */
  canEdit: boolean;
  /** Вызывается кнопкой «Сохранить». */
  onSubmit: (next: TrackMatchingSettings) => void;
}

export default function TrackMatchingSettingsForm({
  value,
  saving,
  canEdit,
  onSubmit,
}: TrackMatchingSettingsFormProps) {
  const [enabled, setEnabled] = useState(value.enabled);
  const [profile, setProfile] = useState<TrackProfile>(value.profile);
  const [maxRadiusM, setMaxRadiusM] = useState(String(value.maxRadiusM));
  const [tolerance, setTolerance] = useState(String(value.simplifyToleranceM));

  const parsedRadius = Number.parseInt(maxRadiusM, 10);
  const parsedTolerance = Number.parseInt(tolerance, 10);
  const radiusValid = Number.isFinite(parsedRadius) && parsedRadius >= 5 && parsedRadius <= 500;
  const toleranceValid = Number.isFinite(parsedTolerance)
    && parsedTolerance >= 0
    && parsedTolerance <= 100;
  const valid = radiusValid && toleranceValid;

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!valid) return;
    onSubmit({
      enabled,
      profile,
      maxRadiusM: parsedRadius,
      simplifyToleranceM: parsedTolerance,
      engineConfigured: value.engineConfigured,
    });
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      {!value.engineConfigured ? (
        <div className="flex items-start space-x-2 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg p-3">
          <Info className="h-4 w-4 text-amber-600 dark:text-amber-300 mt-0.5 flex-shrink-0" />
          <p className="text-xs text-amber-800 dark:text-amber-300">
            Движок привязки не настроен в окружении сервера: включение ничего не изменит,
            панель покажет исходный трек. Адреса задаются переменными{' '}
            <code>QMDM_OSRM_CAR_URL</code> и <code>QMDM_OSRM_FOOT_URL</code>{' '}
            (см. <code>osrm/README.md</code>).
          </p>
        </div>
      ) : null}

      <label className="flex items-start space-x-3 cursor-pointer">
        <input
          type="checkbox"
          checked={enabled}
          disabled={!canEdit}
          onChange={(e) => setEnabled(e.target.checked)}
          className="mt-0.5 rounded border-border-strong text-indigo-600 dark:text-indigo-300 focus:ring-indigo-500"
        />
        <span>
          <span className="text-sm font-medium text-gray-800">Разрешить привязку к дорогам</span>
          <span className={HINT_CLS}>
            В карточке устройства появится переключатель «Привязать к дорогам» (по умолчанию
            выключен). Исходный трек и статистика не меняются — привязка влияет только на
            отображение линии.
          </span>
        </span>
      </label>

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div>
          <label className={LABEL_CLS}>
            <Route className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Профиль по умолчанию
          </label>
          <select
            value={profile}
            disabled={!canEdit}
            onChange={(e) => setProfile(e.target.value as TrackProfile)}
            className={FIELD_CLS}
          >
            <option value="driving">Авто</option>
            <option value="walking">Пешком</option>
          </select>
          <p className={HINT_CLS}>
            Пешеходный профиль менее точен: пешеходных путей в OSM меньше, во дворах их
            часто нет — доля непривязанных точек будет выше.
          </p>
        </div>

        <div>
          <label className={LABEL_CLS}>
            <Ruler className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Радиус привязки, м
          </label>
          <input
            type="number"
            min={5}
            max={500}
            value={maxRadiusM}
            disabled={!canEdit}
            onChange={(e) => setMaxRadiusM(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            На какое расстояние точка может «дотянуться» до дороги. 25 м — городской
            ориентир; больше — притянет дальше, но может ошибиться.
          </p>
        </div>

        <div>
          <label className={LABEL_CLS}>
            <SlidersHorizontal className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Упрощение линии, м
          </label>
          <input
            type="number"
            min={0}
            max={100}
            value={tolerance}
            disabled={!canEdit}
            onChange={(e) => setTolerance(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            Допуск упрощения привязанной линии. `0` — отдавать все вершины, которые вернул
            движок.
          </p>
        </div>
      </div>

      {!valid ? (
        <p className="text-xs text-red-600 dark:text-red-300">
          Проверьте значения: радиус — 5..500 м, упрощение — 0..100 м.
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
          <span className={HINT_CLS}>Применяется к следующим открытиям карточки устройства</span>
        </div>
      ) : (
        <p className={HINT_CLS}>Изменение доступно только администратору.</p>
      )}
    </form>
  );
}
