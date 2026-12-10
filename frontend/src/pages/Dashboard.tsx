import { lazy, Suspense, useMemo } from 'react';
import { Link } from 'react-router';
import { useDashboardStats } from '../api/stats';
import MqttStatusBanner from '../components/ui/MqttStatusBanner';
import ServersPanel from '../components/dashboard/ServersPanel';
import Collapsible from '../components/ui/Collapsible';
import { useDevices } from '../api/devices';
// Графики грузим лениво: `recharts` (~420 КБ) не должен блокировать отрисовку
// остальной страницы (KPI-карточки, «Недавно на связи»). Пока чанк грузится —
// скелет-заглушка того же размера (без сдвига вёрстки).
const ActivityChart = lazy(() =>
  import('../components/charts/ActivityChart').then((m) => ({ default: m.ActivityChart }))
);
const StatusChart = lazy(() =>
  import('../components/charts/StatusChart').then((m) => ({ default: m.StatusChart }))
);
import {
  Smartphone,
  Activity,
  AlertCircle,
  Clock,
  Battery,
  HardDrive,
  Lock,
  Layers,
  Wifi,
  WifiOff,
  Server,
} from 'lucide-react';
import LoadingSpinner from '../components/ui/LoadingSpinner';
import ErrorMessage from '../components/ui/ErrorMessage';
import { buildDashboardMetrics } from '../utils/dashboardMetrics';
import { formatRelativeTime } from '../utils/format';

