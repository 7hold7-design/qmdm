import React, { useState } from 'react';
//import { useNavigate } from 'react-router-dom';
import { useNavigate } from 'react-router';
import { useAuth } from '../contexts/auth';
import { Smartphone, Lock, User, Eye, EyeOff, Activity } from 'lucide-react';
import logo from '../assets/Qurity_without_fon.svg';
import toast from 'react-hot-toast'

export default function Login() {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [isLoading, setIsLoading] = useState(false);
  /** Второй шаг (этап 2 TOTP): ввод кода аутентификатора или одноразового кода восстановления. */
  const [step, setStep] = useState<'password' | 'totp'>('password');
  const [code, setCode] = useState('');
  const { login, completeTotpLogin } = useAuth();
  const navigate = useNavigate();

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setIsLoading(true);

    try {
      if (step === 'password') {
        const outcome = await login(username, password);
        if (outcome.kind === 'totp') {
          setStep('totp');
          setCode('');
          toast('Введите код из приложения-аутентификатора', { icon: '🔐' });
          return;
        }
        if (outcome.kind === 'setup') {
          // Принудительная первичная настройка 2FA (обязательна для администратора):
          // уводим на изолированный экран — сессия появится после подтверждения.
          navigate('/totp-setup', {
            state: { setupToken: outcome.setupToken, expiresAt: outcome.expiresAt },
          });
          return;
        }
        toast.success('Вход выполнен успешно');
        navigate('/');
        return;
      }

      // Второй шаг: код TOTP (6 цифр) или одноразовый код восстановления (8 цифр).
      await completeTotpLogin(code.trim());
      toast.success('Вход выполнен успешно');
      navigate('/');
    } catch (error: unknown) {
      // Сообщение от сервера не раскрывает причину отказа кода (защита от подбора).
      void error;
      toast.error(step === 'password'
        ? 'Ошибка входа. Проверьте имя пользователя и пароль'
        : 'Код не принят. Проверьте код аутентификатора или код восстановления');
      if (step === 'totp') {
        setCode('');
      }
    } finally {
      setIsLoading(false);
    }
  }

  return (
    <div className="min-h-screen flex">
      {/* Left side - Gradient */}
      <div className="hidden lg:flex lg:w-1/2 gradient-primary p-12 flex-col justify-between relative overflow-hidden">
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
            <span className="text-[128px] font-bold text-red-600 dark:text-red-300 [text-shadow:_5px_5px_10px_rgb(0_0_0_/_50%)] leading-none">MDM</span>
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

      {/* Right side - Login form */}
      <div className="w-full lg:w-1/2 flex items-center justify-center p-8 bg-gray-50/30">
        <div className="w-full max-w-md p-8 bg-surface border border-border rounded-2xl shadow-xl shadow-gray-200/50">
          {/* Mobile logo */}
          <div className="lg:hidden flex justify-center mb-8">
            <div className="flex items-center space-x-2">
              <div className="w-10 h-10 gradient-primary rounded-lg flex items-center justify-center">
                <Smartphone className="w-5 h-5 text-white" />
              </div>
              <span className="text-xl font-bold text-transparent bg-clip-text bg-gradient-to-r from-primary-600 to-primary-800">
                QMDM
              </span>
            </div>
          </div>

          <div className="text-center mb-8">
            <h2 className="text-2xl font-bold text-gray-800 mb-2">Добро пожаловать!</h2>
            <p className="text-gray-500">Войдите в систему управления устройствами</p>
          </div>

          <form onSubmit={handleSubmit} className="space-y-5">
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-2">
                Имя пользователя
              </label>
              <div className="relative">
                <User className="absolute left-3 top-1/2 transform -translate-y-1/2 w-5 h-5 text-gray-400" />
                <input
                  type="text"
                  value={username}
                  onChange={(e) => setUsername(e.target.value)}
                  className="w-full pl-10 pr-4 py-3 border border-border rounded-lg focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500 transition-all bg-gray-50/50"
                  placeholder="Введите имя пользователя"
                  required
                />
              </div>
            </div>

            <div>
              <label className="block text-sm font-medium text-gray-700 mb-2">
                Пароль
              </label>
              <div className="relative">
                <Lock className="absolute left-3 top-1/2 transform -translate-y-1/2 w-5 h-5 text-gray-400" />
                <input
                  type={showPassword ? 'text' : 'password'}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="w-full pl-10 pr-12 py-3 border border-border rounded-lg focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500 transition-all bg-gray-50/50"
                  placeholder="Введите пароль"
                  required
                />
                <button
                  type="button"
                  onClick={() => setShowPassword(!showPassword)}
                  className="absolute right-3 top-1/2 transform -translate-y-1/2"
                >
                  {showPassword ? (
                    <EyeOff className="w-5 h-5 text-gray-400 hover:text-gray-600" />
                  ) : (
                    <Eye className="w-5 h-5 text-gray-400 hover:text-gray-600" />
                  )}
                </button>
              </div>
            </div>

            {step === 'totp' && (
              <div>
                <label htmlFor="totp-code" className="block text-sm font-medium text-gray-700 mb-2">
                  Код подтверждения
                </label>
                <div className="relative">
                  <Lock className="absolute left-3 top-1/2 transform -translate-y-1/2 w-5 h-5 text-gray-400" />
                  <input
                    id="totp-code"
                    type="text"
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    value={code}
                    onChange={(e) => setCode(e.target.value.replace(/[^0-9- ]/g, ''))}
                    maxLength={9}
                    className="w-full pl-10 pr-4 py-3 border border-border rounded-lg focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500 transition-all bg-gray-50/50 tracking-widest"
                    placeholder="6 цифр или код восстановления"
                    autoFocus
                    required
                  />
                </div>
                <p className="mt-2 text-xs text-gray-500">
                  Введите 6-значный код из приложения. Если телефон утерян — 8-значный
                  одноразовый код восстановления (формат <span className="font-mono">XXXX-XXXX</span>).
                </p>
                <button
                  type="button"
                  onClick={() => {
                    setStep('password');
                    setCode('');
                  }}
                  className="mt-2 text-xs text-indigo-600 dark:text-indigo-300 hover:underline"
                >
                  Ввести пароль заново
                </button>
              </div>
            )}

            <div className="flex items-center justify-between">
              <label className="flex items-center">
                <input
                  type="checkbox"
                  className="w-4 h-4 text-primary-600 border-border-strong rounded focus:ring-indigo-500"
                />
                <span className="ml-2 text-sm text-gray-600">Запомнить меня</span>
              </label>
              <a href="#" className="text-sm text-primary-600 hover:text-primary-700">
                Забыли пароль?
              </a>
            </div>

            <button
              type="submit"
              disabled={isLoading}
              className="w-full gradient-primary text-white py-3 rounded-lg font-medium hover:shadow-lg transform hover:-translate-y-0.5 transition-all duration-200 disabled:opacity-50 disabled:cursor-not-allowed disabled:hover:transform-none"
            >
              {isLoading ? (
                <div className="flex items-center justify-center">
                  <div className="w-5 h-5 border-2 border-white border-t-transparent rounded-full animate-spin mr-2"></div>
                  <span>Вход...</span>
                </div>
              ) : (
                'Войти'
              )}
            </button>

            <div className="text-center text-sm text-gray-500">
              <p>Тестовый доступ: <span className="font-mono text-primary-600">test</span></p>
            </div>
          </form>
        </div>
      </div>
    </div>
  );
}
