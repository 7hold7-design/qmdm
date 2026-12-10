import { useId } from 'react';
import type { ManagedCertificate } from '../../types';

/**
 * Множественный выбор доверенных CA-сертификатов (G9).
 *
 * Вынесен из `ConfigurationForm` (страница — не место для переиспользуемых
 * контролов). Группа чекбоксов обёрнута в `<fieldset>/<legend>` — гайд `forms`
 * (§1) требует группировать связанные контролы, а легенда даёт скринридеру
 * название группы.
 *
 * Легенда **визуально скрыта** (`sr-only`): она дублировала бы заголовок
 * карточки «Доверенные CA-сертификаты», а UA-стиль `fieldset`/`legend` ставил
 * вокруг списка «вторую» рамку с той же надписью. Классы `border-0 p-0 m-0
 * min-w-0` гасят служебные стили `fieldset` (в preflight Tailwind правил для
 * него нет) — рамку, отступы и `min-width: min-content`, из-за которого
 * длинный `subject` мог бы растянуть карточку.
 *
 * Содержимое PEM панели не отдаётся (только метаданные) — секретов здесь нет.
 */
export interface CertificateSelectorProps {
  certificates: ManagedCertificate[] | undefined;
  selectedIds: number[];
  onChange: (ids: number[]) => void;
}

export function CertificateSelector({ certificates, selectedIds, onChange }: CertificateSelectorProps) {
  const groupId = useId();
  return (
    <fieldset className="border-0 p-0 m-0 min-w-0">
      <legend className="sr-only">Доверенные CA-сертификаты</legend>
      {!certificates || certificates.length === 0 ? (
        <p className="text-xs text-gray-500">
          Сертификаты не загружены. Добавить их можно в разделе{' '}
          <b>Администрирование → Сертификаты</b>.
        </p>
      ) : (
        <div className="space-y-2">
          {certificates.map((cert) => {
            const id = `${groupId}-${cert.id}`;
            return (
              <div key={cert.id} className="flex items-start gap-2">
                <input
                  type="checkbox"
                  id={id}
                  className="mt-1"
                  checked={selectedIds.includes(cert.id)}
                  onChange={(e) => {
                    const next = e.target.checked
                      ? [...selectedIds, cert.id]
                      : selectedIds.filter((cid) => cid !== cert.id);
                    onChange(next);
                  }}
                />
                <label htmlFor={id} className="text-sm cursor-pointer">
                  <span className="font-medium">{cert.name}</span>
                  {cert.expired && <span className="ml-2 text-red-600 dark:text-red-300">(истёк срок действия)</span>}
                  {cert.subject && (
                    <span className="block text-xs text-gray-500">{cert.subject}</span>
                  )}
                </label>
              </div>
            );
          })}
        </div>
      )}
    </fieldset>
  );
}
