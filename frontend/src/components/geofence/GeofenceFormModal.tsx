import { useId } from 'react';
import { lazy, Suspense } from 'react';
import type React from 'react';
import { X, Plus, Trash2, Loader2, Save, MapPin } from 'lucide-react';
import type { Geofence, GeofenceKind, GeofencePoint } from '../../types';
import { useGroups } from '../../api/groups';
import GroupSelect from '../GroupSelect';
import { useConfigurations } from '../../api/configurations';
import { useMapConfig } from '../../api/settings';
import { FIELD_CLS, CHECKBOX_CLS, LABEL_CLS, HINT_CLS } from './formStyles';
import { useModalDialog } from '../../hooks/useModalDialog';
import GeofenceActionsEditor from './GeofenceActionsEditor';

/**
 * Редактор карты подгружается динамически: движок MapLibre (~1 МБ) нужен только
 * при открытии формы геозоны, а не на страницах списка.
 */
const GeofenceMapEditor = lazy(() => import('./GeofenceMapEditor'));

/**
 * Форма создания/изменения геозоны (B2).
 *
 * Состояние хранит родитель (`pages/Geofences.tsx`): форма отображает `value` и
 * вызывает `onChange`, поэтому карта-редактор не пересоздаётся при вводе.
 *
 * Геометрия задаётся кликом по карте (центр для круга, вершины для полигона) и
 * дублируется полями точного ввода: координаты — недоверенный ввод, диапазоны
 * проверяет сервер (`04-security-mdm.md` §2).
 */
export interface GeofenceFormModalProps {
  /** `null` — создание; иначе — изменение существующей зоны. */
  editing: Geofence | null;
  value: Geofence;
  onChange: (next: Geofence) => void;
  saving: boolean;
  onClose: () => void;
  onSubmit: (e: React.FormEvent) => void;
  /** Есть ли у пользователя роль ADMIN (управляет доступностью опасных действий). */
  isAdmin: boolean;
}

/** Радиус по умолчанию (м) — допустимый минимум на сервере (`Geofence.MIN_RADIUS_M`). */
const DEFAULT_RADIUS_M = 500;

/** Строка ввода → число: пусто/мусор → `null` (осмысленный 400 отдаст сервер). */
const toNumberOrNull = (raw: string): number | null => {
  const trimmed = raw.trim();
  if (trimmed === '') return null;
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : null;
};

/** Координата для поля ввода: 6 знаков ≈ 0.1 м — точнее для геозоны не нужно. */
const formatCoord = (v: number | null | undefined): string =>
  v == null ? '' : String(Number(v.toFixed(6)));

