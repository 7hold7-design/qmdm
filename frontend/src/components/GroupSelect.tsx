import type { Group } from '../types';
import { flattenGroupTree, groupPathLabel } from '../utils/groupTree';

interface GroupSelectProps {
  /** Плоский список узлов (`GET /api/groups`) — дерево строится внутри. */
  groups: readonly Group[];
  /** Выбранный узел; `null`/`''` — «без группы». */
  value: string | null;
  onChange: (groupId: string | null) => void;
  /** Разрешить вариант «без группы» (устройство может быть вне структуры). */
  allowEmpty?: boolean;
  /** Текст пустого варианта. */
  emptyLabel?: string;
  id?: string;
  disabled?: boolean;
  className?: string;
  /** Необязательная подпись — по умолчанию вариант «без группы». */
  ariaLabel?: string;
}

/**
 * Выбор узла дерева групп (компании/проекта) — один компонент на все формы панели.
 *
 * <p><b>Почему нативный `<select>`, а не «красивое» дерево-меню.</b> Выбор группы нужен в формах
 * устройства, геозоны и push-сообщений. Самописный список с фокусом, клавиатурой и `Esc` — это
 * отдельная поверхность ошибок и доступности, а встроенный `<select>` уже даёт всё это на всех
 * платформах (в т.ч. мобильных, где открывается нативный пикер). Иерархия показывается
 * <b>порядком обхода дерева</b> и полным путём в подписи: «My Company / Acme / Sales Devices».
 *
 * <p>Варианты формируются `flattenGroupTree`: родитель всегда выше своих детей, узлы с потерянным
 * родителем показываются корнями (не исчезают из списка).
 */
export default function GroupSelect({
  groups,
  value,
  onChange,
  allowEmpty = true,
  emptyLabel = '— без группы —',
  id,
  disabled = false,
  className,
  ariaLabel,
}: GroupSelectProps) {
  const nodes = flattenGroupTree(groups);
  const selectClass =
    className ??
    'w-full px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-500';

  return (
    <select
      id={id}
      value={value ?? ''}
      disabled={disabled}
      aria-label={ariaLabel}
      onChange={(e) => onChange(e.target.value || null)}
      className={selectClass}
    >
      {allowEmpty && <option value="">{emptyLabel}</option>}
      {nodes.map(({ group, depth }) => (
        <option key={group.id} value={group.id}>
          {/* Отступ — неразрывными пробелами: в нативном <select> иначе иерархию не показать. */}
          {'\u00A0\u00A0'.repeat(depth)}
          {depth === 0 ? group.name : groupPathLabel(group, groups)}
        </option>
      ))}
    </select>
  );
}
