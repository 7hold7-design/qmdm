import { useMemo, useState } from 'react';
import { ListTree } from 'lucide-react';
import { useEffectiveSettings } from '../../api/profiles';
import Collapsible from '../ui/Collapsible';

interface EffectiveSettingsCardProps {
  deviceId: string;
}

/**
 * «Эффективные настройки» устройства: что именно уедет на устройство и **откуда** взято каждое
 * значение (конфигурация либо конкретный профиль).
 *
 * <p>Это ответ на вопрос «почему на устройстве именно так»: без такой трассировки модель
 * «профиль выше конфигурации» превращается в магию, которую невозможно отлаживать.
 */
export default function EffectiveSettingsCard({ deviceId }: EffectiveSettingsCardProps) {
  const { data, isLoading } = useEffectiveSettings(deviceId);
  const [onlyOverridden, setOnlyOverridden] = useState(false);
  const [query, setQuery] = useState('');

  const rows = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return (data?.settings ?? []).filter((setting) => {
      if (onlyOverridden && !setting.overridden) return false;
      if (needle === '') return true;
      return `${setting.section} ${setting.label} ${setting.key} ${setting.value ?? ''}`
        .toLowerCase()
        .includes(needle);
    });
  }, [data, onlyOverridden, query]);

  const overriddenCount = (data?.settings ?? []).filter((setting) => setting.overridden).length;

  return (
    <Collapsible
      title="Эффективные настройки"
      icon={ListTree}
      summary={`переопределено профилями: ${overriddenCount}`}
      persistKey="profile-effective-settings"
    >
      <div className="space-y-3">
        <p className="text-xs text-gray-500">
          Значения, которые получит устройство. «Было» — значение конфигурации до наложения
          профилей; источник показывает, чей профиль победил.
        </p>

        <div className="flex flex-wrap items-center gap-3">
          <label className="inline-flex items-center gap-2 text-sm text-gray-700">
            <input
              type="checkbox"
              className="h-4 w-4 rounded border-gray-300"
              checked={onlyOverridden}
              onChange={(event) => setOnlyOverridden(event.target.checked)}
            />
            Только переопределённые профилями
          </label>
          <input
            type="search"
            className="min-w-48 flex-1 rounded-md border border-gray-200 px-3 py-2 text-sm"
            placeholder="Поиск по настройке или значению…"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
          />
        </div>

        {isLoading ? (
          <p className="text-sm text-gray-500">Загрузка…</p>
        ) : rows.length === 0 ? (
          <p className="text-sm text-gray-500">
            {onlyOverridden ? 'Профили ничего не переопределяют.' : 'Нет данных для отображения.'}
          </p>
        ) : (
          <div className="rt-wrap">
                          <div className="rt-scroll">
<table className="rt min-w-full text-sm">
              <caption className="sr-only">Эффективные настройки</caption>
              <thead>
                <tr className="text-left text-xs uppercase text-gray-500">
                  <th scope="col" className="px-2 py-1">Настройка</th>
                  <th scope="col" className="px-2 py-1">Значение</th>
                  <th scope="col" className="px-2 py-1">Было (конфигурация)</th>
                  <th scope="col" className="px-2 py-1">Источник</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((setting) => (
                  <tr key={setting.key} className="border-t border-gray-100">
                    <td data-label="Настройка" className="px-2 py-1">
                      <span className="block text-gray-800">{setting.label}</span>
                      <span className="block text-xs text-gray-400">
                        {setting.section} · {setting.key}
                      </span>
                    </td>
                    <td data-label="Значение" className="px-2 py-1 font-medium text-gray-800">
                      {setting.value === null || setting.value === '' ? '—' : setting.value}
                    </td>
                    <td data-label="Было (конфигурация)" className="px-2 py-1 text-gray-500">
                      {setting.baseValue === null || setting.baseValue === ''
                        ? '—'
                        : setting.baseValue}
                    </td>
                    <td data-label="Источник" className="px-2 py-1">
                      {setting.source === 'PROFILE' ? (
                        <span className="rounded-full bg-amber-50 px-2 py-0.5 text-xs text-amber-800 dark:bg-amber-500/10 dark:text-amber-300">
                          Профиль: {setting.profileName ?? '—'}
                          {setting.scope === 'DEVICE' ? ' (устройство)' : ' (группа)'}
                        </span>
                      ) : (
                        <span className="rounded-full bg-gray-100 px-2 py-0.5 text-xs text-gray-600">
                          Конфигурация
                        </span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
              </div>
          </div>
        )}
      </div>
    </Collapsible>
  );
}
