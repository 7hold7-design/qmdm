import { useMemo, useState } from 'react';
import { PackageSearch, RefreshCw, ShieldCheck } from 'lucide-react';
import { format } from 'date-fns';
import toast from 'react-hot-toast';
import { useDeviceApps, useImportDeviceApps, useScanDeviceApps } from '../../api/deviceApps';
import { useApplications } from '../../api/applications';
import { useConfigurations } from '../../api/configurations';
import { getApiErrorMessage } from '../../utils/apiError';
import { parseServerDate } from '../../utils/date';
import Collapsible from '../ui/Collapsible';
import type { DeviceAppEntry } from '../../types';

/**
 * Панель «Установленные приложения» в карточке устройства (V41).
 *
 * Сценарий: администратор просит устройство просканировать установленные приложения
 * (команда `SCAN_APPS`), устройство присылает снимок (`device_apps`), затем администратор
 * выбирает нужные приложения и импортирует их в конфигурацию — в каталоге появляются
 * записи (системные приложения без `apkUrl`) и привязка к конфигурации.
 *
 * Снимок приходит асинхронно (устройство может быть offline), поэтому кнопка «Просканировать»
 * лишь ставит команду: результат появляется сам по SSE-событию `device.updated` —
 * поллинга нет.
 *
 * Импорт ничего не устанавливает и не удаляет на устройстве: он лишь разрешает/показывает
 * приложение в конфигурации (для системных приложений это единственный осмысленный смысл —
 * они уже установлены).
 */
export interface InstalledAppsPanelProps {
  /** deviceId устройства (не UUID): по нему строятся запросы инвентаря приложений. */
  deviceId: string;
  /** Текущая конфигурация устройства — цель импорта по умолчанию. */
  configurationId?: string | null;
  /** Пользователь может менять конфигурацию (`device:write`). */
  canWrite: boolean;
}

