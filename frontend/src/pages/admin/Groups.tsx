import { useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import {
  Building2,
  ChevronRight,
  Download,
  Edit2,
  FolderInput,
  FolderPlus,
  Layers,
  ListTree,
  Plus,
  QrCode,
  Search,
  Settings2,
  ShieldAlert,
  Trash2,
  Upload,
  Users,
  X,
} from 'lucide-react';
import toast from 'react-hot-toast';
import { useAuth } from '../../contexts/auth';
import {
  useCreateGroup,
  useDeleteGroup,
  useExportGroups,
  useGroups,
  useImportGroups,
  useMoveGroup,
  useUpdateGroup,
} from '../../api/groups';
import { useConfigurations } from '../../api/configurations';
import GroupFormDialog from '../../components/groups/GroupFormDialog';
import MoveGroupDialog from '../../components/groups/MoveGroupDialog';
import DeleteGroupDialog from '../../components/groups/DeleteGroupDialog';
import GroupProfilesDialog from '../../components/groups/GroupProfilesDialog';
import type { Group, GroupRequest } from '../../types';
import { flattenGroupTree, groupPathLabel } from '../../utils/groupTree';
import { getApiErrorMessage } from '../../utils/apiError';
import Collapsible from '../../components/ui/Collapsible';

const ROW_BTN_CLS = 'row-action row-action-menu touch-target';

interface GroupRowProps {
  group: Group;
  depth: number;
  hasChildren: boolean;
  collapsed: boolean;
  canWrite: boolean;
  onToggle: (id: string) => void;
  onAddChild: (parent: Group) => void;
  onEdit: (group: Group) => void;
  onMove: (group: Group) => void;
  onDelete: (group: Group) => void;
  /** Профили узла (наследуются поддеревом) — доступно всем ролям: наследование нужно и для чтения. */
  onProfiles: (group: Group) => void;
  /** QR-код развёртывания для группы — доступно всем ролям (данные не секретны). */
  onQr: (group: Group) => void;
}

/**
 * Строка узла дерева: раскрытие, путь, счётчики и действия.
 *
 * <p>Раскрытие — кнопка с `aria-expanded` и `aria-label` (не `<details>`): в строке нужен
 * блок действий, а вложенные интерактивные элементы внутри `<summary>` заставляют гасить
 * всплытие клика, чтобы строка не сворачивалась при нажатии «изменить». Кнопка с
 * `aria-expanded` — рекомендованный ARIA-паттерн для деревьев и работает с клавиатуры.
 */
function GroupRow({
  group,
  depth,
  hasChildren,
  collapsed,
  canWrite,
  onToggle,
  onAddChild,
  onEdit,
  onMove,
  onDelete,
  onProfiles,
  onQr,
}: GroupRowProps) {
  const path = groupPathLabel(group);
  const isCompany = depth === 0;
  // Непустой узел сервер не удаляет (409). Панель говорит об этом ДО клика: кнопка выглядит
  // неактивной и подсказывает, что сделать, — иначе отказ читается как «кнопка не работает».
  const deleteBlocked = (group.children?.length ?? 0) > 0 || (group.deviceCount ?? 0) > 0;
  return (
    <div
      className="flex items-center gap-2 px-3 py-2 border-b border-border hover:bg-gray-50/50 last:border-b-0"
      style={{ paddingLeft: 12 + depth * 20 }}
    >
      {hasChildren ? (
        <button
          type="button"
          onClick={() => onToggle(group.id)}
          aria-expanded={!collapsed}
          aria-label={collapsed ? `Развернуть «${group.name}»` : `Свернуть «${group.name}»`}
          className="p-1 rounded hover:bg-gray-200 text-gray-500"
        >
          <ChevronRight className={`w-4 h-4 transition-transform ${collapsed ? '' : 'rotate-90'}`} />
        </button>
      ) : (
        <span className="w-6" aria-hidden="true" />
      )}

      <span className="w-4 h-4 rounded-full shrink-0" style={{ backgroundColor: group.color ?? '#cbd5e1' }} />

      <div className="min-w-0 flex-1">
        <div className="flex items-center gap-2">
          {isCompany ? (
            <Building2 className="w-4 h-4 text-indigo-500 dark:text-indigo-400 shrink-0" aria-hidden="true" />
          ) : (
            <Layers className="w-4 h-4 text-gray-400 shrink-0" aria-hidden="true" />
          )}
          <span className="font-medium text-gray-900 truncate">{group.name}</span>
          {isCompany && (
            <span className="text-[11px] px-1.5 py-0.5 rounded bg-indigo-50 dark:bg-indigo-500/10 text-indigo-600 dark:text-indigo-300">компания</span>
          )}
          {group.defaultConfigurationName && (
            <span
              className="text-[11px] px-1.5 py-0.5 rounded bg-emerald-50 dark:bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 inline-flex items-center gap-1"
              title="Конфигурация по умолчанию для устройств, разворачиваемых в этот узел"
            >
              <Settings2 className="w-3 h-3" aria-hidden="true" />
              {group.defaultConfigurationName}
            </span>
          )}
        </div>
        <div className="text-xs text-gray-500 truncate" title={path}>
          {isCompany ? group.description ?? '—' : path}
        </div>
      </div>

      <span
        className="text-xs text-gray-600 inline-flex items-center gap-1"
        title="Устройств в узле / в узле и подгруппах"
      >
        <Users className="w-3.5 h-3.5" aria-hidden="true" />
        {group.deviceCount ?? 0}
        {(group.subtreeDeviceCount ?? 0) !== (group.deviceCount ?? 0) && (
          <span className="text-gray-400">({group.subtreeDeviceCount ?? 0} с подгруппами)</span>
        )}
      </span>

      {canWrite && (
        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={() => onAddChild(group)}
            className={ROW_BTN_CLS}
            title="Добавить подгруппу"
            aria-label={`Добавить подгруппу в «${group.name}»`}
          >
            <FolderPlus className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => onEdit(group)}
            className="row-action row-action-edit touch-target"
            title="Изменить"
            aria-label={`Изменить «${group.name}»`}
          >
            <Edit2 className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => onMove(group)}
            className={ROW_BTN_CLS}
            title="Переместить"
            aria-label={`Переместить «${group.name}»`}
          >
            <FolderInput className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => onDelete(group)}
            disabled={deleteBlocked}
            className={
              deleteBlocked
                ? 'p-1.5 rounded text-gray-300 cursor-not-allowed'
                : 'p-1.5 rounded hover:bg-red-50 dark:bg-red-500/10 text-red-500 dark:text-red-400'
            }
            title={
              deleteBlocked
                ? 'В узле есть подгруппы или устройства — сначала перенесите их в другой узел'
                : 'Удалить'
            }
            aria-label={`Удалить «${group.name}»`}
          >
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      )}
      {/* Профили узла: видны всем ролям — наследование нужно понимать и без права записи. */}
      <button
        type="button"
        onClick={() => onProfiles(group)}
        className={ROW_BTN_CLS}
        title="Профили узла (наследуются поддеревом)"
        aria-label={`Профили узла «${group.name}»`}
      >
        <ListTree className="w-4 h-4" />
      </button>
      {/* Генератор QR-кода для узла: виден всем ролям — данные не секретны. */}
      <button
        type="button"
        onClick={() => onQr(group)}
        className={ROW_BTN_CLS}
        title="Сгенерировать QR-код для группы"
        aria-label={`Сгенерировать QR-код для «${group.name}»`}
      >
        <QrCode className="w-4 h-4" />
      </button>
    </div>
  );
}