export default function Dashboard() {
  const { data: stats, isLoading, error, refetch } = useDashboardStats();
  const { data: devices = [] } = useDevices();

  /** Реальные агрегаты по списку устройств (онлайн/офлайн, заряд, память, свежесть связи). */
  const metrics = useMemo(() => buildDashboardMetrics(devices), [devices]);

  if (isLoading) {
    return <LoadingSpinner size="lg" />;
  }

  if (error) {
    return <ErrorMessage message="Ошибка загрузки данных" onRetry={refetch} />;
  }

  const totalDevices = stats?.totalDevices ?? 0;
  const share = (value: number) =>
    totalDevices > 0 ? Math.round((value / totalDevices) * 100) : 0;

  // Данные для круговой диаграммы
  const pieData = stats
    ? [
        { name: 'Активные', value: stats.activeDevices, color: '#10b981' },
        { name: 'В ожидании', value: stats.pendingDevices, color: '#f59e0b' },
        { name: 'Приостановлены', value: stats.suspendedDevices, color: '#f97316' },
        { name: 'Списаны', value: stats.retiredDevices, color: '#6b7280' },
      ]
    : [];

  return (
    <div className="min-h-screen bg-gradient-to-br from-gray-50 to-gray-100 p-6">
      {/* Header */}
      <div className="mb-8">
        <div className="flex justify-between items-center">
          <div>
            <h1 className="text-3xl font-bold bg-gradient-to-r from-blue-600 to-blue-800 bg-clip-text text-transparent">
              Панель управления
            </h1>
            <p className="text-gray-500 mt-1">Мониторинг и управление устройствами</p>
          </div>
          <div className="flex items-center space-x-4">
            <div className="flex items-center text-sm text-gray-500 bg-surface px-4 py-2 rounded-lg shadow-sm">
              <span
                className={`mr-2 ${metrics.online > 0 ? 'text-emerald-500 dark:text-emerald-400' : 'text-gray-400'}`}
                title={metrics.online > 0 ? 'Есть устройства онлайн' : 'Нет устройств онлайн'}
              >
                {metrics.online > 0 ? <Wifi className="w-4 h-4" /> : <WifiOff className="w-4 h-4" />}
              </span>
              <span>Онлайн: {metrics.online} / {totalDevices}</span>
            </div>
          </div>
        </div>
      </div>

      {/* ДЕГРАДАЦИЯ MQTT (F2): если канал недоступен, команды идут только опросом —
          предупреждаем администратора до того, как он сочтёт панель нерабочей. */}
      <MqttStatusBanner />

      {/* Stats Cards */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6 mb-6">
        {/* Total Devices */}
        <div className="bg-surface rounded-xl shadow-sm hover:shadow-md transition-all p-6 border border-border">
          <div className="flex justify-between items-start">
            <div>
              <p className="text-sm font-medium text-gray-500 mb-1">Всего устройств</p>
              <p className="text-3xl font-bold text-gray-900">{stats?.totalDevices ?? 0}</p>
              <p className="text-xs text-gray-400 mt-1">за всё время</p>
            </div>
            <div className="p-3 bg-blue-50 dark:bg-blue-500/10 rounded-lg">
              <Smartphone className="w-6 h-6 text-blue-600 dark:text-blue-300" />
            </div>
          </div>
          <div className="mt-4 flex items-center text-sm">
            <span className={`font-medium ${metrics.enrolledLast24h > 0 ? 'text-green-600 dark:text-green-300' : 'text-gray-400'}`}>
              +{metrics.enrolledLast24h}
            </span>
            <span className="text-gray-400 ml-2">за последние 24 ч</span>
          </div>
        </div>

        {/* Active Devices */}
        <div className="bg-surface rounded-xl shadow-sm hover:shadow-md transition-all p-6 border border-border">
          <div className="flex justify-between items-start">
            <div>
              <p className="text-sm font-medium text-gray-500 mb-1">Активные</p>
              <p className="text-3xl font-bold text-gray-900">{stats?.activeDevices ?? 0}</p>
              <p className="text-xs text-gray-400 mt-1">
                {share(stats?.activeDevices ?? 0)}% от всех
              </p>
            </div>
            <div className="p-3 bg-green-50 dark:bg-green-500/10 rounded-lg">
              <Activity className="w-6 h-6 text-green-600 dark:text-green-300" />
            </div>
          </div>
          <div className="mt-4 flex items-center text-sm">
            <div className="flex items-center">
              <div className="w-2 h-2 bg-green-500 rounded-full mr-2"></div>
              <span className="text-green-600 dark:text-green-300">{metrics.online} онлайн</span>
            </div>
            <span className="text-gray-300 mx-2">|</span>
            <span className="text-gray-500">{metrics.offline} офлайн</span>
          </div>
        </div>

        {/* Pending Devices */}
        <div className="bg-surface rounded-xl shadow-sm hover:shadow-md transition-all p-6 border border-border">
          <div className="flex justify-between items-start">
            <div>
              <p className="text-sm font-medium text-gray-500 mb-1">В ожидании</p>
              <p className="text-3xl font-bold text-gray-900">{stats?.pendingDevices ?? 0}</p>
              <p className="text-xs text-gray-400 mt-1">требуют внимания</p>
            </div>
            <div className="p-3 bg-yellow-50 dark:bg-yellow-500/10 rounded-lg">
              <Clock className="w-6 h-6 text-yellow-600 dark:text-yellow-300" />
            </div>
          </div>
          <div className="mt-4 flex items-center text-sm">
            <span className="text-gray-500">
              {metrics.neverSeen > 0 ? `${metrics.neverSeen} без связи` : 'все выходили на связь'}
            </span>
          </div>
        </div>

        {/* Problem Devices */}
        <div className="bg-surface rounded-xl shadow-sm hover:shadow-md transition-all p-6 border border-border">
          <div className="flex justify-between items-start">
            <div>
              <p className="text-sm font-medium text-gray-500 mb-1">Проблемные</p>
              <p className="text-3xl font-bold text-gray-900">
                {(stats?.failedCommands ?? 0) + metrics.locked}
              </p>
              <p className="text-xs text-gray-400 mt-1">команд с ошибками / заблокировано</p>
            </div>
            <div className="p-3 bg-red-50 dark:bg-red-500/10 rounded-lg">
              <AlertCircle className="w-6 h-6 text-red-600 dark:text-red-300" />
            </div>
          </div>
          <div className="mt-4 flex items-center text-sm">
            <AlertCircle className="w-4 h-4 text-red-500 dark:text-red-400 mr-1" />
            <span className="text-red-500 dark:text-red-400 font-medium">{stats?.failedCommands ?? 0}</span>
            <span className="text-gray-400 ml-2">ошибок за 24 ч</span>
          </div>
        </div>
      </div>

      {/* ИНФРАСТРУКТУРА (состояние серверов): CPU/RAM/диск хоста backend, JVM, зависимости.
          Сворачиваемая секция (гайд `content-first-noise-reduction`) с сохранением выбора. */}
      <Collapsible
        title="Инфраструктура"
        icon={Server}
        persistKey="dashboard-infra"
        className="mb-6"
        defaultOpen
      >
        <ServersPanel />
      </Collapsible>

      {/* System Health Cards — реальные агрегаты по данным устройств */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6 mb-6">
        <div className="bg-gradient-to-br from-blue-500 to-blue-600 rounded-xl shadow-lg p-6 text-white">
          <div className="flex justify-between items-center mb-4">
            <h3 className="font-medium opacity-90">Средний заряд</h3>
            <Battery className="w-5 h-5 opacity-90" />
          </div>
          <p className="text-3xl font-bold mb-2">
            {metrics.avgBattery === null ? '—' : `${metrics.avgBattery}%`}
          </p>
          <div className="w-full bg-white/20 rounded-full h-2">
            <div
              className="bg-white rounded-full h-2"
              style={{ width: `${metrics.avgBattery ?? 0}%` }}
            ></div>
          </div>
          <p className="text-sm mt-3 opacity-75">
            {metrics.batterySamples > 0
              ? `по ${metrics.batterySamples} устройствам с данными`
              : 'нет данных о заряде'}
          </p>
        </div>

        <div className="bg-gradient-to-br from-purple-500 to-purple-600 rounded-xl shadow-lg p-6 text-white">
          <div className="flex justify-between items-center mb-4">
            <h3 className="font-medium opacity-90">Занятость памяти</h3>
            <HardDrive className="w-5 h-5 opacity-90" />
          </div>
          <p className="text-3xl font-bold mb-2">
            {metrics.memoryUsedPercent === null ? '—' : `${metrics.memoryUsedPercent}%`}
          </p>
          <div className="w-full bg-white/20 rounded-full h-2">
            <div
              className="bg-white rounded-full h-2"
              style={{ width: `${metrics.memoryUsedPercent ?? 0}%` }}
            ></div>
          </div>
          <p className="text-sm mt-3 opacity-75">
            {metrics.memorySamples > 0
              ? `по ${metrics.memorySamples} устройствам с данными`
              : 'нет данных о памяти'}
          </p>
        </div>

        <div className="bg-gradient-to-br from-emerald-500 to-emerald-600 rounded-xl shadow-lg p-6 text-white">
          <div className="flex justify-between items-center mb-4">
            <h3 className="font-medium opacity-90">Онлайн сейчас</h3>
            <Wifi className="w-5 h-5 opacity-90" />
          </div>
          <p className="text-3xl font-bold mb-2">{metrics.online}</p>
          <div className="w-full bg-white/20 rounded-full h-2">
            <div
              className="bg-white rounded-full h-2"
              style={{ width: `${share(metrics.online)}%` }}
            ></div>
          </div>
          <p className="text-sm mt-3 opacity-75">
            {share(metrics.online)}% от {totalDevices} устройств
          </p>
        </div>

        <div className="bg-gradient-to-br from-violet-500 to-violet-600 rounded-xl shadow-lg p-6 text-white">
          <div className="flex justify-between items-center mb-4">
            <h3 className="font-medium opacity-90">Группы и конфигурации</h3>
            <Layers className="w-5 h-5 opacity-90" />
          </div>
          <div className="flex items-baseline space-x-4 mb-2">
            <div>
              <p className="text-3xl font-bold">{metrics.groupCount}</p>
              <p className="text-xs opacity-75">групп</p>
            </div>
            <div>
              <p className="text-3xl font-bold">{metrics.unassigned}</p>
              <p className="text-xs opacity-75">без конфигурации</p>
            </div>
          </div>
          <div className="text-sm opacity-75 flex items-center">
            <Lock className="w-4 h-4 mr-1.5" />
            <span>заблокировано: {metrics.locked}</span>
          </div>
        </div>
      </div>

      {/* Charts */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6 mb-6">
        <div className="bg-surface rounded-xl shadow-sm border border-border p-6">
          <div className="flex justify-between items-center mb-4">
            <div>
              <h3 className="text-lg font-semibold text-gray-800">Свежесть связи устройств</h3>
              <p className="text-xs text-gray-400 mt-0.5">по времени последней связи (lastSeen)</p>
            </div>
          </div>
          <div className="flex items-center justify-center">
            <Suspense fallback={<div className="h-[250px] w-[500px] max-w-full rounded-lg bg-gray-50 animate-pulse" />}>
              <ActivityChart data={metrics.activityBuckets} />
            </Suspense>
          </div>
        </div>

        <div className="bg-surface rounded-xl shadow-sm border border-border p-6">
          <div className="flex justify-between items-center mb-4">
            <h3 className="text-lg font-semibold text-gray-800">Распределение по статусам</h3>
            <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
              {pieData.map((item, index) => (
                <div key={index} className="flex items-center text-xs">
                  <div className="w-2 h-2 rounded-full mr-1" style={{ backgroundColor: item.color }}></div>
                  <span className="text-gray-600">{item.name}</span>
                </div>
              ))}
            </div>
          </div>
          <div className="flex items-center justify-center">
            <Suspense fallback={<div className="h-[250px] w-[500px] max-w-full rounded-lg bg-gray-50 animate-pulse" />}>
              <StatusChart data={pieData} />
            </Suspense>
          </div>
        </div>
      </div>

      {/* Recent Devices — реальные устройства по свежести связи */}
      <div className="bg-surface rounded-xl shadow-sm border border-border p-6">
        <div className="flex justify-between items-center mb-4">
          <div>
            <h3 className="text-lg font-semibold text-gray-800">Недавно на связи</h3>
            <p className="text-xs text-gray-400 mt-0.5">последние 6 устройств по времени связи</p>
          </div>
          <Link to="/devices" className="text-sm text-blue-600 dark:text-blue-300 hover:text-blue-700 dark:text-blue-300">
            Все устройства
          </Link>
        </div>
        <div className="space-y-3">
          {metrics.recent.length > 0 ? (
            metrics.recent.map((item) => (
              <Link
                key={item.id}
                to={`/devices/${item.id}`}
                className="flex items-center justify-between p-3 bg-gray-50 rounded-lg hover:bg-gray-100 transition-colors"
              >
                <div className="flex items-center space-x-3">
                  <Smartphone className="w-4 h-4 text-gray-400" />
                  <div>
                    <p className="font-medium text-gray-800">{item.name}</p>
                    <p className={`text-sm ${item.statusColor}`}>{item.statusLabel}</p>
                  </div>
                </div>
                <span className="text-sm text-gray-400">
                  {item.lastSeen ? formatRelativeTime(new Date(item.lastSeen)) : '—'}
                </span>
              </Link>
            ))
          ) : (
            <p className="text-sm text-gray-500 py-6 text-center">
              Устройства ещё не выходили на связь
            </p>
          )}
        </div>
      </div>

      {/* Footer */}
      <div className="mt-6 text-center text-sm text-gray-400">
        QMDM v1.0.0 | © 2026 Qurity Mobile Device Management
      </div>
    </div>
  );
}