export default function InstalledAppsPanel({
  deviceId,
  configurationId,
  canWrite,
}: InstalledAppsPanelProps) {
  const { data: inventories, isLoading } = useDeviceApps(deviceId);
  const { data: catalog } = useApplications();
  const { data: configurations } = useConfigurations();
  const scanApps = useScanDeviceApps();
  const importApps = useImportDeviceApps();

  /** Выбранные пакеты (по `pkg`). */
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [search, setSearch] = useState('');
  /** По умолчанию показываем только системные приложения — это основная задача экрана. */
  const [onlySystem, setOnlySystem] = useState(true);
  const [pickedConfigId, setPickedConfigId] = useState('');

  const snapshot = inventories && inventories.length > 0 ? inventories[0] : null;
  const entries = useMemo(() => snapshot?.entries ?? [], [snapshot]);
  const targetConfigId = pickedConfigId || configurationId || '';

  const catalogPackages = useMemo(
    () => new Set((catalog ?? []).map((a) => a.packageName)),
    [catalog],
  );

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return entries.filter((app) => {
      if (onlySystem && !app.system) return false;
      if (!q) return true;
      return app.pkg.toLowerCase().includes(q) || (app.name ?? '').toLowerCase().includes(q);
    });
  }, [entries, onlySystem, search]);

  /** Метка свёрнутой строки: сколько приложений и когда снято — видно без раскрытия панели. */
  const snapshotLabel = useMemo(() => {
    if (!snapshot) return 'снимков нет — нажмите «Просканировать»';
    const counts = `${filtered.length} из ${entries.length}`;
    const when = parseServerDate(snapshot.createdAt);
    return when ? `${counts} · снимок ${format(when, 'dd.MM HH:mm')}` : counts;
  }, [snapshot, filtered.length, entries.length]);

  const toggle = (pkg: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(pkg)) next.delete(pkg);
      else next.add(pkg);
      return next;
    });
  };

  const allFilteredSelected = filtered.length > 0 && filtered.every((a) => selected.has(a.pkg));

  const toggleAll = () => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (allFilteredSelected) filtered.forEach((a) => next.delete(a.pkg));
      else filtered.forEach((a) => next.add(a.pkg));
      return next;
    });
  };

  const handleScan = async () => {
    try {
      await scanApps.mutateAsync(deviceId);
      toast.success('Сканирование запущено: устройство пришлёт список приложений');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось запустить сканирование приложений'));
    }
  };

  const handleImport = async () => {
    if (!targetConfigId) {
      toast.error('Выберите конфигурацию для импорта');
      return;
    }
    const packages: DeviceAppEntry[] = entries.filter((a) => selected.has(a.pkg));
    if (packages.length === 0) {
      toast.error('Выберите хотя бы одно приложение');
      return;
    }
    try {
      const result = await importApps.mutateAsync({
        deviceId,
        request: { configurationId: targetConfigId, packages },
      });
      toast.success(
        `Импорт завершён: создано ${result.created}, привязано ${result.attached}, пропущено ${result.skipped}`,
      );
      if (result.errors.length > 0) {
        toast.error(result.errors.slice(0, 3).join('; '));
      }
      setSelected(new Set());
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось импортировать приложения'));
    }
  };

  return (
    <Collapsible
      title="Установленные приложения"
      icon={PackageSearch}
      summary={snapshotLabel}
      persistKey="device-installed-apps"
      className="mt-6"
      actions={
        canWrite ? (
          <button
            type="button"
            onClick={handleScan}
            disabled={scanApps.isPending}
            className="inline-flex items-center gap-2 px-3 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-700 disabled:opacity-60"
          >
            <RefreshCw className={`h-4 w-4 ${scanApps.isPending ? 'animate-spin' : ''}`} />
            Просканировать
          </button>
        ) : undefined
      }
    >

      {isLoading && <p className="text-sm text-gray-500">Загрузка…</p>}

      {!isLoading && !snapshot && (
        <p className="text-sm text-gray-500">
          Снимков нет. Нажмите «Просканировать» — устройство пришлёт список установленных
          приложений (ответ придёт, даже если устройство сейчас offline).
        </p>
      )}

      {snapshot && (
        <>
          <div className="flex flex-wrap items-center gap-3 mb-3">
            <label className="flex items-center gap-2 text-sm text-gray-700">
              <input
                type="checkbox"
                checked={onlySystem}
                onChange={(e) => setOnlySystem(e.target.checked)}
              />
              Только системные
            </label>
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Поиск по имени или пакету"
              className="flex-1 min-w-[12rem] rounded-lg border border-border-strong px-3 py-2 text-sm"
            />
            <span className="text-xs text-gray-500">
              {filtered.length} из {entries.length}
            </span>
          </div>

          {snapshot.truncated && (
            <p className="text-xs text-amber-700 bg-amber-50 border border-amber-200 dark:bg-amber-500/10 dark:text-amber-300 dark:border-amber-500/30 rounded-lg px-3 py-2 mb-3">
              Список обрезан по лимиту: показаны не все приложения устройства.
            </p>
          )}

          {entries.length === 0 ? (
            <p className="text-sm text-gray-500">Устройство вернуло пустой список.</p>
          ) : (
            <div
              role="region"
              aria-label="Установленные приложения устройства"
              tabIndex={0}
              className="rt-wrap"
            >
                              <div className="rt-scroll">
<table className="rt min-w-full text-sm">
                <caption className="sr-only">Установленные приложения устройства</caption>
                <thead className="bg-gray-50">
                  <tr>
                    <th scope="col" className="px-3 py-2 text-left w-10">
                      <input type="checkbox" checked={allFilteredSelected} onChange={toggleAll} />
                    </th>
                    <th scope="col" className="px-3 py-2 text-left">Приложение</th>
                    <th scope="col" className="px-3 py-2 text-left">Пакет</th>
                    <th scope="col" className="px-3 py-2 text-left">Версия</th>
                  </tr>
                </thead>
                <tbody>
                  {filtered.map((app) => (
                    <tr key={app.pkg} className="border-t border-border">
                      <td data-label="Выбрать" className="px-3 py-2">
                        <input
                          type="checkbox"
                          checked={selected.has(app.pkg)}
                          onChange={() => toggle(app.pkg)}
                        />
                      </td>
                      <td data-label="Приложение" className="px-3 py-2">
                        <span className="flex items-center gap-2">
                          {app.name || app.pkg}
                          {app.system && (
                            <span className="inline-flex items-center gap-1 text-xs text-indigo-700 bg-indigo-50 dark:bg-indigo-500/10 dark:text-indigo-300 rounded px-1.5 py-0.5">
                              <ShieldCheck className="h-3 w-3" /> системное
                            </span>
                          )}
                          {catalogPackages.has(app.pkg) && (
                            <span className="text-xs text-gray-500">в каталоге</span>
                          )}
                        </span>
                      </td>
                      <td data-label="Пакет" className="px-3 py-2 font-mono text-xs text-gray-600">
                        {app.pkg}
                      </td>
                      <td data-label="Версия" className="px-3 py-2 text-xs text-gray-600">
                        {app.version || '—'}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
                </div>
            </div>
          )}

          {canWrite ? (
            <div className="flex flex-wrap items-end gap-3 mt-4">
              <label className="text-sm text-gray-700">
                <span className="block mb-1">Конфигурация для импорта</span>
                <select
                  value={targetConfigId}
                  onChange={(e) => setPickedConfigId(e.target.value)}
                  className="rounded-lg border border-border-strong px-3 py-2 text-sm bg-surface"
                >
                  <option value="">— выберите —</option>
                  {(configurations ?? []).map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.name || c.id}
                    </option>
                  ))}
                </select>
              </label>
              <button
                type="button"
                onClick={handleImport}
                disabled={importApps.isPending || selected.size === 0 || !targetConfigId}
                className="inline-flex items-center gap-2 px-3 py-2 rounded-lg text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-700 disabled:opacity-60"
              >
                Импортировать выбранные ({selected.size})
              </button>
            </div>
          ) : (
            <p className="text-xs text-gray-500 mt-3">
              Импорт доступен пользователям с правом изменения устройств.
            </p>
          )}
        </>
      )}
    </Collapsible>
  );
}
