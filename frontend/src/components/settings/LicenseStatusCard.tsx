import toast from 'react-hot-toast';
import { Loader2, RefreshCw, ShieldAlert, ShieldCheck } from 'lucide-react';
import { useLicenseStatus, useReloadLicense } from '../../api/license';
import { getApiErrorMessage } from '../../utils/apiError';

interface LicenseStatusCardProps {
  /** ADMIN может «Перечитать» файл лицензии (правило продублировано на сервере). */
  canManage: boolean;
}

/** Человекочитаемые подписи состояний (зеркалят `LicenseState` на сервере). */
const STATE_LABEL: Record<string, string> = {
  VALID: 'Действительна',
  EXPIRING: 'Истекает',
  GRACE: 'Льготный период',
  EXPIRED: 'Истекла',
  NOT_STARTED: 'Ещё не началась',
  NO_LICENSE: 'Не установлена',
  INVALID: 'Недействительна',
  FINGERPRINT_MISMATCH: 'Привязана к другой установке',
};

function formatDeadline(validUntil?: string | null, daysLeft?: number | null): string {
  if (!validUntil) {
    return '—';
  }
  const tail = daysLeft != null
    ? (daysLeft >= 0 ? ` (осталось ${daysLeft} дн.)` : ` (просрочено на ${-daysLeft} дн.)`)
    : '';
  return `${validUntil}${tail}`;
}

/**
 * Карточка лицензии в разделе «Настройки». Показывает состояние, заказчика, срок, лимит
 * абонентов и отпечаток установки (его передают вендору для выпуска лицензии).
 *
 * Загрузки лицензии здесь нет: файл кладётся средствами развёртывания, в панели — «Перечитать».
 * Секретов нет: приватный ключ и подпись обрабатываются на сервере.
 */
export default function LicenseStatusCard({ canManage }: LicenseStatusCardProps) {
  const { data, isLoading, isError } = useLicenseStatus();
  const reload = useReloadLicense();

  const handleReload = async () => {
    try {
      await reload.mutateAsync();
      toast.success('Лицензия перечитана с диска');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось перечитать лицензию'));
    }
  };

  if (isLoading) {
    return <div className="py-8 text-center text-gray-500">Загрузка...</div>;
  }
  if (isError || !data) {
    return (
      <div className="flex items-start space-x-2 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg p-3">
        <ShieldAlert className="h-4 w-4 text-amber-600 dark:text-amber-300 mt-0.5 flex-shrink-0" />
        <p className="text-xs text-amber-800 dark:text-amber-300">Не удалось получить статус лицензии.</p>
      </div>
    );
  }

  const rows: Array<{ label: string; value: string }> = [
    { label: 'Состояние', value: STATE_LABEL[data.state] ?? data.state },
    { label: 'Заказчик', value: data.customer ?? '—' },
    { label: 'Срок действия', value: formatDeadline(data.validUntil, data.daysLeft) },
    {
      label: 'Абоненты',
      value: data.limit != null ? `${data.used} из ${data.limit}` : `${data.used} (без ограничения)`,
    },
  ];

  return (
    <div>
      <div className={`flex items-start gap-3 rounded-lg border px-4 py-3 text-sm ${
        data.blocking ? 'border-red-200 dark:border-red-500/30 bg-red-50 dark:bg-red-500/10 text-red-800 dark:text-red-300' : 'border-gray-100 bg-gray-50 text-gray-700'
      }`}>
        {data.blocking
          ? <ShieldAlert className="h-5 w-5 shrink-0 mt-0.5" aria-hidden />
          : <ShieldCheck className="h-5 w-5 shrink-0 mt-0.5 text-emerald-600 dark:text-emerald-300" aria-hidden />}
        <span>{data.message ?? STATE_LABEL[data.state] ?? data.state}</span>
      </div>

      <dl className="mt-4 grid grid-cols-1 sm:grid-cols-2 gap-x-6 gap-y-3">
        {rows.map((r) => (
          <div key={r.label}>
            <dt className="text-xs text-gray-500">{r.label}</dt>
            <dd className="text-sm text-gray-900">{r.value}</dd>
          </div>
        ))}
      </dl>

      {data.instanceFingerprint && (
        <div className="mt-4">
          <p className="text-xs text-gray-500">Отпечаток установки (передайте вендору для выпуска лицензии)</p>
          <code className="mt-1 block select-all break-all rounded bg-gray-50 px-2 py-1 text-xs text-gray-700">
            {data.instanceFingerprint}
          </code>
        </div>
      )}

      {canManage && (
        <button
          type="button"
          onClick={handleReload}
          disabled={reload.isPending}
          className="mt-5 inline-flex items-center gap-2 rounded-lg border border-gray-200 bg-surface px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-50 disabled:opacity-50"
        >
          {reload.isPending
            ? <Loader2 className="h-4 w-4 animate-spin" aria-hidden />
            : <RefreshCw className="h-4 w-4" aria-hidden />}
          Перечитать файл лицензии
        </button>
      )}
    </div>
  );
}
