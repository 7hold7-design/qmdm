import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router';
import DevicesTable from '../components/DevicesTable';
import DeviceFormModal from '../components/DeviceFormModal';
import ImportDevicesModal from '../components/ImportDevicesModal';
import { QrCodeModal } from '../components/QrCodeModal'; // <-- ДОБАВИТЬ ИМПОРТ
import { Plus, Layers, X, Upload, Search, Settings2, ShieldCheck } from 'lucide-react';
import { useGroups } from '../api/groups';
import { useConfigurations } from '../api/configurations';
import { flattenGroupTree, groupPathLabel } from '../utils/groupTree';

export default function Devices() {
  const [createOpen, setCreateOpen] = useState(false);
  const [importOpen, setImportOpen] = useState(false);
  
  // ДОБАВИТЬ СТЕЙТ ДЛЯ QR-КОДА
  const [qrDevice, setQrDevice] = useState<{ id: string, name: string } | null>(null);

  const [searchParams, setSearchParams] = useSearchParams();
  const currentGroupId = searchParams.get('groupId') ?? '';
  const currentConfigurationId = searchParams.get('configurationId') ?? '';
  const currentSearch = searchParams.get('search') ?? '';
  const currentCompliance = searchParams.get('compliance') ?? '';
  const { data: groups } = useGroups();
  const { data: configurations } = useConfigurations();

  // Debounce поиска → URL
  const [searchInput, setSearchInput] = useState(currentSearch);
  // Синхронизация локального ввода с URL — guard в рендере вместо эффекта.
  const [prevCurrentSearch, setPrevCurrentSearch] = useState(currentSearch);
  if (prevCurrentSearch !== currentSearch) {
    setPrevCurrentSearch(currentSearch);
    setSearchInput(currentSearch);
  }

  useEffect(() => {
    const t = setTimeout(() => {
      if (searchInput !== currentSearch) {
        const next = new URLSearchParams(searchParams);
        if (searchInput) next.set('search', searchInput);
        else next.delete('search');
        setSearchParams(next, { replace: true });
      }
    }, 300);
    return () => clearTimeout(t);
  }, [searchInput]); // eslint-disable-line react-hooks/exhaustive-deps

  const setParam = (key: 'groupId' | 'configurationId', val: string) => {
    const next = new URLSearchParams(searchParams);
    if (val) next.set(key, val);
    else next.delete(key);
    // «Включая подгруппы» относится к конкретному узлу: при смене группы флаг снимаем,
    // иначе он молча распространялся бы на другую ветку дерева.
    if (key === 'groupId') next.delete('subgroups');
    setSearchParams(next, { replace: true });
  };

  /** «Включая подгруппы»: фильтр по узлу и всему его поддереву (дерево групп). */
  const setIncludeDescendants = (enabled: boolean) => {
    const next = new URLSearchParams(searchParams);
    if (enabled) next.set('subgroups', '1');
    else next.delete('subgroups');
    setSearchParams(next, { replace: true });
  };

  /** Фильтр по результату оценки соответствия (B1.1): OK | VIOLATION | UNKNOWN. */
  const setComplianceParam = (val: string) => {
    const next = new URLSearchParams(searchParams);
    if (val) next.set('compliance', val);
    else next.delete('compliance');
    setSearchParams(next, { replace: true });
  };

  const clearSearch = () => {
    setSearchInput('');
    const next = new URLSearchParams(searchParams);
    next.delete('search');
    setSearchParams(next, { replace: true });
  };

  /**
   * «Включая подгруппы» — только для конкретного узла: для «всех групп» и «без группы»
   * поддерево смысла не имеет (и сервер флаг в этих случаях игнорирует).
   */
  const includeDescendants =
    searchParams.get('subgroups') === '1' && !!currentGroupId && currentGroupId !== '__none__';

  const currentGroupName =
    currentGroupId === '__none__'
      ? 'Без группы'
      : (() => {
          const found = groups?.find((g) => g.id === currentGroupId);
          // Полный путь, а не только имя: в дереве «Sales Devices» есть в разных компаниях.
          return found ? groupPathLabel(found, groups) : undefined;
        })();

  const currentConfigName =
    currentConfigurationId === '__none__'
      ? 'Без конфигурации'
      : configurations?.find((c) => c.id === currentConfigurationId)?.name;

  const currentComplianceName =
    currentCompliance === 'VIOLATION'
      ? 'Нарушения'
      : currentCompliance === 'OK'
        ? 'Соответствует'
        : currentCompliance === 'UNKNOWN'
          ? 'Неизвестно'
          : undefined;

  const hasActiveFilters =
    !!currentGroupId || !!currentConfigurationId || !!currentSearch || !!currentCompliance;

  const resetAllFilters = () => {
    setSearchInput('');
    const next = new URLSearchParams(searchParams);
    next.delete('groupId');
    next.delete('configurationId');
    next.delete('search');
    next.delete('compliance');
    setSearchParams(next, { replace: true });
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Устройства</h1>
          <p className="mt-2 text-sm text-gray-600">
            Просмотр и управление подключенными устройствами
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            onClick={() => setImportOpen(true)}
            className="bg-surface border border-border-strong hover:bg-gray-50 text-gray-700 rounded-lg px-4 py-2.5 font-medium transition-colors flex items-center justify-center whitespace-nowrap"
          >
            <Upload className="w-5 h-5 mr-2" />
            Импорт
          </button>
          <button
            onClick={() => setCreateOpen(true)}
            className="bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center justify-center whitespace-nowrap"
          >
            <Plus className="w-5 h-5 mr-2" />
            Добавить устройство
          </button>
        </div>
      </div>

      {/* Панель фильтров: поиск + группа + конфигурация */}
      <div className="mb-4 flex flex-wrap items-center gap-3">
        {/* Поиск */}
        <div className="relative flex-1 min-w-[240px] max-w-md">
          <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
          <input
            type="text"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            placeholder="Поиск по названию, ID, модели…"
            className="w-full pl-10 pr-9 py-2 border border-border rounded-lg bg-surface text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500"
          />
          {searchInput && (
            <button
              onClick={clearSearch}
              className="absolute right-2 top-1/2 -translate-y-1/2 p-1 rounded hover:bg-gray-100 text-gray-400"
              title="Очистить поиск"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          )}
        </div>

        {/* Группа */}
        <div className="flex items-center gap-2">
          <Layers className="w-4 h-4 text-gray-400" />
          <select
            value={currentGroupId}
            onChange={(e) => setParam('groupId', e.target.value)}
            className="px-3 py-2 border border-border rounded-lg bg-surface text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500"
          >
            <option value="">Все группы</option>
            <option value="__none__">— Без группы —</option>
            {flattenGroupTree(groups ?? []).map(({ group: g, depth }) => (
              <option key={g.id} value={g.id}>
                {/* Порядок дерева + путь: в нативном <select> иначе иерархию не видно. */}
                {'\u00A0\u00A0'.repeat(depth)}
                {depth === 0 ? g.name : groupPathLabel(g, groups ?? [])} ({g.deviceCount ?? 0})
              </option>
            ))}
          </select>
          {currentGroupId && currentGroupId !== '__none__' && (
            <label className="text-xs text-gray-600 inline-flex items-center gap-1.5 whitespace-nowrap">
              <input
                type="checkbox"
                checked={includeDescendants}
                onChange={(e) => setIncludeDescendants(e.target.checked)}
                className="rounded border-border-strong"
              />
              включая подгруппы
            </label>
          )}
        </div>

        {/* Конфигурация */}
        <div className="flex items-center gap-2">
          <Settings2 className="w-4 h-4 text-gray-400" />
          <select
            value={currentConfigurationId}
            onChange={(e) => setParam('configurationId', e.target.value)}
            className="px-3 py-2 border border-border rounded-lg bg-surface text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500"
          >
            <option value="">Все конфигурации</option>
            <option value="__none__">— Без конфигурации —</option>
            {configurations?.map((c) => (
              <option key={c.id} value={c.id}>{c.name}</option>
            ))}
          </select>
        </div>

        {/* Соответствие политике (B1.1) */}
        <div className="flex items-center gap-2">
          <ShieldCheck className="w-4 h-4 text-gray-400" />
          <select
            value={currentCompliance}
            onChange={(e) => setComplianceParam(e.target.value)}
            className="px-3 py-2 border border-border rounded-lg bg-surface text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500"
          >
            <option value="">Любое соответствие</option>
            <option value="VIOLATION">Нарушения</option>
            <option value="OK">Соответствует</option>
            <option value="UNKNOWN">Неизвестно</option>
          </select>
        </div>

        {hasActiveFilters && (
          <button
            onClick={resetAllFilters}
            className="inline-flex items-center gap-1.5 px-3 py-2 text-xs text-red-600 dark:text-red-300 hover:text-red-800 dark:text-red-300 border border-red-200 dark:border-red-500/30 hover:border-red-400 rounded-lg font-medium transition-colors"
            title="Сбросить все фильтры"
          >
            <X className="w-3.5 h-3.5" />
            Сбросить фильтры
          </button>
        )}
      </div>

      {/* Активные фильтры (чипы) */}
      {(currentGroupName || currentConfigName || currentSearch || currentComplianceName) && (
        <div className="mb-3 flex flex-wrap items-center gap-2">
          {currentGroupName && (
            <div className="inline-flex items-center gap-1.5 px-3 py-1 bg-indigo-50 dark:bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 rounded-full text-xs font-medium">
              <span>Группа: {currentGroupName}</span>
              <button
                onClick={() => setParam('groupId', '')}
                className="hover:bg-indigo-100 dark:bg-indigo-500/15 rounded-full p-0.5"
              >
                <X className="w-3 h-3" />
              </button>
            </div>
          )}
          {currentConfigName && (
            <div className="inline-flex items-center gap-1.5 px-3 py-1 bg-emerald-50 dark:bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 rounded-full text-xs font-medium">
              <span>Конфигурация: {currentConfigName}</span>
              <button
                onClick={() => setParam('configurationId', '')}
                className="hover:bg-emerald-100 dark:bg-emerald-500/15 rounded-full p-0.5"
              >
                <X className="w-3 h-3" />
              </button>
            </div>
          )}
          {currentSearch && (
            <div className="inline-flex items-center gap-1.5 px-3 py-1 bg-gray-100 text-gray-700 rounded-full text-xs font-medium">
              <span>Поиск: «{currentSearch}»</span>
              <button
                onClick={clearSearch}
                className="hover:bg-gray-200 rounded-full p-0.5"
              >
                <X className="w-3 h-3" />
              </button>
            </div>
          )}
          {currentComplianceName && (
            <div className="inline-flex items-center gap-1.5 px-3 py-1 bg-amber-50 dark:bg-amber-500/10 text-amber-700 dark:text-amber-300 rounded-full text-xs font-medium">
              <span>Соответствие: {currentComplianceName}</span>
              <button
                onClick={() => setComplianceParam('')}
                className="hover:bg-amber-100 dark:bg-amber-500/15 rounded-full p-0.5"
                title="Снять фильтр"
              >
                <X className="w-3 h-3" />
              </button>
            </div>
          )}
        </div>
      )}

      {/* Карточка-обёртка без собственного `overflow`: прокрутку таблицы делает
          DevicesTable внутри (`.table-scroll`) — иначе горизонтальный скролл ломал бы
          и саму карточку, и её тень. */}
      <div className="bg-surface p-4 sm:p-6 rounded-xl shadow-sm border border-border">
        <DevicesTable
          groupId={currentGroupId}
          configurationId={currentConfigurationId}
          search={currentSearch}
          compliance={currentCompliance}
          includeDescendants={includeDescendants}
          onShowQr={setQrDevice} // <-- ПЕРЕДАЕМ ФУНКЦИЮ В ТАБЛИЦУ
        />
      </div>

      {createOpen && (
        <DeviceFormModal mode="create" onClose={() => setCreateOpen(false)} />
      )}

      {importOpen && (
        <ImportDevicesModal onClose={() => setImportOpen(false)} />
      )}

      {/* МОДАЛКА QR-КОДА */}
      {qrDevice && (
        <QrCodeModal 
          deviceId={qrDevice.id} 
          deviceName={qrDevice.name} 
          onClose={() => setQrDevice(null)} 
        />
      )}
    </div>
  );
}
