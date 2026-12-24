import { useEffect, useId, useRef, useState, type ButtonHTMLAttributes } from 'react';
import { Info, ShieldAlert, X } from 'lucide-react';
import { useModalDialog } from '../../hooks/useModalDialog';
import {
  SAMSUNG_BLOATWARE_GROUPS,
  SAMSUNG_PRESET_APPS,
  SAMSUNG_PRESET_DEFAULT_SELECTED,
  type SamsungPresetApp,
  type SamsungPresetTier,
} from './samsungBloatwarePreset';

/**
 * Подпись группы по уровню риска. Признак риска передаётся **текстом**, а не только цветом
 * (гайд `accessibility`: «не полагаться на цвет как единственный признак состояния»).
 */
const TIER_HINT: Record<SamsungPresetTier, string> = {
  1: 'безопасно: уже отключены на живом устройстве — можно применять сразу',
  2: 'рекомендуется: проверяйте One UI после сохранения',
  3: 'рискованно: влияет на функции устройства — проверяйте после сохранения',
};

/**
 * Диалог «Предустановленные приложения Samsung» — бэклог §11.1 `memory-bank/plan-samsung-debloat.md`.
 *
 * <p><b>Зачем.</b> Убрать предустановленное ПО Samsung из киоска можно только скрытием
 * (`DevicePolicyManager.setApplicationHidden`, V57): удалить системное приложение нельзя.
 * Искать 60+ пакетов в каталоге вручную бессмысленно — пресет даёт один список с группами.
 *
 * <p><b>Обратимость.</b> Пресет только **скрывает** отмеченное: приложение, снятое с отметки
 * «Скрыть» в таблице приложений, возвращается на устройство (политика не «залипает»).
 *
 * <p><b>Почему диалог без «светлого отката».</b> Случайный клик по фону не должен терять выбор
 * из десятков галочек (то же правило, что у подтверждений, — `04-security-mdm.md` §3).
 *
 * <p>Группы — нативные `<fieldset>`/`<legend>` (гайд `forms`): скринридер объявляет название
 * группы перед её контролами. Промежуточное состояние чекбокса группы задаётся свойством
 * `indeterminate` (гайд `checkbox`: атрибута для него не существует).
 */
export interface SamsungDebloatDialogProps {
  /** Пакеты, уже добавленные в конфигурацию: строка помечается «уже в конфигурации». */
  attachedPkgs: ReadonlySet<string>;
  /** Пакеты, которых нет в каталоге: при применении панель создаст их как системные. */
  missingPkgs: ReadonlySet<string>;
  /** Идёт создание приложений в каталоге — применение заблокировано. */
  busy: boolean;
  /** Применить выбор: скрыть выбранные приложения в конфигурации. */
  onApply: (selected: SamsungPresetApp[]) => void;
  /** Закрыть без применения. */
  onClose: () => void;
}

interface GroupToggleProps {
  /** Подпись чекбокса группы. */
  label: string;
  /** Всего пакетов в группе. */
  total: number;
  /** Сколько из них отмечено сейчас. */
  selectedCount: number;
  /** Отметить/снять всю группу. */
  onToggle: (checked: boolean) => void;
}

/** Чекбокс «вся группа»: `indeterminate`, когда отмечена только часть пакетов. */
function GroupToggle({ label, total, selectedCount, onToggle }: GroupToggleProps) {
  const ref = useRef<HTMLInputElement | null>(null);
  const allSelected = total > 0 && selectedCount === total;

  useEffect(() => {
    // Свойство DOM, а не атрибут: у `indeterminate` HTML-атрибута нет (гайд `checkbox`).
    if (ref.current) {
      ref.current.indeterminate = selectedCount > 0 && !allSelected;
    }
  }, [selectedCount, allSelected]);

  return (
    <label className="flex min-h-11 cursor-pointer items-center gap-2 text-sm text-gray-700">
      <input
        ref={ref}
        type="checkbox"
        checked={allSelected}
        onChange={(e) => onToggle(e.target.checked)}
        className="h-4 w-4 shrink-0 cursor-pointer rounded border-border-strong accent-indigo-600"
      />
      <span>{label}</span>
      <span className="text-xs text-gray-500">
        ({selectedCount}/{total})
      </span>
    </label>
  );
}

