import React from 'react';
import { Link, useLocation } from 'react-router';
import logo from '../assets/Qurity_without_fon.svg';
import { 
  LayoutDashboard, 
  Smartphone, 
  Settings, 
  LogOut,
  Menu,
  Search,
  Layers,
  ChevronDown,
  Package,
  FileText,
  Shield,
  Send,
  Users,
  UserCog,
  FileDown,
  ScrollText,
  Wifi,
  WifiOff,
  MapPinned,
  BellRing,
  ShieldCheck,
  LineChart
} from 'lucide-react';
import { useAuth } from '../contexts/auth';
import { useServerEvents } from '../api/events';
import { useUnacknowledgedAlertCount } from '../api/alerts';
import LicenseBanner from '../components/license/LicenseBanner';
import { ThemeToggle } from '../components/ThemeToggle';

interface MainLayoutProps {
  children: React.ReactNode;
}


export const MainLayout: React.FC<MainLayoutProps> = ({ children }) => {
  const [sidebarOpen, setSidebarOpen] = React.useState(false);
  const [profileMenuOpen, setProfileMenuOpen] = React.useState(false);
  const location = useLocation();
  const { user, logout } = useAuth();
  const [adminOpen, setAdminOpen] = React.useState(
    location.pathname.startsWith('/admin')
  );
  const [prevPath, setPrevPath] = React.useState(location.pathname);
  /** ADMIN-доступные разделы (Аудит) — скрываем от оператора/наблюдателя. */
  const isAdmin = user?.roles?.includes('ROLE_ADMIN') ?? false;
  /** Живое обновление панели: SSE-поток инвалидирует кэши React Query (см. api/events.ts). */
  const live = useServerEvents({ enabled: !!user });
  /** Число неподтверждённых оповещений — бейдж рядом с пунктом «Оповещения». */
  const { data: unacknowledged } = useUnacknowledgedAlertCount();
  // Синхронизация подменю с маршрутом — через guard в рендере,
  // а не setState в эффекте (react-hooks/set-state-in-effect).
  if (prevPath !== location.pathname) {
    setPrevPath(location.pathname);
    if (location.pathname.startsWith('/admin')) {
      setAdminOpen(true);
    }
  }

  const navigation = [
    { name: 'Дашборд', path: '/', icon: LayoutDashboard },
    { name: 'Устройства', path: '/devices', icon: Smartphone },
    { name: 'Конфигурации', path: '/configurations', icon: Layers },
    { name: 'Приложения', path: '/applications', icon: Package },
    { name: 'Геозоны', path: '/geofences', icon: MapPinned },
    { name: 'Оповещения', path: '/alerts', icon: BellRing },
    { name: 'Журнал', path: '/logs', icon: FileText },
    { name: 'Аналитика', path: '/analytics', icon: LineChart },
    { name: 'Отчёты', path: '/reports', icon: FileDown },
    { name: 'Настройки', path: '/settings', icon: Settings },
  ];

  const isActive = (path: string) => {
    if (path === '/') return location.pathname === path;
    return location.pathname.startsWith(path);
  };

  return (
    <div className="min-h-screen bg-gradient-to-br from-gray-50 to-gray-100">
      {/* Mobile sidebar overlay */}
      {sidebarOpen && (
        <div 
          className="fixed inset-0 bg-black/50 z-40 lg:hidden"
          onClick={() => setSidebarOpen(false)}
        />
      )}

      {/* Sidebar */}
      <aside className={`
        fixed top-0 left-0 z-50 h-full w-64 bg-surface shadow-xl transform transition-transform duration-300 ease-in-out
        flex flex-col
        ${sidebarOpen ? 'translate-x-0' : '-translate-x-full'} 
        lg:translate-x-0
      `}>
        {/* Logo */}
        <div className="h-16 flex items-center justify-center border-b border-gray-100">
          <div className="flex items-center space-x-2">
            <div className="w-8 h-8  flex items-center justify-center">
            {/*  <Smartphone className="w-4 h-4 text-red-500 dark:text-red-400" />*/}
<img src={logo} alt="Logo" className="w-full h-auto" style={{ 
    // Этот фильтр превращает черный в красный:
    filter: 'invert(15%) sepia(95%) saturate(6932%) hue-rotate(358deg) brightness(95%) contrast(112%) blur(0px)' 
  }}  />
            </div>
            <span className="text-xl font-bold text-transparent bg-clip-text bg-gradient-to-r from-primary-600 to-primary-800">
              MDM
            </span>
          </div>
        </div>

        {/* Navigation */}
        <nav className="flex-1 overflow-y-auto p-4 space-y-1 pb-6">
          {navigation.map((item) => {
            const Icon = item.icon;
            return (
              <Link
                key={item.path}
                to={item.path}
                onClick={() => setSidebarOpen(false)}
                className={`
                  flex items-center px-4 py-3 rounded-xl transition-all duration-200
                  ${isActive(item.path) 
                    ? 'gradient-primary text-white shadow-md' 
                    : 'text-gray-600 hover:bg-gray-50 hover:text-primary-600'
                  }
                `}
              >
                <Icon className={`w-5 h-5 mr-3 ${isActive(item.path) ? 'text-white' : ''}`} />
                <span className="font-medium flex-1 text-left">{item.name}</span>
                {item.path === '/alerts' && unacknowledged ? (
                  <span
                    className="ml-2 inline-flex items-center px-2 py-0.5 rounded-full text-[11px]
                               font-semibold bg-red-100 dark:bg-red-500/15 text-red-700 dark:text-red-300"
                    title="Неподтверждённых оповещений"
                  >
                    {unacknowledged}
                  </span>
                ) : null}
              </Link>
            );
          })}

         <button
    type="button"
    onClick={() => setAdminOpen(v => !v)}
    className={`
      w-full flex items-center px-4 py-3 rounded-xl transition-all duration-200
      ${location.pathname.startsWith('/admin')
        ? 'gradient-primary text-white shadow-md'
        : 'text-gray-600 hover:bg-gray-50 hover:text-primary-600'
      }
    `}
  >
    <Shield className={`w-5 h-5 mr-3 flex-shrink-0 ${location.pathname.startsWith('/admin') ? 'text-white' : ''}`} />
    <span className="font-medium flex-1 text-left">Администрирование</span>
    <ChevronDown
      className={`w-4 h-4 transition-transform ${adminOpen ? 'rotate-180' : ''} ${
        location.pathname.startsWith('/admin') ? 'text-white' : 'text-gray-400'
      }`}
    />
  </button>

  {adminOpen && (
    <div className="ml-4 pl-3 border-l-2 border-gray-100 space-y-1">
      <Link
  to="/admin/groups"
  onClick={() => setSidebarOpen(false)}
  className={`
    flex items-center px-3 py-2 rounded-lg text-sm transition-all duration-200
    ${location.pathname === '/admin/groups'
      ? 'gradient-primary text-white shadow-md'
      : 'text-gray-600 hover:bg-gray-50 hover:text-primary-600'}
  `}
>
  <Users className="w-4 h-4 mr-2" />
  <span className="font-medium">Группы</span>
</Link>
      <Link
        to="/admin/push"
        onClick={() => setSidebarOpen(false)}
        className={`
          flex items-center px-3 py-2 rounded-lg text-sm transition-all duration-200
          ${location.pathname === '/admin/push'
            ? 'gradient-primary text-white shadow-md'
            : 'text-gray-600 hover:bg-gray-50 hover:text-primary-600'
          }
        `}
      >
        <Send className="w-4 h-4 mr-2" />
        <span className="font-medium">Push-сообщения</span>
      </Link>
      {isAdmin && (
      <Link
        to="/admin/audit"
        onClick={() => setSidebarOpen(false)}
        className={`
          flex items-center px-3 py-2 rounded-lg text-sm transition-all duration-200
          ${location.pathname === '/admin/audit'
            ? 'gradient-primary text-white shadow-md'
            : 'text-gray-600 hover:bg-gray-50 hover:text-primary-600'
          }
        `}
      >
        <ScrollText className="w-4 h-4 mr-2" />
        <span className="font-medium">Аудит</span>
      </Link>
      )}
      {isAdmin && (
      <Link
        to="/admin/users"
        onClick={() => setSidebarOpen(false)}
        className={`
          flex items-center px-3 py-2 rounded-lg text-sm transition-all duration-200
          ${location.pathname === '/admin/users'
            ? 'gradient-primary text-white shadow-md'
            : 'text-gray-600 hover:bg-gray-50 hover:text-primary-600'
          }
        `}
      >
        <UserCog className="w-4 h-4 mr-2" />
        <span className="font-medium">Пользователи</span>
      </Link>
      )}
      {isAdmin && (
      <Link
        to="/admin/certificates"
        onClick={() => setSidebarOpen(false)}
        className={`
          flex items-center px-3 py-2 rounded-lg text-sm transition-all duration-200
          ${location.pathname === '/admin/certificates'
            ? 'gradient-primary text-white shadow-md'
            : 'text-gray-600 hover:bg-gray-50 hover:text-primary-600'
          }
        `}
      >
        <ShieldCheck className="w-4 h-4 mr-2" />
        <span className="font-medium">Сертификаты</span>
      </Link>
      )}
    </div>
  )}
  
        </nav>
      </aside>

      {/* Main content */}
      <div className="lg:ml-64">
        {/* Header */}
        <header className="bg-surface/80 backdrop-blur-md border-b border-gray-200 sticky top-0 z-30">
          <div className="flex items-center justify-between px-4 sm:px-6 lg:px-8 py-3">
            {/* Mobile menu button */}
            <button
              onClick={() => setSidebarOpen(true)}
              className="p-2 rounded-lg hover:bg-gray-100 lg:hidden"
            >
              <Menu className="w-5 h-5 text-gray-600" />
            </button>

            {/* Search */}
            <div className="hidden md:flex items-center flex-1 max-w-md ml-4">
              <div className="relative w-full">
                <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 w-4 h-4 text-gray-400" />
                <input
                  type="text"
                  placeholder="Поиск устройств, команд..."
                  className="w-full pl-10 pr-4 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-500 bg-gray-50"
                />
              </div>
            </div>

            <div className="flex items-center space-x-3">
              {/* Переключатель темы (система / светлая / тёмная) */}
              <ThemeToggle />

              {/* Индикатор живого обновления (SSE): зелёный — поток подключён */}
              <div
                className={`hidden sm:flex items-center space-x-1.5 px-2.5 py-1.5 rounded-lg text-xs font-medium ${
                  live.connected
                    ? 'bg-emerald-50 dark:bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                    : 'bg-gray-100 text-gray-500'
                }`}
                title={
                  live.connected
                    ? 'Живое обновление подключено (SSE)'
                    : 'Живое обновление недоступно — данные обновляются периодически'
                }
              >
                {live.connected ? <Wifi className="w-3.5 h-3.5" /> : <WifiOff className="w-3.5 h-3.5" />}
                <span>{live.connected ? 'Live' : 'Офлайн-режим'}</span>
              </div>

              {/* Profile menu */}
              <div className="relative">
                <button
                  onClick={() => setProfileMenuOpen(!profileMenuOpen)}
                  className="flex items-center space-x-2 p-2 rounded-lg hover:bg-gray-100 transition-colors"
                >
                  <div className="w-8 h-8 rounded-full gradient-primary flex items-center justify-center text-white text-sm font-semibold">
                    {user?.username?.charAt(0).toUpperCase() || 'U'}
                  </div>
                  <ChevronDown className="w-4 h-4 text-gray-500" />
                </button>

                {profileMenuOpen && (
                  <div className="absolute right-0 mt-2 w-48 bg-surface rounded-xl shadow-lg border border-gray-100 py-1">
                    <button
                      onClick={logout}
                      className="flex items-center px-4 py-2 text-sm text-red-600 dark:text-red-300 hover:bg-red-50 dark:bg-red-500/10 w-full"
                    >
                      <LogOut className="w-4 h-4 mr-2" />
                      Выйти
                    </button>
                  </div>
                )}
              </div>
            </div>
          </div>
        </header>

        {/* Строка состояния лицензии: видна, когда лицензия истекает/истекла или превышен лимит абонентов. */}
        <LicenseBanner />

        {/* Page content */}
        <main>
          {children}
        </main>
      </div>
    </div>
  );
};