export default function GeofenceFormModal({
  editing,
  value,
  onChange,
  saving,
  onClose,
  onSubmit,
  isAdmin,
}: GeofenceFormModalProps) {
  const { data: groups } = useGroups();
  const { data: configurations } = useConfigurations();
  const mapConfig = useMapConfig();
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);

  const kind: GeofenceKind = value.kind ?? 'CIRCLE';
  const points: GeofencePoint[] = value.points ?? [];

  const setKind = (next: GeofenceKind) => {
    // Поля «чужого» типа очищаются сразу: смешанное состояние в БД недопустимо
    // (та же логика — `GeofenceService.applyValidated`).
    onChange(
      next === 'CIRCLE'
        ? { ...value, kind: next, points: [] }
        : { ...value, kind: next, centerLat: null, centerLon: null, radiusM: null }
    );
  };

  // Редактор вызывает оба колбэка на каждый клик; смысл задаёт тип зоны.
  const handlePickCenter = (lat: number, lon: number) => {
    if (kind !== 'CIRCLE') return;
    onChange({ ...value, centerLat: Number(lat.toFixed(6)), centerLon: Number(lon.toFixed(6)) });
  };

  const handleAddPoint = (lat: number, lon: number) => {
    if (kind !== 'POLYGON') return;
    onChange({
      ...value,
      points: [...points, { lat: Number(lat.toFixed(6)), lon: Number(lon.toFixed(6)) }],
    });
  };

  const removePoint = (index: number) =>
    onChange({ ...value, points: points.filter((_, i) => i !== index) });

  return (
    <dialog
      ref={dialogRef}
      className="modal-dialog max-w-3xl"
      aria-labelledby={titleId}
    >
      <div className="bg-surface rounded-2xl shadow-2xl max-h-[calc(100dvh-2rem)] flex flex-col">
        <div className="flex items-center justify-between p-5 border-b border-gray-100 flex-shrink-0">
          <h2 id={titleId} className="text-lg font-semibold text-gray-900">
            {editing ? 'Изменить геозону' : 'Новая геозона'}
          </h2>
          <button onClick={() => dialogRef.current?.close()} className="p-1 hover:bg-gray-100 rounded">
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        {/*
          Раньше у карточки не было ни `max-height`, ни собственной прокрутки: на телефоне
          форма (карта + поля + кнопки) вылезала за диалог, и кнопка «Создать» оказывалась
          недоступной. Теперь шапка фиксирована, а прокручивается только тело формы
          (гайд `responsive-design`: `dvh` вместо `vh` учитывает адресную строку).
        */}
        <form onSubmit={onSubmit} className="flex-1 min-h-0 overflow-y-auto overscroll-contain p-5 space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className={LABEL_CLS}>
                Название <span className="text-red-500 dark:text-red-400">*</span>
              </label>
              <input
                type="text"
                value={value.name}
                onChange={(e) => onChange({ ...value, name: e.target.value })}
                className={FIELD_CLS}
                autoFocus
                placeholder="Склад"
                maxLength={255}
              />
            </div>
            <div>
              <label className={LABEL_CLS}>Тип зоны</label>
              <select
                value={kind}
                onChange={(e) => setKind(e.target.value as GeofenceKind)}
                className={FIELD_CLS}
              >
                <option value="CIRCLE">Круг (центр + радиус)</option>
                <option value="POLYGON">Полигон (вершины)</option>
              </select>
            </div>
          </div>

          <Suspense fallback={<div className="h-80 w-full rounded-lg bg-gray-50 border border-gray-100 animate-pulse" />}>
            <GeofenceMapEditor
              kind={kind}
              centerLat={value.centerLat ?? null}
              centerLon={value.centerLon ?? null}
              radiusM={value.radiusM ?? DEFAULT_RADIUS_M}
              points={points}
              config={mapConfig}
              onPickCenter={handlePickCenter}
              onAddPoint={handleAddPoint}
            />
          </Suspense>
          <p className={HINT_CLS + ' flex items-center'}>
            <MapPin className="h-3.5 w-3.5 mr-1" />
            {kind === 'CIRCLE'
              ? 'Клик по карте задаёт центр зоны, радиус введите ниже.'
              : 'Каждый клик по карте добавляет вершину полигона (нужно минимум 3).'}
          </p>

          {kind === 'CIRCLE' ? (
            <CircleFields value={value} onChange={onChange} />
          ) : (
            <PolygonFields points={points} onRemove={removePoint} />
          )}

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className={LABEL_CLS} htmlFor="geofence-group">
                Группа устройств
              </label>
              {/* Дерево компаний и проектов: порядок узлов и полный путь — см. GroupSelect. */}
              <GroupSelect
                id="geofence-group"
                groups={groups ?? []}
                value={value.groupId ?? null}
                onChange={(groupId) => onChange({ ...value, groupId })}
                emptyLabel="Все группы"
                className={FIELD_CLS}
              />
              <p className={HINT_CLS}>Пусто — зона действует на весь парк.</p>
            </div>
            <div>
              <label className={LABEL_CLS}>Конфигурация</label>
              <select
                value={value.configurationId ?? ''}
                onChange={(e) => onChange({ ...value, configurationId: e.target.value || null })}
                className={FIELD_CLS}
              >
                <option value="">Любая</option>
                {(configurations ?? []).map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
              <p className={HINT_CLS}>Сужение области применения зоны.</p>
            </div>
          </div>

          <GeofenceActionsEditor
            actions={value.actions ?? []}
            onChange={(actions) => onChange({ ...value, actions })}
            configurations={(configurations ?? []).map((c) => ({ id: c.id, name: c.name }))}
            allowDangerous={value.allowDangerousActions ?? false}
            onAllowDangerousChange={(next) => onChange({ ...value, allowDangerousActions: next })}
            isAdmin={isAdmin}
          />

          <div>
            <label className={LABEL_CLS}>Описание</label>
            <textarea
              value={value.description ?? ''}
              onChange={(e) => onChange({ ...value, description: e.target.value })}
              rows={2}
              maxLength={1000}
              className={FIELD_CLS}
            />
          </div>

          <label className="flex items-center space-x-2 text-sm text-gray-700 cursor-pointer">
            <input
              type="checkbox"
              checked={value.enabled ?? true}
              onChange={(e) => onChange({ ...value, enabled: e.target.checked })}
              className={CHECKBOX_CLS}
            />
            <span>Зона активна (оповещения формируются)</span>
          </label>

          <div className="flex flex-col-reverse gap-2 pt-2 sm:flex-row sm:justify-end sm:space-x-2">
            <button
              type="button"
              onClick={() => dialogRef.current?.close()}
              className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg"
            >
              Отмена
            </button>
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center px-4 py-2 gradient-primary text-white rounded-lg
                         hover:opacity-90 disabled:opacity-50"
            >
              {saving ? (
                <Loader2 className="w-4 h-4 mr-2 animate-spin" />
              ) : (
                <Save className="w-4 h-4 mr-2" />
              )}
              {editing ? 'Сохранить' : 'Создать'}
            </button>
          </div>
        </form>
      </div>
    </dialog>
  );
}