export default function SamsungDebloatDialog({
  attachedPkgs,
  missingPkgs,
  busy,
  onApply,
  onClose,
}: SamsungDebloatDialogProps) {
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose, true, false);

  /**
   * Тогглтипы («?» у каждого пункта) — нативные `popover="hint"`.
   *
   * <p>`aria-expanded` триггера держим в синхроне с состоянием поповера, как требует гайд
   * `tooltip` для кнопки, которая сама раскрывает подсказку. Слушатель — один на документ и
   * **в фазе перехвата**: событие `toggle` не всплывает, поэтому «обычный» слушатель на
   * `document` не сработал бы.
   */
  useEffect(() => {
    const target: EventTarget = document;
    const onToggle = (event: Event) => {
      const element = event.target;
      if (!(element instanceof HTMLElement) || !element.classList.contains('hint-popover')) {
        return;
      }
      const expanded = (event as Event & { newState?: string }).newState === 'open';
      document
        .querySelectorAll<HTMLButtonElement>(`button[popovertarget="${element.id}"]`)
        .forEach((trigger) => trigger.setAttribute('aria-expanded', String(expanded)));
    };
    target.addEventListener('toggle', onToggle, true);
    return () => target.removeEventListener('toggle', onToggle, true);
  }, []);

  const [selected, setSelected] = useState<ReadonlySet<string>>(
    // По умолчанию — безопасная группа: пакеты уже отключены на живом устройстве (план, §5).
    () => new Set(SAMSUNG_PRESET_DEFAULT_SELECTED),
  );

  const toggleOne = (pkg: string, checked: boolean) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (checked) next.add(pkg);
      else next.delete(pkg);
      return next;
    });
  };

  const toggleGroup = (pkgs: string[], checked: boolean) => {
    setSelected((prev) => {
      const next = new Set(prev);
      for (const pkg of pkgs) {
        if (checked) next.add(pkg);
        else next.delete(pkg);
      }
      return next;
    });
  };

  const chosen = SAMSUNG_PRESET_APPS.filter((app) => selected.has(app.pkg));
  const willCreate = chosen.filter(
    (app) => !attachedPkgs.has(app.pkg) && missingPkgs.has(app.pkg),
  ).length;

  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-3xl" aria-labelledby={titleId}>
      <div className="bg-surface rounded-2xl shadow-2xl max-h-[calc(100dvh-2rem)] flex flex-col">
        <div className="flex items-center justify-between gap-3 px-4 py-4 border-b border-border flex-shrink-0 sm:px-6">
          <div className="min-w-0">
            <h2 id={titleId} className="text-lg font-semibold text-gray-900">
              Предустановленные приложения Samsung
            </h2>
            <p className="text-xs text-gray-500 mt-0.5">
              Скрытие системных приложений под Device Owner — так их можно убрать из киоска
            </p>
          </div>
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            aria-label="Закрыть"
            className="touch-target p-1 hover:bg-gray-100 rounded flex-shrink-0"
          >
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <div className="flex-1 min-h-0 overflow-auto p-4 space-y-4 sm:p-6">
          <p className="flex gap-2 rounded-lg border border-border bg-gray-50 p-3 text-xs text-gray-600">
            <ShieldAlert
              className="h-4 w-4 shrink-0 mt-0.5 text-amber-600 dark:text-amber-400"
              aria-hidden
            />
            <span>
              Отмеченные приложения скрываются на устройстве и сохраняются вместе с конфигурацией.
              Политика обратима: снимите галочку «Скрыть» в таблице приложений — приложение
              вернётся. По умолчанию отмечены только безопасные приложения (проверены на живом
              устройстве); рискованные перечислены отдельными группами и не отмечены — они влияют
              на функции устройства (камера, поиск, лицо, обновления, доступность), поэтому
              применяйте их по частям и проверяйте устройство после сохранения.
            </span>
          </p>

          {SAMSUNG_BLOATWARE_GROUPS.map((group) => {
            const pkgs = group.apps.map((a) => a.pkg);
            const selectedCount = pkgs.filter((pkg) => selected.has(pkg)).length;
            const hintId = `${titleId}-hint-${group.id}`;
            return (
              <fieldset
                key={group.id}
                aria-describedby={hintId}
                className={`rounded-lg border p-3 ${
                  group.tier === 3 ? 'border-amber-300 dark:border-amber-500/40' : 'border-border'
                }`}
              >
                <legend className="px-1 text-sm font-semibold text-gray-900">{group.title}</legend>
                <div className="mb-1 flex flex-wrap items-center justify-between gap-2">
                  <GroupToggle
                    label="Отметить всю группу"
                    total={pkgs.length}
                    selectedCount={selectedCount}
                    onToggle={(checked) => toggleGroup(pkgs, checked)}
                  />
                  <span
                    id={hintId}
                    className={`text-xs ${
                      group.tier === 3 ? 'text-amber-700 dark:text-amber-300' : 'text-gray-500'
                    }`}
                  >
                    {TIER_HINT[group.tier]}
                  </span>
                </div>
                <div className="grid gap-0.5 sm:grid-cols-2">
                  {group.apps.map((app) => {
                    const noteId = `${titleId}-note-${app.pkg}`;
                    const hintId = `${titleId}-purpose-${app.pkg}`;
                    return (
                      <div
                        key={app.pkg}
                        className="flex min-h-11 items-start gap-1 rounded p-2 hover:bg-gray-50"
                      >
                        <label className="flex min-w-0 flex-1 cursor-pointer items-start gap-2">
                          <input
                            type="checkbox"
                            checked={selected.has(app.pkg)}
                            onChange={(e) => toggleOne(app.pkg, e.target.checked)}
                            aria-describedby={app.note ? noteId : undefined}
                            className="mt-0.5 h-4 w-4 shrink-0 cursor-pointer rounded border-border-strong accent-indigo-600"
                          />
                          <span className="min-w-0">
                            <span className="block text-sm text-gray-900">{app.name}</span>
                            <span className="block truncate text-xs text-gray-500">{app.pkg}</span>
                            {app.note && (
                              <span
                                id={noteId}
                                className="mt-0.5 block text-xs text-amber-700 dark:text-amber-300"
                              >
                                {app.note}
                              </span>
                            )}
                            {attachedPkgs.has(app.pkg) ? (
                              <span className="mt-0.5 block text-xs text-emerald-700 dark:text-emerald-300">
                                уже в конфигурации
                              </span>
                            ) : missingPkgs.has(app.pkg) ? (
                              <span className="mt-0.5 block text-xs text-gray-500">
                                будет создано в каталоге
                              </span>
                            ) : null}
                          </span>
                        </label>
                        {/*
                          Подсказка-тогглтип (гайд `tooltip`): у кнопки «?» есть видимый
                          affordance, она раскрывает назначение пакета, работает с клавиатуры и
                          на тач-экране. `popovertargetaction="show"` — чтобы клик не закрывал
                          уже открытую подсказку; `interestfor` (прогрессивное улучшение) —
                          наведение/фокус открывают её без клика там, где браузер это умеет
                          (атрибут новее типов React — отсюда локальный спред, см. §4.2 правил).
                        */}
                        <button
                          type="button"
                          popoverTarget={hintId}
                          popoverTargetAction="show"
                          aria-label={`Что это: ${app.name}`}
                          aria-expanded={false}
                          {...({ interestfor: hintId } as ButtonHTMLAttributes<HTMLButtonElement>)}
                          className="touch-target shrink-0 rounded p-1 text-gray-500 hover:bg-gray-100 hover:text-gray-700"
                        >
                          <Info className="h-4 w-4" aria-hidden />
                        </button>
                        <div id={hintId} popover="hint" role="tooltip" className="hint-popover">
                          {app.purpose}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </fieldset>
            );
          })}
        </div>

        <div className="flex flex-col gap-3 px-4 py-4 border-t border-border flex-shrink-0 sm:flex-row sm:items-center sm:justify-between sm:px-6">
          <p className="text-xs text-gray-500">
            Выбрано: {chosen.length} из {SAMSUNG_PRESET_APPS.length}.
            {willCreate > 0 ? ` В каталоге будет создано: ${willCreate}.` : ''} Изменения применятся
            к конфигурации и сохранятся кнопкой «Сохранить изменения».
          </p>
          <div className="flex items-center justify-end gap-3">
            <button
              type="button"
              onClick={() => dialogRef.current?.close()}
              className="px-4 py-2 border border-border-strong text-gray-700 rounded-lg font-medium hover:bg-gray-50"
            >
              Отмена
            </button>
            <button
              type="button"
              onClick={() => onApply(chosen)}
              disabled={busy || chosen.length === 0}
              className="px-4 py-2 bg-indigo-600 text-white rounded-lg font-medium hover:bg-indigo-700 disabled:opacity-60"
            >
              {busy ? 'Готовим…' : 'Скрыть выбранные'}
            </button>
          </div>
        </div>
      </div>
    </dialog>
  );
}
