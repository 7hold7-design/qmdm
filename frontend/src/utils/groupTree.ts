import type { Group } from '../types';

/**
 * Узел дерева групп для панели: группа + её место в дереве.
 *
 * <p>Дерево строится на клиенте из плоского списка (`GET /api/groups`): узлов десятки,
 * а отдельные «дерево-эндпоинты» усложнили бы контракт без пользы.
 */
export interface GroupTreeNode {
  group: Group;
  /** Глубина: корень — 0. */
  depth: number;
  /** Есть ли подгруппы (для стрелки раскрытия). */
  hasChildren: boolean;
}

/** Дети по родителю; ключ `null` — корневые узлы. */
export function childrenByParent(groups: readonly Group[]): Map<string | null, Group[]> {
  const index = new Map<string | null, Group[]>();
  for (const group of groups) {
    const key = group.parentId ?? null;
    const list = index.get(key);
    if (list) list.push(group);
    else index.set(key, [group]);
  }
  return index;
}

/**
 * Плоский список «глубина-первым» (родитель раньше детей) — порядок отображения в таблице
 * и в селекте. Обход защищён от циклов: узел попадает в результат один раз.
 */
export function flattenGroupTree(groups: readonly Group[]): GroupTreeNode[] {
  const index = childrenByParent(groups);
  const byId = new Map(groups.map((g) => [g.id, g]));
  const visited = new Set<string>();
  const result: GroupTreeNode[] = [];

  const walk = (parentId: string | null, depth: number): void => {
    for (const group of index.get(parentId) ?? []) {
      if (visited.has(group.id)) continue;
      visited.add(group.id);
      const children = index.get(group.id) ?? [];
      result.push({ group, depth, hasChildren: children.length > 0 });
      walk(group.id, depth + 1);
    }
  };

  walk(null, 0);

  // Узлы, потерявшие родителя (битый parentId) — показываем корнями, а не теряем:
  // администратор должен увидеть «висящий» узел и починить его, а не гадать, куда он делся.
  for (const group of groups) {
    if (!visited.has(group.id) && !(group.parentId && byId.has(group.parentId))) {
      visited.add(group.id);
      result.push({ group, depth: 0, hasChildren: (index.get(group.id) ?? []).length > 0 });
      walk(group.id, 1);
    }
  }
  return result;
}

/** Имена пути: сервер уже отдаёт `path`, иначе идём по родителям (для старых ответов). */
export function groupPathNames(group: Group, groups?: readonly Group[]): string[] {
  if (group.path && group.path.length > 0) return group.path;
  if (!groups) return [group.name];
  const byId = new Map(groups.map((g) => [g.id, g]));
  const names: string[] = [];
  const visited = new Set<string>();
  let current: Group | undefined = group;
  while (current && !visited.has(current.id)) {
    visited.add(current.id);
    names.unshift(current.name);
    current = current.parentId ? byId.get(current.parentId) : undefined;
  }
  return names;
}

/** Метка узла для селектов и подсказок: полный путь от корня. */
export function groupPathLabel(group: Group, groups?: readonly Group[]): string {
  return groupPathNames(group, groups).join(' / ');
}

/** id узла и всех его потомков. */
export function subtreeIds(groups: readonly Group[], id: string): Set<string> {
  const index = childrenByParent(groups);
  const result = new Set<string>();
  const walk = (current: string): void => {
    if (result.has(current)) return;
    result.add(current);
    for (const child of index.get(current) ?? []) walk(child.id);
  };
  walk(id);
  return result;
}

/**
 * Куда узел можно перенести: все узлы, кроме него самого и его потомков
 * (иначе получился бы цикл — сервер такую операцию отклонит 400, но панель не должна
 * предлагать заведомо невозможный выбор).
 *
 * @param id перемещаемый узел; `null` — создание нового (кандидаты — все узлы)
 */
export function parentCandidates(groups: readonly Group[], id: string | null): Group[] {
  if (id === null) return flattenGroupTree(groups).map((node) => node.group);
  const forbidden = subtreeIds(groups, id);
  return flattenGroupTree(groups)
    .map((node) => node.group)
    .filter((group) => !forbidden.has(group.id));
}
