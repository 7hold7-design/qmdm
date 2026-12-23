import { useId, useState } from 'react';
import toast from 'react-hot-toast';
import { Link } from 'react-router';
import { ShieldCheck, ShieldOff, RefreshCw, KeyRound } from 'lucide-react';
import { useTotpStatus, useDisableTotp, useReissueRecoveryCodes, useRebindTotp, totpErrorText } from '../api/auth';
import { useAuth } from '../contexts/auth';
import { useModalDialog } from '../hooks/useModalDialog';
import type { TotpSetupView } from '../types';

/**
 * Профиль → Безопасность: управление вторым фактором (TOTP) своей учётной записи.
 *
 * <p><b>Правила (ADR-016 §6):</b> для `ROLE_ADMIN` кнопка «Отключить» отсутствует —
 * второй фактор обязателен, доступна только перепривязка (смена секрета). Для остальных
 * ролей отключение возможно с подтверждением паролем и кодом.
 *
 * <p>Опасные операции подтверждаются паролем и кодом (подходит и одноразовый код
 * восстановления); диалоги — нативные `<dialog>` (`06 §6a`); секреты не логируются.
 */
type ConfirmMode = 'disable' | 'reissue' | 'rebind' | null;

/** Одноразовый показ кодов восстановления: копирование и скачивание без участия сервера. */
function RecoveryCodesBlock({ codes, onClose }: { codes: string[]; onClose: () => void }) {
  const download = () => {
    const today = new Date().toISOString().slice(0, 10);
    const content = [
      'Qurity MDM — коды восстановления второго фактора',
      `Дата: ${today}`,
      '',
      ...codes,
      '',
      'Каждый код действует один раз.',
    ].join('\n');
    const url = URL.createObjectURL(new Blob([content], { type: 'text/plain;charset=utf-8' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = `qmdm-recovery-codes-${today}.txt`;
    link.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="bg-surface rounded-xl shadow-sm border border-border p-6">
      <p className="text-base font-semibold text-gray-900 mb-2">Новые коды восстановления (показываются один раз)</p>
      <div className="font-mono text-sm bg-gray-50 border border-border rounded-lg p-4 grid grid-cols-1 sm:grid-cols-2 gap-2 mb-4">
        {codes.map((c) => (
          <span key={c}>{c}</span>
        ))}
      </div>
      <div className="flex flex-wrap gap-2">
        <button
          type="button"
          onClick={() => {
            void navigator.clipboard.writeText(codes.join('\n')).then(
              () => toast.success('Коды скопированы'),
              () => toast.error('Не удалось скопировать — скачайте файл'),
            );
          }}
          className="inline-flex items-center px-3 py-2 text-sm font-medium rounded-lg bg-surface border border-border-strong text-gray-700 hover:bg-gray-50"
        >
          Скопировать все
        </button>
        <button
          type="button"
          onClick={download}
          className="inline-flex items-center px-3 py-2 text-sm font-medium rounded-lg bg-surface border border-border-strong text-gray-700 hover:bg-gray-50"
        >
          Скачать .txt
        </button>
        <button
          type="button"
          onClick={onClose}
          className="inline-flex items-center px-3 py-2 text-sm font-medium rounded-lg text-gray-700 hover:bg-gray-50"
        >
          Скрыть
        </button>
      </div>
    </div>
  );
}

export default function Profile() {
  const { user } = useAuth();
  const { data: status, isLoading } = useTotpStatus();
  const disableTotp = useDisableTotp();
  const reissueCodes = useReissueRecoveryCodes();
  const rebindTotp = useRebindTotp();

  const [mode, setMode] = useState<ConfirmMode>(null);
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [newCodes, setNewCodes] = useState<string[] | null>(null);
  const [rebindView, setRebindView] = useState<TotpSetupView | null>(null);

  const closeDialog = () => {
    setMode(null);
    setPassword('');
    setCode('');
  };
  const dialogRef = useModalDialog<HTMLDialogElement>(closeDialog, mode !== null);
  const confirmTitleId = useId();
  const passwordId = useId();
  const codeId = useId();
  const codeHintId = useId();

  const submit = async () => {
    if (!mode || !password || !code) {
      return;
    }
    try {
      if (mode === 'disable') {
        await disableTotp.mutateAsync({ password, code });
        toast.success('Второй фактор отключён');
        closeDialog();
        return;
      }
      if (mode === 'reissue') {
        const codes = await reissueCodes.mutateAsync({ password, code });
        setNewCodes(codes);
        closeDialog();
        return;
      }
      const view = await rebindTotp.mutateAsync({ password, code });
      setRebindView(view);
      closeDialog();
    } catch (error: unknown) {
      toast.error(totpErrorText(error, 'Операция не выполнена'));
    }
  };

  const isAdmin = user?.roles?.includes('ROLE_ADMIN') ?? false;

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8">
        <h1 className="text-3xl font-bold text-gray-900">Профиль и безопасность</h1>
        <p className="mt-2 text-sm text-gray-600">
          Безопасность учётной записи{user?.username ? `: ${user.username}` : ''}
        </p>
      </div>

      <div className="space-y-6">
      <div className="bg-surface rounded-xl shadow-sm border border-border p-6 space-y-4">
        <div className="flex items-center gap-3">
          {status?.enabled ? (
            <ShieldCheck className="w-6 h-6 text-emerald-600" />
          ) : (
            <ShieldOff className="w-6 h-6 text-amber-600" />
          )}
          <div>
            <h2 className="text-base font-semibold text-gray-900">
              Второй фактор (TOTP): {isLoading ? '…' : status?.enabled ? 'включён' : 'не включён'}
            </h2>
            <p className="text-sm text-gray-500">
              {status?.requiredForRole
                ? 'Обязателен для администратора: отключение недоступно, доступна смена секрета.'
                : 'Добровольный: включается при входе (панель сама предложит настройку).'}
              {status && !status.encryptionConfigured
                ? ' На контуре не настроен ключ шифрования (QMDM_TOTP_ENC_KEY) — функция недоступна.'
                : ''}
            </p>
          </div>
        </div>

        {status?.enabled && (
          <p className="text-sm text-gray-600">
            Осталось одноразовых кодов восстановления: <b>{status.recoveryCodesLeft}</b>
          </p>
        )}

        <div className="flex flex-wrap gap-2 pt-2">
          {!status?.enabled && (
            <button
              type="button"
              onClick={() =>
                toast('Включение выполняется при входе: панель откроет экран настройки 2FA', { icon: '🔐' })
              }
              className="inline-flex items-center justify-center px-4 py-2.5 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 text-sm font-medium"
            >
              Как включить второй фактор
            </button>
          )}
          {status?.enabled && (
            <>
              <button
                type="button"
                onClick={() => setMode('rebind')}
                className="inline-flex items-center gap-2 px-4 py-2.5 text-sm font-medium rounded-lg bg-surface border border-border-strong text-gray-700 hover:bg-gray-50"
              >
                <RefreshCw className="w-4 h-4" /> Перепривязать (сменить секрет)
              </button>
              <button
                type="button"
                onClick={() => setMode('reissue')}
                className="inline-flex items-center gap-2 px-4 py-2.5 text-sm font-medium rounded-lg bg-surface border border-border-strong text-gray-700 hover:bg-gray-50"
              >
                <KeyRound className="w-4 h-4" /> Перевыпустить коды восстановления
              </button>
              {!isAdmin && (
                <button
                  type="button"
                  onClick={() => setMode('disable')}
                  className="inline-flex items-center justify-center px-4 py-2.5 text-sm font-medium rounded-lg bg-surface border border-red-300 text-red-700 hover:bg-red-50 dark:border-red-500/40 dark:text-red-300 dark:hover:bg-red-500/10"
                >
                  Отключить 2FA
                </button>
              )}
            </>
          )}
        </div>
      </div>

      {newCodes && <RecoveryCodesBlock codes={newCodes} onClose={() => setNewCodes(null)} />}

      {rebindView && (
        <div className="bg-surface rounded-xl shadow-sm border border-border p-6">
          <p className="text-base font-semibold text-gray-900 mb-2">Новый секрет создан</p>
          <p className="text-sm text-gray-600 mb-3">
            Продолжите привязку: отсканируйте QR на экране настройки и подтвердите кодом.
          </p>
          <p className="font-mono text-xs break-all bg-gray-50 border border-border rounded-lg p-2">
            {rebindView.secretBase32}
          </p>
          <Link
            to="/totp-setup"
            state={{ setupToken: rebindView.setupToken, expiresAt: rebindView.expiresAt }}
            className="inline-flex items-center px-4 py-2.5 mt-3 text-sm font-medium rounded-lg bg-indigo-600 text-white hover:bg-indigo-700"
          >
            Продолжить привязку
          </Link>
        </div>
      )}
      </div>

      {mode !== null && (
        <dialog ref={dialogRef} className="modal-dialog is-card max-w-md w-full" aria-labelledby={confirmTitleId}>
          <div className="p-6 space-y-4">
            <h2 id={confirmTitleId} className="text-lg font-semibold text-gray-900">
              {mode === 'disable' && 'Отключение второго фактора'}
              {mode === 'reissue' && 'Перевыпуск кодов восстановления'}
              {mode === 'rebind' && 'Перепривязка второго фактора'}
            </h2>
            <p className="text-sm text-gray-600">
              {mode === 'disable' && 'Подтвердите паролем и текущим кодом — второй фактор будет снят.'}
              {mode === 'reissue' && 'Старые коды станут недействительными, новые покажутся один раз.'}
              {mode === 'rebind' && 'Текущий секрет будет заменён новым — подтвердите паролем и кодом.'}
            </p>
            <div>
              <label htmlFor={passwordId} className="block text-sm font-medium text-gray-700 mb-1">
                Пароль
              </label>
              <input
                id={passwordId}
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                autoComplete="current-password"
                className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5"
                autoFocus
              />
            </div>
            <div>
              <label htmlFor={codeId} className="block text-sm font-medium text-gray-700 mb-1">
                Код из приложения или код восстановления
              </label>
              {/* Подсказка — НАД полем (гайд `sms-otp-form`): так autofill-поповер и мобильная
                  клавиатура её не перекрывают. Поле — `type="text"` + `inputmode="numeric"`
                  (не `type="number"`: коды могут начинаться с нуля). */}
              <p id={codeHintId} className="text-xs text-gray-500 mb-1">
                Шесть цифр из приложения-аутентификатора либо 10 цифр кода восстановления.
              </p>
              <input
                id={codeId}
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                aria-describedby={codeHintId}
                value={code}
                onChange={(e) => setCode(e.target.value.replace(/[^0-9- ]/g, ''))}
                className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5 tracking-widest"
              />
            </div>
            <div className="flex justify-end gap-2 pt-1">
              <button
                type="button"
                onClick={closeDialog}
                className="inline-flex items-center justify-center px-4 py-2.5 text-sm font-medium rounded-lg bg-surface border border-border-strong text-gray-700 hover:bg-gray-50"
              >
                Отмена
              </button>
              <button
                type="button"
                onClick={submit}
                disabled={!password || !code}
                className="inline-flex items-center justify-center px-4 py-2.5 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 disabled:opacity-50 text-sm font-medium"
              >
                Подтвердить
              </button>
            </div>
          </div>
        </dialog>
      )}
    </div>
  );
}