interface CircleFieldsProps {
  value: Geofence;
  onChange: (next: Geofence) => void;
}

/** Поля зоны-круга: центр (широта/долгота) и радиус в метрах. */
function CircleFields({ value, onChange }: CircleFieldsProps) {
  return (
    <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
      <div>
        <label className={LABEL_CLS}>
          Широта центра <span className="text-red-500 dark:text-red-400">*</span>
        </label>
        <input
          type="text"
          inputMode="decimal"
          value={formatCoord(value.centerLat)}
          onChange={(e) => onChange({ ...value, centerLat: toNumberOrNull(e.target.value) })}
          className={FIELD_CLS}
          placeholder="43.238949"
        />
      </div>
      <div>
        <label className={LABEL_CLS}>
          Долгота центра <span className="text-red-500 dark:text-red-400">*</span>
        </label>
        <input
          type="text"
          inputMode="decimal"
          value={formatCoord(value.centerLon)}
          onChange={(e) => onChange({ ...value, centerLon: toNumberOrNull(e.target.value) })}
          className={FIELD_CLS}
          placeholder="76.889709"
        />
      </div>
      <div>
        <label className={LABEL_CLS}>
          Радиус, м <span className="text-red-500 dark:text-red-400">*</span>
        </label>
        <input
          type="number"
          min={10}
          max={100000}
          value={value.radiusM ?? DEFAULT_RADIUS_M}
          onChange={(e) => onChange({ ...value, radiusM: toNumberOrNull(e.target.value) })}
          className={FIELD_CLS}
        />
        <p className={HINT_CLS}>От 10 до 100 000 м.</p>
      </div>
    </div>
  );
}

interface PolygonFieldsProps {
  points: GeofencePoint[];
  onRemove: (index: number) => void;
}

/** Вершины полигона: добавляются кликом по карте, здесь видны и удаляются. */
function PolygonFields({ points, onRemove }: PolygonFieldsProps) {
  return (
    <div className="border border-gray-100 rounded-lg overflow-hidden">
      <div className="flex items-center justify-between px-3 py-2 bg-gray-50">
        <p className="text-xs font-medium text-gray-600">
          Вершины: {points.length} (минимум 3, максимум 100)
        </p>
        <p className="text-[11px] text-gray-400 flex items-center">
          <Plus className="h-3 w-3 mr-1" />
          добавляются кликом по карте
        </p>
      </div>
      {points.length === 0 ? (
        <p className="px-3 py-4 text-xs text-gray-400 italic">
          Вершин пока нет — щёлкните по карте, чтобы задать контур зоны.
        </p>
      ) : (
        <ul className="divide-y divide-gray-50 max-h-40 overflow-y-auto">
          {points.map((p, i) => (
            <li key={`${p.lat},${p.lon},${i}`} className="flex items-center px-3 py-1.5">
              <span className="text-xs text-gray-500 w-8">{i + 1}</span>
              <span className="flex-1 text-xs font-mono text-gray-700">
                {p.lat.toFixed(6)}, {p.lon.toFixed(6)}
              </span>
              <button
                type="button"
                onClick={() => onRemove(i)}
                className="p-1 text-gray-400 hover:text-red-600 dark:text-red-300 hover:bg-red-50 dark:bg-red-500/10 rounded"
                title="Удалить вершину"
              >
                <Trash2 className="h-3.5 w-3.5" />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
