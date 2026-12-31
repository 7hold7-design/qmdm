import { useId, useState } from 'react';
import { ShieldAlert, Phone, Mail, CheckCircle2, AlertTriangle, Siren, KeyRound, Trash2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { useModalDialog } from '../../hooks/useModalDialog';
import { useActivateLostMode, useDeactivateLostMode, useLostMode } from '../../api/lostMode';
import { useSendCommand } from '../../api/devices';
import type { LostModeRequest } from '../../types';
import Collapsible from '../ui/Collapsible';

interface LostModeCardProps {
  /** `devices.device_id` (номер устройства), не UUID. */
  deviceId: string;
  /** Включён ли режим «Потеряно» по данным карточки. */
  lostMode?: boolean;
  /** Право записи (`device:write`) — без него действия недоступны. */
  canWrite: boolean;
  /** Является ли пользователь администратором (активация/снятие — только ADMIN). */
  isAdmin: boolean;
}

type PendingAction = 'activate' | 'deactivate' | 'siren' | 'reset-password' | 'wipe';

const errorText = (error: unknown): string | null =>
  error instanceof Error ? error.message : null;

const destructiveButton =
  'touch-target inline-flex items-center justify-center px-3 py-2 bg-red-50 dark:bg-red-500/10 ' +
  'text-red-700 dark:text-red-300 rounded-lg hover:bg-red-100 dark:hover:bg-red-500/20 ' +
  'border border-red-200 dark:border-red-500/30 text-sm font-medium disabled:opacity-50';

const neutralButton =
  'touch-target inline-flex items-center justify-center px-3 py-2 bg-gray-50 text-gray-700 ' +
  'rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50';

/**
 * Режим «Потеряно» (анти-кража, миграция V66) — карточка в разделе устройства.
 *
 * При активации устройство блокируется, показывает контакты для возврата (телефон/e-mail) и
 * форсирует слежение (частые фиксы геолокации). Экстренные действия: сирена, сброс пароля,
 * стирание данных — только `ROLE_ADMIN`. Активация и стирание — опасные операции, требуют явного
 * подтверждения в нативном `<dialog>` (`04-security-mdm.md` §3).
 */
export default function LostModeCard({ deviceId, lostMode, canWrite, isAdmin }: LostModeCardProps) {
  const { data } = useLostMode(deviceId, canWrite);
  const active = (data?.enabled ?? lostMode) ?? false;

  const [action, setAction] = useState<PendingAction | null>(null);
  const [message, setMessage] = useState('');
  const [phone, setPhone] = useState('');
  const [email, setEmail] = useState('');
  const [inputError, setInputError] = useState<string | null>(null);

  const titleId = useId();
  const dialogRef = useModalDialog(() => setAction(null), action !== null);

  const activate = useActivateLostMode();
  const deactivate = useDeactivateLostMode();
  const sendCommand = useSendCommand();

  const isPending =
    activate.isPending || deactivate.isPending || sendCommand.isPending;

  const closeDialog = () => {
    setAction(null);
    setInputError(null);
  };

  const openActivate = () => {
    setMessage(data?.message ?? '');
    setPhone(data?.contactPhone ?? '');
    setEmail(data?.contactEmail ?? '');
    setInputError(null);
    setAction('activate');
  };

  const confirm = async () => {
    if (action === null) return;
    try {
      if (action === 'activate') {
        const body: LostModeRequest = {
          message: message.trim() || null,
          contactPhone: phone.trim() || null,
          contactEmail: email.trim() || null,
        };
        if (!body.contactPhone && !body.contactEmail) {
          setInputError('Укажите хотя бы один контакт для возврата (телефон или e-mail)');
          return;
        }
        await activate.mutateAsync({ deviceId, body });
        toast.success('Режим «Потеряно» включён');
      } else if (action === 'deactivate') {
        await deactivate.mutateAsync(deviceId);
        toast.success('Режим «Потеряно» снят');
      } else if (action === 'siren') {
        await sendCommand.mutateAsync({ deviceId, command: { type: 'PLAY_SIREN' } });
        toast.success('Сирена включена');
      } else if (action === 'reset-password') {
        await sendCommand.mutateAsync({ deviceId, command: { type: 'RESET_PASSWORD' } });
        toast.success('Команда сброса пароля отправлена');
      } else if (action === 'wipe') {
        await sendCommand.mutateAsync({ deviceId, command: { type: 'WIPE_DEVICE' } });
        toast.success('Команда стирания отправлена');
      }
      closeDialog();
    } catch (e) {
      const text = errorText(e) ?? 'Не удалось выполнить операцию';
      if (action === 'activate') {
        setInputError(text);
      } else {
        toast.error(text);
      }
    }
  };

  const dialogTitle = () => {
    switch (action) {
      case 'activate':
        return 'Включить режим «Потеряно»?';
      case 'deactivate':
        return 'Снять режим «Потеряно»?';
      case 'siren':
        return 'Включить сирену?';
      case 'reset-password':
        return 'Сбросить пароль экрана?';
      case 'wipe':
        return 'Стереть данные устройства?';
      default:
        return '';
    }
  };

  const dialogText = () => {
    switch (action) {
      case 'activate':
        return 'Устройство будет заблокировано, покажет контакты для возврата и начнёт чаще передавать геолокацию. Снятие — только из панели.';
      case 'deactivate':
        return 'Устройство вернётся в штатный режим, экран потери закроется, слежение станет обычным.';
      case 'siren':
        return 'Устройство воспроизведёт громкую непрерывную сирену, с миганием фонариком и вибрацией (по умолчанию 60 с) — для поиска рядом.';
      case 'reset-password':
        return 'Экранный пароль/PIN будет снят через reset-token администратора.';
      case 'wipe':
        return 'Полный сброс к заводским настройкам. Это НЕОБРАТИМО: все данные устройства будут уничтожены.';
      default:
        return '';
    }
  };

  return (
    <Collapsible
      title="Режим «Потеряно» (анти-кража)"
      icon={ShieldAlert}
      persistKey="device-lost-mode"
      defaultOpen={false}
      summary={active ? 'активен' : 'выключен'}
    >
      <div className="space-y-2 mb-4">
        <div className="flex justify-between items-center py-2 border-b border-border gap-3">
          <span className="text-sm font-medium text-gray-500">Состояние</span>
          {active ? (
            <span className="inline-flex items-center gap-1 text-sm text-red-700 dark:text-red-300">
              <AlertTriangle className="w-4 h-4 flex-shrink-0" /> Режим активен
            </span>
          ) : (
            <span className="inline-flex items-center gap-1 text-sm text-green-700 dark:text-green-300">
              <CheckCircle2 className="w-4 h-4 flex-shrink-0" /> выключен
            </span>
          )}
        </div>
        {data?.contactPhone && (
          <div className="flex justify-between py-2 border-b border-border gap-3">
            <span className="text-sm font-medium text-gray-500 inline-flex items-center gap-1">
              <Phone className="w-4 h-4" /> Телефон возврата
            </span>
            <span className="text-sm text-gray-900 break-all text-right">{data.contactPhone}</span>
          </div>
        )}
        {data?.contactEmail && (
          <div className="flex justify-between py-2 border-b border-border gap-3">
            <span className="text-sm font-medium text-gray-500 inline-flex items-center gap-1">
              <Mail className="w-4 h-4" /> E-mail возврата
            </span>
            <span className="text-sm text-gray-900 break-all text-right">{data.contactEmail}</span>
          </div>
        )}
        {data?.activatedAt && (
          <div className="flex justify-between py-2 gap-3">
            <span className="text-sm font-medium text-gray-500">Активирован</span>
            <span className="text-sm text-gray-900 text-right">
              {data.activatedAt}
              {data.activatedBy ? ` · ${data.activatedBy}` : ''}
            </span>
          </div>
        )}
      </div>

      <p className="text-xs text-gray-500 mb-4">
        {active
          ? 'Устройство заблокировано и показывает контакты для возврата. Экстренные действия доступны ниже.'
          : 'Включите режим при утере или краже: блокировка, контакты для возврата и частое слежение.'}
      </p>

      {isAdmin ? (
        <div className="flex flex-wrap gap-2">
          {active ? (
            <button type="button" onClick={() => setAction('deactivate')} disabled={isPending} className={neutralButton}>
              Снять режим «Потеряно»
            </button>
          ) : (
            <button type="button" onClick={openActivate} disabled={isPending} className={destructiveButton}>
              <ShieldAlert className="h-4 w-4 mr-2" /> Включить режим «Потеряно»
            </button>
          )}
          {active && (
            <>
              <button type="button" onClick={() => setAction('siren')} disabled={isPending} className={neutralButton}>
                <Siren className="h-4 w-4 mr-2" /> Сирена
              </button>
              <button type="button" onClick={() => setAction('reset-password')} disabled={isPending} className={neutralButton}>
                <KeyRound className="h-4 w-4 mr-2" /> Сброс пароля
              </button>
              <button type="button" onClick={() => setAction('wipe')} disabled={isPending} className={destructiveButton}>
                <Trash2 className="h-4 w-4 mr-2" /> Стереть данные
              </button>
            </>
          )}
        </div>
      ) : (
        <p className="text-xs text-gray-500">Управление режимом доступно только администратору.</p>
      )}

      <dialog
        ref={dialogRef}
        className="modal-dialog is-card max-w-md w-full p-6"
        aria-labelledby={titleId}
      >
        <div className="flex items-start gap-3 mb-4">
          <div
            className={`p-2 rounded-lg flex-shrink-0 ${
              action === 'wipe'
                ? 'bg-red-50 dark:bg-red-500/10'
                : 'bg-amber-50 dark:bg-amber-500/10'
            }`}
          >
            <AlertTriangle
              className={`h-5 w-5 ${
                action === 'wipe' ? 'text-red-600 dark:text-red-400' : 'text-amber-600 dark:text-amber-400'
              }`}
            />
          </div>
          <div>
            <h3 id={titleId} className="text-lg font-semibold text-gray-900">
              {dialogTitle()}
            </h3>
            <p className="text-sm text-gray-600 mt-2">{dialogText()}</p>
          </div>
        </div>

        {action === 'activate' && (
          <div className="space-y-3 mb-4">
            <div>
              <label htmlFor={`${titleId}-message`} className="block text-sm font-medium text-gray-700 mb-1">
                Сообщение на экране (необязательно)
              </label>
              <textarea
                id={`${titleId}-message`}
                rows={2}
                maxLength={500}
                value={message}
                onChange={(e) => setMessage(e.target.value)}
                className="w-full px-3 py-2 border border-border rounded-lg bg-surface text-gray-900 focus:outline-none focus:ring-2 focus:ring-indigo-500"
                placeholder="Это устройство утеряно. Пожалуйста, верните его владельцу."
              />
            </div>
            <div>
              <label htmlFor={`${titleId}-phone`} className="block text-sm font-medium text-gray-700 mb-1">
                Телефон для возврата
              </label>
              <input
                id={`${titleId}-phone`}
                type="tel"
                maxLength={64}
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                className="w-full px-3 py-2 border border-border rounded-lg bg-surface text-gray-900 focus:outline-none focus:ring-2 focus:ring-indigo-500"
                placeholder="+7 700 000 0000"
              />
            </div>
            <div>
              <label htmlFor={`${titleId}-email`} className="block text-sm font-medium text-gray-700 mb-1">
                E-mail для возврата
              </label>
              <input
                id={`${titleId}-email`}
                type="email"
                maxLength={255}
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                className="w-full px-3 py-2 border border-border rounded-lg bg-surface text-gray-900 focus:outline-none focus:ring-2 focus:ring-indigo-500"
                placeholder="return@company.kz"
              />
            </div>
            <p className="text-xs text-gray-500">
              Укажите хотя бы один контакт — экран потери без контактов бесполезен для возврата.
            </p>
            {inputError && <p className="text-sm text-red-600">{inputError}</p>}
          </div>
        )}

        <div className="flex justify-end gap-2">
          <button
            type="button"
            onClick={closeDialog}
            disabled={isPending}
            className="touch-target px-4 py-2 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
          >
            Отмена
          </button>
          <button
            type="button"
            onClick={confirm}
            disabled={isPending}
            className={`touch-target px-4 py-2 rounded-lg text-sm font-medium text-white disabled:opacity-50 ${
              action === 'wipe' || action === 'activate'
                ? 'bg-red-600 hover:bg-red-700'
                : 'bg-indigo-600 hover:bg-indigo-700'
            }`}
          >
            {action === 'activate'
              ? 'Включить'
              : action === 'deactivate'
                ? 'Снять'
                : action === 'siren'
                  ? 'Включить сирену'
                  : action === 'reset-password'
                    ? 'Сбросить пароль'
                    : 'Стереть данные'}
          </button>
        </div>
      </dialog>
    </Collapsible>
  );
}
