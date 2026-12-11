import { useEffect, useMemo, useState } from 'react';
import { useLocation, useNavigate } from 'react-router';
import { QRCodeSVG } from 'qrcode.react';
import toast from 'react-hot-toast';
import { fetchTotpSetup, confirmTotpSetup, totpErrorText } from '../api/auth';
import { useAuth } from '../contexts/auth';
import type { LoginResponse, TotpSetupView } from '../types';

/**
 * Изолированный экран принудительной первичной настройки второго фактора (этап 2 TOTP).
 *
 * <p><b>Почему без бокового меню.</b> Пока 2FA не настроена, полноценной сессии нет
 * (ADR-016 §6): панель показывает только этот экран — «обойти» настройку нельзя.
 *
 * <p><b>Порядок (решение владельца):</b> QR → первый проверочный код → коды восстановления
 * (показ один раз: копирование/скачивание) → обязательный чекбокс «Я сохранил коды» →
 * только после этого сессия применяется и открывается панель.
 *
 * <p><b>Безопасность:</b> секрет показывается только по кнопке «Показать»; коды и секрет
 * не логируются и не сохраняются в `localStorage`; `setupToken` живёт в памяти вкладки.
 */
interface TotpSetupState {
  setupToken?: string;
  expiresAt?: number;
}

