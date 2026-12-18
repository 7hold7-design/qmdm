import { useState } from 'react';
import { Save, Loader2, Info } from 'lucide-react';
import type { RetentionSettings } from '../../types';
import { FIELD_CLS, LABEL_CLS, HINT_CLS } from '../geofence/formStyles';

/**
 * Форма «Хранение данных» — единые политики ротации телеметрии (ретеншен).
 *
 * Все значения — сроки в днях; `0` означает «не удалять автоматически» (безопасный
 * дефолт: лучше не удалить, чем уничтожить данные, которые владелец не разрешал чистить).
 *
 * Для **логов устройства** и **подробной информации** это значение по умолчанию: если у
 * конкретной конфигурации задан собственный срок (в форме конфигурации), он имеет приоритет.
 *
 * Форма ничего не знает о секретах — это числовые параметры политики хранения.
 */
export interface RetentionSettingsFormProps {
  value: RetentionSettings;
  saving: boolean;
  canEdit: boolean;
  onSubmit: (next: RetentionSettings) => void;
}

/** Описание одного поля: ключ DTO, подпись и границы. */
interface FieldDef {
  key: keyof RetentionSettings;
  label: string;
  max: number;
  hint: string;
}

const FIELDS: FieldDef[] = [
  { key: 'deviceLogDays', label: 'Логи устройства (по умолчанию)', max: 3650,
    hint: 'Per-config «Срок хранения логов» имеет приоритет' },
  { key: 'detailedInfoDays', label: 'Подробная информация (по умолчанию)', max: 3650,
    hint: 'Per-config срок подробной информации имеет приоритет' },
  { key: 'locationDays', label: 'Точки геолокации', max: 3650,
    hint: 'Собственный срок трека (ранее брался из подробной информации)' },
  { key: 'auditLogDays', label: 'Журнал аудита', max: 3650,
    hint: 'Журнал безопасности — хранится долго (по умолчанию 365 дней)' },
  { key: 'pushHistoryDays', label: 'История push-сообщений', max: 3650,
    hint: 'Записи о доставке команд и push' },
  { key: 'alertDays', label: 'Оповещения геозон', max: 3650,
    hint: 'Журнал срабатываний геозон' },
  { key: 'artifactDays', label: 'Артефакты удалённой поддержки', max: 365,
    hint: 'Снимки экрана и выгруженные файлы' },
  { key: 'remoteSessionDays', label: 'Сессии удалённого управления', max: 3650,
    hint: 'Журнал доступа к экрану устройства' },
  { key: 'refreshTokenDays', label: 'Refresh-токены (истёкшие/отозванные)', max: 3650,
    hint: 'Недействующие токены продления сессии панели' },
  { key: 'appSettingsHistoryDays', label: 'История настроек приложений', max: 3650,
    hint: 'Журнал изменений значений «Настроек приложений» на устройствах' },
  { key: 'commandDays', label: 'Команды устройств', max: 3650,
    hint: 'Завершённые команды (доставлено/показано/сбой). Незавершённые — не удаляются' },
  { key: 'messageDays', label: 'История рассылок сообщений', max: 3650,
    hint: 'Что и кому объявляли администраторы (нужно для разбора)' },
];

export default function RetentionSettingsForm({ value, saving, canEdit, onSubmit }: RetentionSettingsFormProps) {
  const [form, setForm] = useState<Record<string, string>>(() => {
    const init: Record<string, string> = {};
    for (const f of FIELDS) init[f.key] = String(value[f.key]);
    return init;
  });

  const parsed = (key: string): number => Number.parseInt(form[key], 10);
  const valid = FIELDS.every((f) => {
    const v = parsed(f.key);
    return Number.isFinite(v) && v >= 0 && v <= f.max;
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!valid) return;
    const next = {} as RetentionSettings;
    for (const f of FIELDS) next[f.key] = parsed(f.key);
    onSubmit(next);
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        {FIELDS.map((f) => (
          <div key={f.key}>
            <label className={LABEL_CLS}>{f.label}</label>
            <input
              type="number"
              min={0}
              max={f.max}
              value={form[f.key]}
              disabled={!canEdit}
              onChange={(e) => setForm((prev) => ({ ...prev, [f.key]: e.target.value }))}
              className={FIELD_CLS}
            />
            <p className={HINT_CLS}>{f.hint}</p>
          </div>
        ))}
      </div>

      <p className="inline-flex items-start text-xs text-amber-700 dark:text-amber-300">
        <Info className="h-3.5 w-3.5 mr-1 mt-0.5 flex-shrink-0" />
        Значение 0 — автоочистка выключена для соответствующего журнала (хранилище будет расти).
      </p>

      {!valid ? (
        <p className="text-xs text-red-600 dark:text-red-300">
          Проверьте значения: срок — целое число дней, 0 (не удалять) или больше.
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
          <span className={HINT_CLS}>Применяется ночными задачами ротации (без перезапуска)</span>
        </div>
      ) : (
        <p className={HINT_CLS}>Изменение доступно только администратору.</p>
      )}
    </form>
  );
}
