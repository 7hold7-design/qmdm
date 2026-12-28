import { useMemo, useState } from 'react';
import { useNavigate } from 'react-router';
import { useConfigurations, useDeleteConfiguration, useDuplicateConfiguration } from '../api/configurations';
import { Plus, Edit, Trash2, Settings, Package, Search, X, Copy } from 'lucide-react';
import { DuplicateConfigurationDialog } from '../components/configuration/DuplicateConfigurationDialog';
import toast from 'react-hot-toast';

export default function Configurations() {
  const navigate = useNavigate();
  const { data: configurations, isLoading, error } = useConfigurations();
  const deleteMutation = useDeleteConfiguration();
  const duplicateMutation = useDuplicateConfiguration();

  /** Строка поиска по названию/описанию конфигурации. */
  const [search, setSearch] = useState('');

  /** Клонирование: источник, выбранный для копирования (`null` — окно закрыто). */
  const [duplicateFrom, setDuplicateFrom] = useState<{ id: string; name: string } | null>(null);
  const [duplicating, setDuplicating] = useState(false);

  const handleDuplicateSubmit = async (name: string) => {
    if (!duplicateFrom || duplicating) return;
    setDuplicating(true);
    try {
      const created = await duplicateMutation.mutateAsync({ id: duplicateFrom.id, name });
      toast.success(`Создана копия: ${created.name}`);
      setDuplicateFrom(null);
      navigate(`/configurations/${created.id}`);
    } catch {
      toast.error('Не удалось клонировать конфигурацию');
    } finally {
      setDuplicating(false);
    }
  };

  const query = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      (configurations ?? []).filter(
        (c) =>
          !query ||
          c.name.toLowerCase().includes(query) ||
          (c.description ?? '').toLowerCase().includes(query),
      ),
    [configurations, query],
  );

  const handleDelete = async (id: string) => {
    if (window.confirm('Вы уверены, что хотите удалить эту конфигурацию?')) {
      try {
        await deleteMutation.mutateAsync(id);
        toast.success('Конфигурация удалена');
      } catch {
        toast.error('Ошибка при удалении');
      }
    }
  };

  // Стилизованный лоадер, как в ConfigurationForm
  if (isLoading) {
    return (
      <div className="flex justify-center items-center p-20 h-64">
        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-indigo-600"></div>
        <span className="ml-3 text-gray-500">Загрузка...</span>
      </div>
    );
  }

  if (error) {
    return (
      <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
        <div className="bg-red-50 dark:bg-red-500/10 border border-red-100 dark:border-red-500/20 text-red-700 dark:text-red-300 px-6 py-4 rounded-xl">
          Ошибка загрузки конфигураций
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      {/* Заголовок страницы */}
      <div className="mb-8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Конфигурации</h1>
          <p className="mt-2 text-sm text-gray-600">Список профилей для настройки устройств</p>
        </div>
        <button
          onClick={() => navigate('/configurations/new')}
          className="bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center justify-center whitespace-nowrap"
        >
          <Plus className="w-5 h-5 mr-2" />
          Создать конфигурацию
        </button>
      </div>

      {/* Таблица */}
      <div className="bg-surface p-6 rounded-xl shadow-sm border border-border overflow-hidden">
        {/* Поиск по названию/описанию (гайд `forms`: управление поиском — в landmark role="search"). */}
        <div role="search" className="mb-4 max-w-md">
          <div className="relative">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" aria-hidden="true" />
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Поиск по названию или описанию…"
              aria-label="Поиск конфигураций"
              autoComplete="off"
              spellCheck={false}
              className="w-full pl-10 pr-9 py-2 border border-border-strong rounded-lg bg-surface text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500"
            />
            {search && (
              <button
                type="button"
                onClick={() => setSearch('')}
                aria-label="Очистить поиск"
                className="absolute right-2 top-1/2 -translate-y-1/2 p-1 rounded hover:bg-gray-100 text-gray-400"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
        </div>
        
        {(!configurations || configurations.length === 0) ? (
          /* Красивое пустое состояние */
          <div className="py-16 text-center">
            <div className="mx-auto w-12 h-12 bg-gray-100 rounded-xl flex items-center justify-center mb-4">
              <Package className="w-6 h-6 text-gray-400" />
            </div>
            <h3 className="text-sm font-semibold text-gray-800 mb-1">Список пуст</h3>
            <p className="text-sm text-gray-500 mb-4">У вас пока нет сохраненных конфигураций.</p>
            <button 
              onClick={() => navigate('/configurations/new')}
              className="text-indigo-600 dark:text-indigo-300 hover:text-indigo-800 dark:text-indigo-300 font-medium text-sm transition-colors"
            >
              Создать первую конфигурацию →
            </button>
          </div>
        ) : filtered.length === 0 ? (
          /* Ничего не найдено по введённому запросу */
          <div className="py-16 text-center">
            <div className="mx-auto w-12 h-12 bg-gray-100 rounded-xl flex items-center justify-center mb-4">
              <Search className="w-6 h-6 text-gray-400" />
            </div>
            <h3 className="text-sm font-semibold text-gray-800 mb-1">Ничего не найдено</h3>
            <p className="text-sm text-gray-500 mb-4">Попробуйте изменить запрос.</p>
            <button
              type="button"
              onClick={() => setSearch('')}
              className="text-indigo-600 dark:text-indigo-300 hover:text-indigo-800 dark:text-indigo-300 font-medium text-sm transition-colors"
            >
              Сбросить поиск →
            </button>
          </div>
        ) : (
          /* `.table-scroll` — горизонтальная прокрутка внутри контейнера: страница
             не переполняется на узком экране (WCAG 1.4.10, гайд `responsive-table`). */
          <div
            className="bg-surface shadow-sm rounded-lg rt-wrap"
            tabIndex={0}
            role="region"
            aria-label="Таблица конфигураций"
          >
                          <div className="rt-scroll">
<table className="rt min-w-full divide-y divide-border">
              <caption className="sr-only">Таблица конфигураций</caption>
              <thead className="bg-gray-50">
                <tr>
                  <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    Название
                  </th>
                  <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    Описание
                  </th>
                  <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    Дата создания
                  </th>
                  <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    Действия
                  </th>
                </tr>
              </thead>
              <tbody className="bg-surface divide-y divide-border">
                {filtered.map((config) => (
                  <tr 
                    key={config.id} 
                    className="group hover:bg-gray-50/50 transition-colors duration-150"
                  >
                    <td data-label="Название" className="px-6 py-4 whitespace-nowrap">
                      <div className="flex items-center">
                        <div className="flex-shrink-0 w-8 h-8 bg-indigo-50 dark:bg-indigo-500/10 rounded-lg flex items-center justify-center group-hover:bg-indigo-100 dark:bg-indigo-500/15 transition-colors">
                          <Settings className="h-5 w-5 text-indigo-600 dark:text-indigo-300" />
                        </div>
                        <span className="ml-3 text-sm font-medium text-gray-900">{config.name}</span>
                      </div>
                    </td>
                    <td data-label="Описание" className="px-6 py-4 text-sm text-gray-500 max-w-xs">
                      <span className="block truncate">
                        {config.description || <span className="italic text-gray-400">Без описания</span>}
                      </span>
                    </td>
                    <td data-label="Дата создания" className="px-6 py-4 text-sm text-gray-500 whitespace-nowrap">
                      {config.createdAt 
                        ? new Date(config.createdAt).toLocaleDateString('ru-RU', {
                            day: 'numeric',
                            month: 'long',
                            year: 'numeric'
                          })
                        : '—'
                      }
                    </td>
                    <td className="px-6 py-4 text-sm text-gray-500 whitespace-nowrap text-right rt-actions">
                      {/* «Компромиссный режим» иконок действий: в покое группа приглушена
                          (класс `row-actions`), при наведении на строку / фокусе в ней — 100 %. */}
                      <div className="row-actions flex items-center justify-end gap-1">
                        <button
                          onClick={() => navigate(`/configurations/${config.id}`)}
                          title="Редактировать"
                          aria-label={`Редактировать ${config.name}`}
                          className="row-action row-action-edit touch-target"
                        >
                          <Edit className="w-4 h-4" />
                        </button>
                        <button
                          onClick={() => setDuplicateFrom({ id: config.id, name: config.name })}
                          title="Клонировать"
                          aria-label={`Клонировать ${config.name}`}
                          className="row-action row-action-edit touch-target"
                        >
                          <Copy className="w-4 h-4" />
                        </button>
                        <button
                          onClick={() => handleDelete(config.id)}
                          title="Удалить"
                          aria-label={`Удалить ${config.name}`}
                          className="row-action row-action-delete touch-target"
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
              </div>
          </div>
        )}
      </div>

      {/* Клонирование конфигурации: независимая копия без переноса устройств.
          `key` по id источника пересоздаёт окно (и сбрасывает имя копии) для каждой конфигурации. */}
      {duplicateFrom && (
        <DuplicateConfigurationDialog
          key={duplicateFrom.id}
          sourceName={duplicateFrom.name}
          submitting={duplicating}
          onCancel={() => { if (!duplicating) setDuplicateFrom(null); }}
          onConfirm={handleDuplicateSubmit}
        />
      )}
    </div>
  );
}
