import { useId } from 'react';
import { useModalDialog } from '../../hooks/useModalDialog';
import { useGroupProfiles, useProfiles, useSetGroupProfiles } from '../../api/profiles';
import ProfilePriorityEditor from '../profiles/ProfilePriorityEditor';
import type { Group } from '../../types';

interface GroupProfilesDialogProps {
  group: Group;
  /** Право записи: VIEWER видит наследование, но не меняет его. */
  canWrite: boolean;
  onClose: () => void;
}

/**
 * Профили узла дерева (SOTI-подобная модель).
 *
 * <p>Профиль, назначенный на узел, применяется ко всем устройствам узла <b>и его поддерева</b>,
 * перекрывая конфигурацию (и групповые профили родительских узлов — вложенный узел сильнее).
 * Нативный `<dialog>` (гайд `dialog`), без ручного focus-trap и обработчика `Esc`.
 */
export default function GroupProfilesDialog({ group, canWrite, onClose }: GroupProfilesDialogProps) {
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);
  const titleId = useId();
  const { data: assignments, isLoading } = useGroupProfiles(group.id);
  const { data: profiles } = useProfiles();
  const setGroupProfiles = useSetGroupProfiles();

  const assignedIds = (assignments ?? []).map((row) => row.profileId);

  return (
    <dialog ref={dialogRef} aria-labelledby={titleId} className="modal-dialog is-card max-w-2xl w-full">
      <h2 id={titleId} className="text-lg font-semibold text-gray-900 dark:text-gray-100">
        Профили узла «{group.name}»
      </h2>
      <p className="mt-1 text-sm text-gray-600 dark:text-gray-300">
        Наследуются всеми устройствами узла и его подгрупп. Профиль имеет приоритет над
        конфигурацией; профиль устройства сильнее любого группового.
      </p>

      <div className="mt-4">
        {isLoading ? (
          <p className="text-sm text-gray-500 dark:text-gray-400">Загрузка…</p>
        ) : canWrite ? (
          <ProfilePriorityEditor
            targetLabel="на этот узел"
            assignedProfileIds={assignedIds}
            profiles={profiles ?? []}
            saving={setGroupProfiles.isPending}
            onSave={(profileIds) => {
              setGroupProfiles.mutate({ groupId: group.id, profileIds });
            }}
          />
        ) : assignedIds.length === 0 ? (
          <p className="text-sm text-gray-500 dark:text-gray-400">
            На узел не назначено ни одного профиля.
          </p>
        ) : (
          <ul className="space-y-2">
            {(assignments ?? []).map((row, index) => (
              <li
                key={row.profileId}
                className="flex items-center gap-3 rounded-md border border-gray-100 px-3 py-2 dark:border-gray-700"
              >
                <span className="w-5 text-xs font-semibold text-gray-400">{index + 1}</span>
                <span className="flex-1 truncate text-sm text-gray-800 dark:text-gray-100">
                  {row.profileName ?? row.profileId}
                </span>
                <span className="text-xs text-gray-500 dark:text-gray-400">
                  {row.settingsCount ?? 0} переопределений
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>

      <div className="mt-6 flex justify-end">
        <button
          type="button"
          className="rounded-lg border border-gray-200 px-4 py-2 text-sm text-gray-700 dark:border-gray-700 dark:text-gray-200"
          onClick={onClose}
        >
          Закрыть
        </button>
      </div>
    </dialog>
  );
}
