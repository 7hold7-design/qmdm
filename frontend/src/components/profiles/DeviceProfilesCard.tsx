import { useState } from 'react';
import { Link } from 'react-router';
import { Layers, Pencil } from 'lucide-react';
import { useDeviceProfiles, useProfiles, useSetDeviceProfiles } from '../../api/profiles';
import Collapsible from '../ui/Collapsible';
import ProfilePriorityEditor from './ProfilePriorityEditor';

interface DeviceProfilesCardProps {
  deviceId: string;
  /** Право записи (`device:write`): без него профили только показываются. */
  canWrite: boolean;
}

/**
 * Профили устройства: что применено (по группе и по самому устройству) и их порядок.
 *
 * <p>Показывает <b>и групповые</b> профили: администратор должен видеть полную картину, а не
 * только то, что назначено вручную на это устройство. Редактор меняет <b>только</b> уровень
 * устройства — групповые профили принадлежат узлу дерева.
 */
export default function DeviceProfilesCard({ deviceId, canWrite }: DeviceProfilesCardProps) {
  const { data: applicable, isLoading } = useDeviceProfiles(deviceId);
  const { data: allProfiles } = useProfiles();
  const setDeviceProfiles = useSetDeviceProfiles();
  const [editing, setEditing] = useState(false);

  const applied = applicable ?? [];
  const deviceAssigned = applied.filter((row) => row.scope === 'DEVICE').map((row) => row.profileId);
  const groupAssigned = applied.filter((row) => row.scope === 'GROUP');

  return (
    <Collapsible
      title="Профили устройства"
      icon={Layers}
      summary={`${applied.length} применено (групповых: ${groupAssigned.length})`}
      defaultOpen={applied.length > 0}
    >
      <div className="space-y-4">
        <p className="text-xs text-gray-500 dark:text-gray-400">
          Профиль имеет приоритет над конфигурацией: устройство &gt; более глубокая группа &gt;
          порядок внутри уровня. Итоговые значения — в разделе «Эффективные настройки».
        </p>

        {isLoading ? (
          <p className="text-sm text-gray-500 dark:text-gray-400">Загрузка…</p>
        ) : applied.length === 0 ? (
          <p className="text-sm text-gray-500 dark:text-gray-400">
            К устройству не применён ни один профиль — действует только конфигурация.
          </p>
        ) : (
          <ul className="space-y-2">
            {applied.map((row, index) => (
              <li
                key={`${row.scope}-${row.profileId}-${row.targetId}`}
                className="flex items-center gap-3 rounded-md border border-gray-100 px-3 py-2 dark:border-gray-700"
              >
                <span className="w-5 text-xs font-semibold text-gray-400">{index + 1}</span>
                <span className="min-w-0 flex-1">
                  <Link
                    to={`/profiles/${row.profileId}`}
                    className="block truncate text-sm font-medium text-indigo-600 hover:underline dark:text-indigo-300"
                  >
                    {row.profileName ?? row.profileId}
                  </Link>
                  <span className="block text-xs text-gray-500 dark:text-gray-400">
                    {row.scope === 'DEVICE'
                      ? 'Назначен на устройство'
                      : `Унаследован от группы${row.targetName ? `: ${row.targetName}` : ''}`}
                    {' · '}
                    {row.settingsCount ?? 0} переопределений
                  </span>
                </span>
                <span
                  className={
                    row.scope === 'DEVICE'
                      ? 'rounded-full bg-indigo-50 px-2 py-0.5 text-xs text-indigo-700 dark:bg-indigo-500/10 dark:text-indigo-300'
                      : 'rounded-full bg-gray-100 px-2 py-0.5 text-xs text-gray-600 dark:bg-gray-700 dark:text-gray-200'
                  }
                >
                  {row.scope === 'DEVICE' ? 'Устройство' : 'Группа'}
                </span>
              </li>
            ))}
          </ul>
        )}

        {canWrite && (
          <div className="space-y-3 border-t border-gray-100 pt-3 dark:border-gray-700">
            <div className="flex items-center justify-between">
              <h4 className="text-sm font-medium text-gray-800 dark:text-gray-100">
                Профили, назначенные на это устройство
              </h4>
              <button
                type="button"
                className="inline-flex items-center gap-1 rounded-md border border-gray-200 px-2 py-1 text-xs text-gray-700 dark:border-gray-700 dark:text-gray-200"
                onClick={() => setEditing((value) => !value)}
              >
                <Pencil size={14} />
                {editing ? 'Скрыть' : 'Изменить'}
              </button>
            </div>
            {editing && (
              <ProfilePriorityEditor
                targetLabel="на это устройство"
                assignedProfileIds={deviceAssigned}
                profiles={allProfiles ?? []}
                saving={setDeviceProfiles.isPending}
                onSave={(profileIds) => {
                  setDeviceProfiles.mutate({ deviceId, profileIds });
                }}
              />
            )}
          </div>
        )}
      </div>
    </Collapsible>
  );
}
