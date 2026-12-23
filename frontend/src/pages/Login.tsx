import {
  useRef,
  useState,
  type ChangeEvent,
  type ClipboardEvent,
  type FormEvent,
  type KeyboardEvent,
} from 'react';
import { useNavigate } from 'react-router';
import {
  Activity,
  AlertCircle,
  ArrowLeft,
  Eye,
  EyeOff,
  Loader2,
  Lock,
  Smartphone,
  User,
} from 'lucide-react';
import toast from 'react-hot-toast';
import { useAuth } from '../contexts/auth';
import logo from '../assets/Qurity_without_fon.svg';

/**
 * Длина кода аутентификатора и одноразового кода восстановления.
 *
 * <p>Контракт (`POST /api/auth/login/totp`) принимает ОДНО поле `code`: либо 6-значный
 * TOTP, либо 8-значный код восстановления. Коды восстановления панели — ТОЛЬКО цифры
 * (`docs/panel-access-recovery.md`, `TotpPolicy`), поэтому поле кода восстановления
 * принимает 8 цифр, а не буквенно-цифровую строку.
 */
const OTP_LENGTH = 6;
const RECOVERY_LENGTH = 8;

/** Пользователь просил меньше движения — уважаем системную настройку (WCAG 2.3.3). */
function prefersReducedMotion(): boolean {
  return (
    typeof window !== 'undefined' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  );
}

/** Код восстановления показываем маской `XXXX-XXXX` (на сервер уходит без дефиса). */
function formatRecovery(digits: string): string {
  return digits.length > 4 ? `${digits.slice(0, 4)}-${digits.slice(4)}` : digits;
}

/**
 * Страница входа панели управления.
 *
 * <p><b>Поток (этап 2 TOTP, ADR-016):</b> пароль → второй фактор. Сервер может вернуть
 * `TOTP_REQUIRED` (код аутентификатора/код восстановления) или `TOTP_SETUP_REQUIRED`
 * (принудительная первичная настройка — уводим на `/totp-setup`).
 *
 * <p><b>Анимации — нативные.</b> Появление блока 2FA — CSS `@keyframes`, «тряска» формы
 * при отказе — Web Animations API. Сторонних библиотек анимации не добавляем
 * (`06-frontend-modern-web.md` §3). Обе уважают `prefers-reduced-motion`.
 */