/**
 * Группы — дерево компаний и проектов.
 *
 * <p><b>Что видит администратор.</b> Компании верхнего уровня, внутри — проекты и подгруппы
 * (пример: `My Company → Management Devices / Sales Devices / Warehouse Devices`). У каждого узла:
 * раскрытие, путь, счётчики «в узле / с подгруппами», конфигурация по умолчанию и действия
 * «добавить подгруппу», «изменить», «переместить», «удалить».
 *
 * <p><b>Почему фильтр на клиенте.</b> Сервер отдаёт плоский список (узлов десятки), а поиск по
 * дереву нельзя делать «в отрыве»: если оставить только совпавшие узлы, они потеряют родителей.
 * Поэтому поиск выполняется здесь, а предки совпадений остаются видимыми для контекста.
 *
 * <p><b>Права.</b> Структурные изменения — только `ROLE_ADMIN` (сервер проверяет это повторно:
 * перемещение узла меняет области действия геозон и массовых операций). Остальным ролям дерево
 * доступно для чтения и фильтрации устройств.
 */
export default function Groups() {
  const { user } = useAuth();
  /** Переход к конструктору QR-кода для выбранного узла (раздел «Администрирование»). */
  const navigate = useNavigate();
  const isAdmin = user?.roles?.includes('ROLE_ADMIN') ?? false;
  /**
   * Профили узлов меняют настройки поддерева — сервер разрешает это ADMIN и OPERATOR
   * (`hasAnyRole('ADMIN','OPERATOR')`). Структурные операции дерева при этом остаются ADMIN-only.
   */
  const canEditProfiles = Boolean(
    user?.roles?.some((role) => role === 'ROLE_ADMIN' || role === 'ROLE_OPERATOR'),
  );

  const [search, setSearch] = useState('');
  const [collapsed, setCollapsed] = useState<ReadonlySet<string>>(() => new Set<string>());
  const [formState, setFormState] = useState<{
    mode: 'create' | 'edit';
    group: Group | null;
    parent: Group | null;
  } | null>(null);
  const [moveTarget, setMoveTarget] = useState<Group | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<Group | null>(null);
  /** Узел, для которого открыт список профилей (наследуются поддеревом). */
  const [profilesTarget, setProfilesTarget] = useState<Group | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  const { data: groups = [], isLoading } = useGroups();
  const { data: configurations = [] } = useConfigurations();
  const createMut = useCreateGroup();
  const updateMut = useUpdateGroup();
  const moveMut = useMoveGroup();
  const deleteMut = useDeleteGroup();
  const exportMut = useExportGroups();
  const importMut = useImportGroups();

  const query = search.trim().toLowerCase();

  /** Порядок строк: дерево, из которого скрыты потомки свёрнутых узлов (и не попавшие в поиск). */
  const visibleNodes = useMemo(() => {
    const all = flattenGroupTree(groups);
    let matched: Set<string> | null = null;
    if (query) {
      const byId = new Map(groups.map((group) => [group.id, group]));
      matched = new Set<string>();
      for (const group of groups) {
        const haystack = `${group.name} ${group.description ?? ''}`.toLowerCase();
        if (!haystack.includes(query)) continue;
        matched.add(group.id);
        // Предки совпадения остаются в списке: иначе узел «висит» без компании.
        let parentId = group.parentId ?? null;
        while (parentId && !matched.has(parentId)) {
          matched.add(parentId);
          parentId = byId.get(parentId)?.parentId ?? null;
        }
      }
    }

    const result: ReturnType<typeof flattenGroupTree> = [];
    let hideDeeperThan = -1;
    for (const node of all) {
      if (hideDeeperThan >= 0 && node.depth > hideDeeperThan) continue;
      hideDeeperThan = -1;
      if (matched && !matched.has(node.group.id)) continue;
      result.push(node);
      // При поиске дерево раскрывается принудительно — иначе совпадение могло бы остаться скрытым.
      if (!query && collapsed.has(node.group.id)) hideDeeperThan = node.depth;
    }
    return result;
  }, [groups, collapsed, query]);

  const toggleCollapse = (id: string) => {
    setCollapsed((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const handleFormSubmit = async (data: GroupRequest) => {
    try {
      if (formState?.mode === 'edit' && formState.group) {
        await updateMut.mutateAsync({ id: formState.group.id, data });
        toast.success('Узел обновлён');
      } else {
        await createMut.mutateAsync(data);
        toast.success(data.parentId ? 'Подгруппа создана' : 'Компания создана');
      }
      setFormState(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка сохранения'));
    }
  };

  const handleMove = async (parentId: string | null) => {
    if (!moveTarget) return;
    try {
      await moveMut.mutateAsync({ id: moveTarget.id, parentId });
      toast.success(parentId ? 'Узел перемещён' : 'Узел перенесён в корень');
      setMoveTarget(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка перемещения'));
    }
  };

  const handleDelete = async () => {
    if (!deleteTarget) return;
    try {
      await deleteMut.mutateAsync(deleteTarget.id);
      toast.success('Узел удалён');
      setDeleteTarget(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка удаления'));
    }
  };

  const handleExport = async () => {
    try {
      const data = await exportMut.mutateAsync();
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `groups-${new Date().toISOString().slice(0, 10)}.json`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      toast.success(`Экспортировано узлов: ${data.length}`);
    } catch {
      toast.error('Ошибка экспорта');
    }
  };

  const handleImportFile = async (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    if (!file) return;
    event.target.value = '';
    try {
      const parsed: unknown = JSON.parse(await file.text());
      if (!Array.isArray(parsed)) {
        toast.error('Ожидается JSON-массив групп');
        return;
      }
      const res = await importMut.mutateAsync(parsed as GroupRequest[]);
      toast.success(
        `Импорт: +${res.imported} новых, ${res.updated} обновлено, ${res.skipped} пропущено` +
          (res.unresolved ? `, ${res.unresolved} без родителя (проверьте файл)` : '')
      );
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка импорта (проверьте JSON)'));
    }
  };

  const saving = createMut.isPending || updateMut.isPending;

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      {/* Заголовок раздела — как в журналах панели («Журнал аудита», «Оповещения»): единый вид. */}
      <div className="flex flex-wrap items-center justify-between gap-4 mb-8">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Компании и группы</h1>
          <p className="mt-2 text-sm text-gray-600">
            Дерево организаций и проектов: устройства привязаны к узлам, фильтры и массовые операции — по узлу
            или по всему поддереву.
          </p>
        </div>
        {isAdmin && (
          <button
            type="button"
            onClick={() => setFormState({ mode: 'create', group: null, parent: null })}
            className="inline-flex items-center px-4 py-2.5 gradient-primary text-white rounded-lg hover:opacity-90 text-sm font-medium shrink-0"
          >
            <Plus className="w-4 h-4 mr-2" /> Добавить компанию
          </button>
        )}
      </div>

      {!isAdmin && (
        <p className="mb-6 text-xs text-amber-800 dark:text-amber-300 bg-amber-50 dark:bg-amber-500/10 border border-amber-100 dark:border-amber-500/20 rounded-lg px-3 py-2">
          Структуру дерева меняет только администратор: здесь доступны просмотр и фильтрация устройств по узлам.
        </p>
      )}

      {/* Панель инструментов: поиск и экспорт/импорт (сворачивается). */}
      <Collapsible title="Поиск и экспорт" icon={Search} persistKey="groups-tools" className="mb-6" defaultOpen>
        <div className="flex flex-wrap items-center gap-3">
          <div className="relative flex-1 min-w-[220px]">
            <Search className="w-4 h-4 text-gray-400 absolute left-3 top-1/2 -translate-y-1/2" aria-hidden="true" />
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Поиск по названию"
              aria-label="Поиск по дереву групп"
              className="w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm pl-9 pr-8 py-2.5"
            />
            {search && (
              <button
                type="button"
                onClick={() => setSearch('')}
                aria-label="Очистить поиск"
                className="absolute right-2 top-1/2 -translate-y-1/2 p-0.5 rounded hover:bg-gray-100"
              >
                <X className="w-3.5 h-3.5 text-gray-400" />
              </button>
            )}
          </div>
          <button
            type="button"
            onClick={handleExport}
            className="px-4 py-2.5 text-sm border border-border rounded-lg hover:bg-gray-50 inline-flex items-center gap-1.5"
          >
            <Download className="w-4 h-4" /> Экспорт
          </button>
          {isAdmin && (
            <>
              <button
                type="button"
                onClick={() => fileRef.current?.click()}
                className="px-4 py-2.5 text-sm border border-border rounded-lg hover:bg-gray-50 inline-flex items-center gap-1.5"
              >
                <Upload className="w-4 h-4" /> Импорт
              </button>
              <input
                ref={fileRef}
                type="file"
                accept="application/json"
                className="hidden"
                onChange={handleImportFile}
              />
            </>
          )}
        </div>
      </Collapsible>

      <div className="bg-surface rounded-xl shadow-sm border border-border overflow-hidden">
        {isLoading ? (
          <div className="p-12 text-center text-gray-500">Загрузка...</div>
        ) : visibleNodes.length === 0 ? (
          <div className="p-12 text-center">
            <Building2 className="h-10 w-10 text-gray-300 mx-auto mb-3" aria-hidden="true" />
            <p className="text-gray-500">
              {query ? 'Ничего не найдено' : 'Дерево пустое — создайте первую компанию.'}
            </p>
          </div>
        ) : (
          visibleNodes.map(({ group, depth, hasChildren }) => (
            <GroupRow
              key={group.id}
              group={group}
              depth={depth}
              hasChildren={hasChildren}
              collapsed={collapsed.has(group.id)}
              canWrite={isAdmin}
              onToggle={toggleCollapse}
              onAddChild={(parent) => setFormState({ mode: 'create', group: null, parent })}
              onEdit={(target) => setFormState({ mode: 'edit', group: target, parent: null })}
              onMove={setMoveTarget}
              onDelete={setDeleteTarget}
              onProfiles={setProfilesTarget}
              onQr={(group) => navigate(`/admin/qr?groupId=${encodeURIComponent(group.id)}`)}
            />
          ))
        )}
      </div>

      <div className="mt-4 flex items-start space-x-2 text-xs text-gray-400">
        <ShieldAlert className="h-4 w-4 mt-0.5" />
        <span>
          Перемещение узла меняет область действия геозон и массовых операций. Структуру дерева изменяет только
          администратор.
        </span>
      </div>

      {formState && (
        <GroupFormDialog
          mode={formState.mode}
          group={formState.group}
          parent={formState.parent}
          groups={groups}
          configurations={configurations}
          saving={saving}
          onClose={() => setFormState(null)}
          onSubmit={handleFormSubmit}
        />
      )}
      {moveTarget && (
        <MoveGroupDialog
          group={moveTarget}
          groups={groups}
          saving={moveMut.isPending}
          onClose={() => setMoveTarget(null)}
          onSubmit={handleMove}
        />
      )}
      {deleteTarget && (
        <DeleteGroupDialog
          group={deleteTarget}
          saving={deleteMut.isPending}
          onClose={() => setDeleteTarget(null)}
          onConfirm={handleDelete}
        />
      )}
      {profilesTarget && (
        <GroupProfilesDialog
          group={profilesTarget}
          canWrite={canEditProfiles}
          onClose={() => setProfilesTarget(null)}
        />
      )}
    </div>
  );
}