export default function TotpSetup() {
  const location = useLocation();
  const navigate = useNavigate();
  const { completeSetupSession } = useAuth();

  const state = (location.state ?? {}) as TotpSetupState;
  const setupToken = state.setupToken;

  const [setup, setSetup] = useState<TotpSetupView | null>(null);
  const [showSecret, setShowSecret] = useState(false);
  const [code, setCode] = useState('');
  const [isLoading, setIsLoading] = useState(false);
  const [codes, setCodes] = useState<string[] | null>(null);
  const [session, setSession] = useState<LoginResponse | null>(null);
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    if (!setupToken) {
      toast.error('Требуется повторный вход');
      navigate('/login', { replace: true });
      return;
    }
    let cancelled = false;
    void (async () => {
      try {
        const data = await fetchTotpSetup(setupToken);
        if (!cancelled) {
          setSetup(data);
        }
      } catch (error: unknown) {
        if (!cancelled) {
          toast.error(totpErrorText(error, 'Не удалось начать настройку'));
          navigate('/login', { replace: true });
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [setupToken, navigate]);

  const codeIsValid = useMemo(() => /^[0-9]{6}$/.test(code), [code]);

  /** Подтверждение кода: сервер включает 2FA и выдаёт коды восстановления (показ один раз). */
  const submitCode = async () => {
    if (!setupToken || !codeIsValid) {
      return;
    }
    setIsLoading(true);
    try {
      const result = await confirmTotpSetup({ setupToken, code, savedRecoveryCodes: true });
      setCodes(result.recoveryCodes);
      setSession(result);
      setSaved(false);
      toast.success('Код принят — сохраните коды восстановления');
    } catch (error: unknown) {
      toast.error(totpErrorText(error, 'Код не принят — проверьте время на телефоне'));
    } finally {
      setIsLoading(false);
    }
  };

  const downloadCodes = () => {
    if (!codes) {
      return;
    }
    const userName = session?.username ?? 'admin';
    const today = new Date().toISOString().slice(0, 10);
    const content = [
      'Qurity MDM — коды восстановления второго фактора',
      `Пользователь: ${userName}`,
      `Дата: ${today}`,
      '',
      ...codes,
      '',
      'Каждый код действует один раз. Храните отдельно от телефона.',
    ].join('\n');
    const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `qmdm-recovery-codes-${userName}-${today}.txt`;
    link.click();
    URL.revokeObjectURL(url);
  };

  const copyCodes = async () => {
    if (!codes) {
      return;
    }
    try {
      await navigator.clipboard.writeText(codes.join('\n'));
      toast.success('Коды скопированы');
    } catch {
      toast.error('Не удалось скопировать — скачайте файл');
    }
  };

  const finish = () => {
    if (!saved || !session) {
      return;
    }
    completeSetupSession(session);
    toast.success('Второй фактор включён');
    navigate('/', { replace: true });
  };
  return (
    <div className="min-h-screen flex items-center justify-center bg-gray-50 p-4">
      <div className="w-full max-w-xl bg-surface rounded-2xl shadow-xl p-8">
        <h1 className="text-xl font-bold text-gray-800 mb-1">Настройка второго фактора</h1>
        <p className="text-sm text-gray-500 mb-6">
          Для администратора вход без второго фактора невозможен. Отсканируйте QR-код
          приложением-аутентификатором (Aegis, Google Authenticator) и введите первый код.
        </p>

        {!codes && (
          <>
            <div className="flex justify-center mb-4">
              {setup ? (
                <div className="p-3 bg-white rounded-xl border border-border">
                  <QRCodeSVG value={setup.otpauthUri} size={200} />
                </div>
              ) : (
                <div className="w-[224px] h-[224px] flex items-center justify-center text-sm text-gray-400">
                  Загрузка QR-кода…
                </div>
              )}
            </div>

            <div className="mb-5 text-sm text-gray-600">
              <button
                type="button"
                onClick={() => setShowSecret((v) => !v)}
                className="text-indigo-600 dark:text-indigo-300 hover:underline"
              >
                {showSecret ? 'Скрыть секрет' : 'Показать секрет для ручного ввода'}
              </button>
              {showSecret && setup && (
                <p className="mt-2 font-mono text-xs break-all bg-gray-50 border border-border rounded-lg p-2">
                  {setup.secretBase32}
                </p>
              )}
            </div>

            <label htmlFor="setup-code" className="block text-sm font-medium text-gray-700 mb-2">
              Код из приложения (6 цифр)
            </label>
            <input
              id="setup-code"
              type="text"
              inputMode="numeric"
              autoComplete="one-time-code"
              value={code}
              onChange={(e) => setCode(e.target.value.replace(/[^0-9]/g, ''))}
              maxLength={6}
              className="w-full px-4 py-3 border border-border rounded-lg tracking-widest focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500 bg-gray-50/50"
              placeholder="000000"
              autoFocus
            />
            <button
              type="button"
              onClick={submitCode}
              disabled={!codeIsValid || isLoading}
              className="mt-4 w-full py-3 rounded-lg bg-indigo-600 text-white font-medium disabled:opacity-50 hover:bg-indigo-700 transition-colors"
            >
              {isLoading ? 'Проверяем…' : 'Подтвердить код'}
            </button>
          </>
        )}

        {codes && (
          <>
            <p className="text-sm text-gray-700 mb-3">
              Сохраните коды восстановления — они показываются <b>один раз</b>. Каждый код
              действует однократно (если телефон утерян, вход возможен по такому коду).
            </p>
            <div className="font-mono text-sm bg-gray-50 border border-border rounded-lg p-4 grid grid-cols-2 gap-2 mb-3">
              {codes.map((c) => (
                <span key={c}>{c}</span>
              ))}
            </div>
            <div className="flex gap-2 mb-4">
              <button
                type="button"
                onClick={copyCodes}
                className="px-3 py-2 text-sm rounded-lg border border-border hover:bg-gray-50"
              >
                Скопировать все
              </button>
              <button
                type="button"
                onClick={downloadCodes}
                className="px-3 py-2 text-sm rounded-lg border border-border hover:bg-gray-50"
              >
                Скачать .txt
              </button>
            </div>
            <label className="flex items-start gap-2 text-sm text-gray-700 mb-4">
              <input
                type="checkbox"
                checked={saved}
                onChange={(e) => setSaved(e.target.checked)}
                className="mt-1"
              />
              Я сохранил коды восстановления (без них доступ при утере телефона будет только
              через сброс другим администратором)
            </label>
            <button
              type="button"
              onClick={finish}
              disabled={!saved}
              className="w-full py-3 rounded-lg bg-indigo-600 text-white font-medium disabled:opacity-50 hover:bg-indigo-700 transition-colors"
            >
              Продолжить в панель
            </button>
          </>
        )}
      </div>
    </div>
  );
}