export default function Login() {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [isLoading, setIsLoading] = useState(false);

  /** Шаг входа: пароль → второй фактор. */
  const [step, setStep] = useState<'password' | 'totp'>('password');
  /** Подрежим второго шага: 6 ячеек кода аутентификатора или поле кода восстановления. */
  const [mode, setMode] = useState<'otp' | 'recovery'>('otp');
  const [otp, setOtp] = useState<string[]>(() => Array<string>(OTP_LENGTH).fill(''));
  const [recovery, setRecovery] = useState('');
  const [error, setError] = useState<string | null>(null);

  const { login, completeTotpLogin } = useAuth();
  const navigate = useNavigate();

  const cardRef = useRef<HTMLDivElement | null>(null);
  const otpRefs = useRef<Array<HTMLInputElement | null>>([]);

  /** Тряска формы при отказе сервера (нативная Web Animations, без библиотек). */
  const shake = () => {
    if (prefersReducedMotion()) {
      return;
    }
    cardRef.current?.animate(
      [
        { transform: 'translateX(0)' },
        { transform: 'translateX(-10px)' },
        { transform: 'translateX(10px)' },
        { transform: 'translateX(-8px)' },
        { transform: 'translateX(8px)' },
        { transform: 'translateX(-4px)' },
        { transform: 'translateX(4px)' },
        { transform: 'translateX(0)' },
      ],
      { duration: 400, easing: 'ease-in-out' },
    );
  };

  /** Единая реакция на отказ: сбрасываем код, показываем плашку и трясём форму. */
  const rejectCode = (message: string) => {
    setError(message);
    setOtp(Array<string>(OTP_LENGTH).fill(''));
    setRecovery('');
    shake();
  };

  const clearError = () => {
    if (error) {
      setError(null);
    }
  };

  const resetCodeState = () => {
    setMode('otp');
    setOtp(Array<string>(OTP_LENGTH).fill(''));
    setRecovery('');
    setError(null);
  };

  /** Первый шаг: пароль. */
  const handleLogin = async (e: FormEvent) => {
    e.preventDefault();
    clearError();
    setIsLoading(true);
    try {
      const outcome = await login(username, password);
      if (outcome.kind === 'totp') {
        setStep('totp');
        resetCodeState();
        toast('Введите код из приложения-аутентификатора', { icon: '🔐' });
        return;
      }
      if (outcome.kind === 'setup') {
        // Принудительная первичная настройка 2FA (обязательна для ROLE_ADMIN):
        // уводим на изолированный экран — сессия появится после подтверждения.
        navigate('/totp-setup', {
          state: { setupToken: outcome.setupToken, expiresAt: outcome.expiresAt },
        });
        return;
      }
      toast.success('Вход выполнен успешно');
      navigate('/');
    } catch {
      setError('Не удалось войти. Проверьте имя пользователя и пароль');
      shake();
    } finally {
      setIsLoading(false);
    }
  };

  /** Второй шаг: код аутентификатора (6 цифр) или код восстановления (8 цифр). */
  const handleCode = async (e: FormEvent) => {
    e.preventDefault();
    const value = mode === 'otp' ? otp.join('') : recovery;
    const expected = mode === 'otp' ? OTP_LENGTH : RECOVERY_LENGTH;
    if (value.length < expected) {
      rejectCode(
        mode === 'otp'
          ? 'Введите все 6 цифр кода'
          : 'Введите все 8 цифр кода восстановления',
      );
      return;
    }
    clearError();
    setIsLoading(true);
    try {
      await completeTotpLogin(value);
      toast.success('Вход выполнен успешно');
      navigate('/');
    } catch {
      rejectCode('Код не принят. Проверьте код аутентификатора или код восстановления');
    } finally {
      setIsLoading(false);
    }
  };

  /** Ввод в ячейку OTP: только цифры, авто-переход вперёд, распределение вставки. */
  const handleOtpChange = (index: number, raw: string) => {
    clearError();
    const digits = raw.replace(/\D/g, '');
    if (!digits) {
      return;
    }
    setOtp((prev) => {
      const next = [...prev];
      for (let i = 0; i < digits.length && index + i < OTP_LENGTH; i += 1) {
        next[index + i] = digits[i];
      }
      return next;
    });
    otpRefs.current[Math.min(index + digits.length, OTP_LENGTH - 1)]?.focus();
  };

  /** Backspace на пустой ячейке возвращает фокус назад; стрелки двигают фокус. */
  const handleOtpKeyDown = (index: number, e: KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Backspace') {
      clearError();
      setOtp((prev) => {
        const next = [...prev];
        if (next[index]) {
          next[index] = '';
        } else if (index > 0) {
          next[index - 1] = '';
          otpRefs.current[index - 1]?.focus();
        }
        return next;
      });
      e.preventDefault();
      return;
    }
    if (e.key === 'ArrowLeft' && index > 0) {
      otpRefs.current[index - 1]?.focus();
      e.preventDefault();
    }
    if (e.key === 'ArrowRight' && index < OTP_LENGTH - 1) {
      otpRefs.current[index + 1]?.focus();
      e.preventDefault();
    }
  };

  /** Вставка всех цифр кода из буфера обмена. */
  const handleOtpPaste = (e: ClipboardEvent<HTMLInputElement>) => {
    const pasted = e.clipboardData.getData('text').replace(/\D/g, '').slice(0, OTP_LENGTH);
    if (!pasted) {
      return;
    }
    e.preventDefault();
    clearError();
    setOtp(() => {
      const next = Array<string>(OTP_LENGTH).fill('');
      for (let i = 0; i < pasted.length; i += 1) {
        next[i] = pasted[i];
      }
      return next;
    });
    otpRefs.current[Math.min(pasted.length, OTP_LENGTH - 1)]?.focus();
  };

  const inputBase =
    'h-11 w-full rounded-[10px] border border-border-strong bg-gray-50/60 pl-10 pr-4 text-sm text-fg placeholder:text-fg-subtle transition focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20';


  return (
    <div className="relative flex min-h-screen">
      {/* Анимация появления блока 2FA — нативный CSS, уважает prefers-reduced-motion. */}
      <style>{`
        @keyframes qlogin-slide-in {
          from { opacity: 0; transform: translateX(14px); }
          to { opacity: 1; transform: none; }
        }
        .qlogin-slide-in { animation: qlogin-slide-in 0.2s ease-out; }
        @media (prefers-reduced-motion: reduce) {
          .qlogin-slide-in { animation: none; }
        }
      `}</style>

      {/* Left side - Gradient (оригинальный вид левой колонки) */}
      <div className="hidden lg:flex lg:w-1/2 login-brand-bg p-12 flex-col justify-between relative overflow-hidden">
        {/* Бренд-плёнка поверх фото — ДВА слоя (гайд `contrast-color` — стратегия «translucent overlay»):
            1) затемняющий скрим: контраст белого текста не зависит от яркости самого фото;
            2) фирменный градиент: сохраняет бренд, но больше не скрывает изображение
               (было `opacity-80` — фотография под плёнкой была почти не видна).
            Текст лежит выше (`relative z-10`), поэтому читаемость от картинки не зависит. */}
        <div aria-hidden="true" className="pointer-events-none absolute inset-0 bg-black/20" />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 gradient-primary opacity-40"
        />
        {/* Animated background */}
        <div className="absolute inset-0 opacity-10">
          <div className="absolute top-0 -left-4 w-72 h-72 bg-surface rounded-full mix-blend-multiply filter blur-xl animate-pulse-slow"></div>
          <div className="absolute bottom-0 -right-4 w-96 h-96 bg-surface rounded-full mix-blend-multiply filter blur-xl animate-pulse-slow"></div>
        </div>

        <div className="relative z-10">
          <div className="flex items-center space-x-2">
            <div className="w-44 h-44  backdrop-blur-lg rounded-xl flex items-center justify-center">
              <img src={logo} alt="Logo" className="login-logo w-full h-auto" />
            </div>
            <span className="text-[128px] font-bold bg-gradient-to-b from-white via-blue-100 to-blue-200 bg-clip-text text-transparent [text-shadow:_5px_5px_10px_rgb(0_0_0_/_50%)] leading-none">MDM</span>
          </div>
        </div>

        <div className="relative z-10 text-white">
          <h1 className="text-4xl font-bold mb-4">Qurity Mobile Device Management</h1>
          <p className="text-xl opacity-90 mb-8">
            Управляйте устройствами Android эффективно и безопасно
          </p>
          <div className="space-y-4">
            <div className="flex items-center space-x-3">
              <div className="w-8 h-8 bg-white/20 rounded-lg flex items-center justify-center">
                <Smartphone className="w-4 h-4 text-white" />
              </div>
              <span>Удаленное управление устройствами</span>
            </div>
            <div className="flex items-center space-x-3">
              <div className="w-8 h-8 bg-white/20 rounded-lg flex items-center justify-center">
                <Lock className="w-4 h-4 text-white" />
              </div>
              <span>Безопасная установка приложений</span>
            </div>
            <div className="flex items-center space-x-3">
              <div className="w-8 h-8 bg-white/20 rounded-lg flex items-center justify-center">
                <Activity className="w-4 h-4 text-white" />
              </div>
              <span>Мониторинг в реальном времени</span>
            </div>
          </div>
        </div>

        <div className="relative z-10 text-white/80 text-sm">
          © 2026 QMDM. Все права защищены.
        </div>
      </div>


      {/* Правая колонка — карточка входа (следует теме панели: светлая/тёмная). */}
      <main className="flex w-full items-center justify-center p-6 sm:p-8 lg:w-1/2">
        <div
          ref={cardRef}
          className="bg-surface border-border w-full max-w-[420px] rounded-2xl border p-8 shadow-xl"
        >
          {/* Логотип для мобильных (левая колонка скрыта). */}
          <div className="mb-8 flex items-center justify-center gap-2 lg:hidden">
            <img src={logo} alt="Qurity MDM" className="login-logo-mark h-9 w-9" />
            <span className="text-fg text-xl font-bold">Qurity MDM</span>
          </div>

          <div className="mb-8 text-center">
            <h2 className="text-fg text-2xl font-bold">
              {step === 'password' ? 'Добро пожаловать!' : 'Подтверждение входа'}
            </h2>
            <p className="text-fg-muted mt-1 text-sm">
              {step === 'password'
                ? 'Войдите в систему управления устройствами'
                : mode === 'otp'
                  ? 'Введите 6-значный код из приложения-аутентификатора'
                  : 'Введите одноразовый код восстановления'}
            </p>
          </div>

          {/* Ошибка авторизации — над формой. */}
          {error && (
            <div
              role="alert"
              className="mb-5 flex items-start gap-2 rounded-lg border border-red-500/40 bg-red-500/10 p-3 text-sm text-red-600 dark:text-red-300"
            >
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
              <span>{error}</span>
            </div>
          )}

          {step === 'password' ? (
            <form onSubmit={handleLogin} className="space-y-5">
              <div>
                <label
                  htmlFor="login-username"
                  className="text-fg-muted mb-2 block text-sm font-medium"
                >
                  Имя пользователя
                </label>
                <div className="relative">
                  <User className="text-fg-subtle pointer-events-none absolute left-3 top-1/2 h-5 w-5 -translate-y-1/2" />
                  <input
                    id="login-username"
                    type="text"
                    autoComplete="username"
                    value={username}
                    onChange={(e: ChangeEvent<HTMLInputElement>) => {
                      setUsername(e.target.value);
                      clearError();
                    }}
                    className={inputBase}
                    placeholder="Введите имя пользователя"
                    required
                  />
                </div>
              </div>

              <div>
                <label
                  htmlFor="login-password"
                  className="text-fg-muted mb-2 block text-sm font-medium"
                >
                  Пароль
                </label>
                <div className="relative">
                  <Lock className="text-fg-subtle pointer-events-none absolute left-3 top-1/2 h-5 w-5 -translate-y-1/2" />
                  <input
                    id="login-password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="current-password"
                    value={password}
                    onChange={(e: ChangeEvent<HTMLInputElement>) => {
                      setPassword(e.target.value);
                      clearError();
                    }}
                    className={`${inputBase} pr-12`}
                    placeholder="Введите пароль"
                    required
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((v) => !v)}
                    aria-label={showPassword ? 'Скрыть пароль' : 'Показать пароль'}
                    className="text-fg-subtle hover:text-fg-muted absolute right-3 top-1/2 -translate-y-1/2 transition"
                  >
                    {showPassword ? <EyeOff className="h-5 w-5" /> : <Eye className="h-5 w-5" />}
                  </button>
                </div>
              </div>

              <div className="flex items-center justify-between">
                <label className="text-fg-muted flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    className="border-border-strong h-4 w-4 rounded text-indigo-600 focus:ring-indigo-500"
                  />
                  Запомнить меня
                </label>
                <a
                  href="#"
                  className="text-sm text-indigo-600 hover:underline dark:text-indigo-300"
                >
                  Забыли пароль?
                </a>
              </div>

              <button
                type="submit"
                disabled={isLoading}
                className="flex h-11 w-full items-center justify-center gap-2 rounded-[10px] bg-indigo-600 font-medium text-white transition hover:bg-indigo-700 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {isLoading ? (
                  <>
                    <Loader2 className="h-5 w-5 animate-spin" />
                    Проверка…
                  </>
                ) : (
                  'Войти'
                )}
              </button>
            </form>
          ) : (

            <form onSubmit={handleCode} className="space-y-5">
              {mode === 'otp' ? (
                <div key="otp" className="qlogin-slide-in">
                  <span className="text-fg-muted mb-2 block text-sm font-medium">
                    Код подтверждения
                  </span>
                  <div className="flex justify-between gap-2">
                    {otp.map((digit, index) => (
                      <input
                        key={index}
                        ref={(el) => {
                          otpRefs.current[index] = el;
                        }}
                        type="text"
                        inputMode="numeric"
                        autoComplete={index === 0 ? 'one-time-code' : 'off'}
                        maxLength={1}
                        autoFocus={index === 0}
                        aria-label={`Цифра ${index + 1} из ${OTP_LENGTH}`}
                        value={digit}
                        onChange={(e: ChangeEvent<HTMLInputElement>) =>
                          handleOtpChange(index, e.target.value)
                        }
                        onKeyDown={(e: KeyboardEvent<HTMLInputElement>) =>
                          handleOtpKeyDown(index, e)
                        }
                        onPaste={handleOtpPaste}
                        onFocus={(e) => e.target.select()}
                        className={`h-12 w-11 rounded-[10px] border bg-gray-50/60 text-center text-lg font-semibold text-fg transition focus:outline-none focus:ring-2 ${
                          error
                            ? 'border-red-500/70 focus:border-red-500 focus:ring-red-500/20'
                            : 'border-border-strong focus:border-indigo-500 focus:ring-indigo-500/20'
                        }`}
                      />
                    ))}
                  </div>
                </div>
              ) : (
                <div key="recovery" className="qlogin-slide-in">
                  <label
                    htmlFor="login-recovery"
                    className="text-fg-muted mb-2 block text-sm font-medium"
                  >
                    Резервный код восстановления
                  </label>
                  <div className="relative">
                    <Lock className="text-fg-subtle pointer-events-none absolute left-3 top-1/2 h-5 w-5 -translate-y-1/2" />
                    <input
                      id="login-recovery"
                      type="text"
                      inputMode="numeric"
                      autoComplete="one-time-code"
                      autoFocus
                      value={formatRecovery(recovery)}
                      onChange={(e: ChangeEvent<HTMLInputElement>) => {
                        clearError();
                        setRecovery(
                          e.target.value.replace(/\D/g, '').slice(0, RECOVERY_LENGTH),
                        );
                      }}
                      className={`${inputBase} font-mono tracking-[0.3em] ${
                        error ? 'border-red-500/70 focus:border-red-500 focus:ring-red-500/20' : ''
                      }`}
                      placeholder="XXXX-XXXX"
                    />
                  </div>
                </div>
              )}

              <button
                type="submit"
                disabled={isLoading}
                className="flex h-11 w-full items-center justify-center gap-2 rounded-[10px] bg-indigo-600 font-medium text-white transition hover:bg-indigo-700 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {isLoading ? (
                  <>
                    <Loader2 className="h-5 w-5 animate-spin" />
                    Проверка…
                  </>
                ) : (
                  'Подтвердить'
                )}
              </button>

              <div className="flex flex-col items-center gap-2 text-sm">
                <button
                  type="button"
                  onClick={() => {
                    setMode(mode === 'otp' ? 'recovery' : 'otp');
                    setError(null);
                    setOtp(Array<string>(OTP_LENGTH).fill(''));
                    setRecovery('');
                  }}
                  className="text-indigo-600 hover:underline dark:text-indigo-300"
                >
                  {mode === 'otp'
                    ? 'Использовать резервный код восстановления'
                    : 'Вернуться к 6-значному коду'}
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setStep('password');
                    resetCodeState();
                  }}
                  className="text-fg-muted hover:text-fg flex items-center gap-1"
                >
                  <ArrowLeft className="h-4 w-4" />
                  Ввести пароль заново
                </button>
              </div>
            </form>
          )}
        </div>
      </main>
    </div>
  );
}

