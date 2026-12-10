import { useState } from 'react';
import { FileDown, FileSpreadsheet, Loader2, History, ServerCog, ShieldCheck, SlidersHorizontal } from 'lucide-react';
import toast from 'react-hot-toast';
import { useDownloadReport } from '../api/reports';
import { getApiErrorMessage } from '../utils/apiError';
import { toServerLocalIso } from '../utils/date';
import { useAuth } from '../contexts/auth';
import Collapsible from '../components/ui/Collapsible';

interface ReportCard {
  kind: 'inventory' | 'commands' | 'logs-summary' | 'audit' | 'compliance';
  title: string;
  description: string;
  icon: typeof FileSpreadsheet;
  /** Поддерживает ли фильтр по периоду. */
  withPeriod: boolean;
  /** Поддерживает ли фильтр по устройству. */
  withDevice: boolean;
}

const REPORTS: ReportCard[] = [
  {
    kind: 'inventory',
    title: 'Инвентаризация устройств',
    description: 'Полный список парка: идентификаторы, модели, статусы, привязки.',
    icon: FileSpreadsheet,
    withPeriod: false,
    withDevice: false,
  },
  {
    kind: 'commands',
    title: 'Журнал команд',
    description: 'Команды за период с их статусами и ошибками выполнения.',
    icon: History,
    withPeriod: true,
    withDevice: false,
  },
  {
    kind: 'logs-summary',
    title: 'Логи устройства',
    description: 'Записи удалённого логирования (можно ограничить одним устройством).',
    icon: ServerCog,
    withPeriod: true,
    withDevice: true,
  },
  {
    kind: 'audit',
    title: 'Аудит действий администратора',
    description: 'Кто, что и когда изменил. Доступно только администратору.',
    icon: FileDown,
    withPeriod: true,
    withDevice: false,
  },
  {
    kind: 'compliance',
    title: 'Соответствие политике',
    description: 'Устройства и коды нарушений требований безопасности (B1.1).',
    icon: ShieldCheck,
    withPeriod: false,
    withDevice: false,
  },
];

/**
 * Преобразует значение `input[type=datetime-local]` в формат, который принимает сервер.
 *
 * Отчёты принимают `LocalDateTime` (`@DateTimeFormat(ISO.DATE_TIME)`), то есть «стенное»
 * время без зоны. Отправляем то, что администратор видит на часах (`toServerLocalIso`),
 * а не `toISOString()`: последний перевёл бы значение в UTC и сдвинул границы периода
 * на разницу зон.
 */
const toIso = (value: string): string | undefined => {
  if (!value) return undefined;
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return undefined;
  return toServerLocalIso(d);
};

export default function Reports() {
  const download = useDownloadReport();
  const { user } = useAuth();
  const isAdmin = user?.roles?.includes('ROLE_ADMIN') ?? false;
  /** Отчёт «Аудит» доступен только ADMIN — скрываем карточку от остальных. */
  const visibleReports = REPORTS.filter((r) => r.kind !== 'audit' || isAdmin);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [deviceNumber, setDeviceNumber] = useState('');
  const [active, setActive] = useState<string | null>(null);

  const handleDownload = async (report: ReportCard) => {
    setActive(report.kind);
    try {
      const filename = await download.mutateAsync({
        kind: report.kind,
        params: {
          from: report.withPeriod ? toIso(from) : undefined,
          to: report.withPeriod ? toIso(to) : undefined,
          deviceNumber: report.withDevice ? deviceNumber || undefined : undefined,
        },
      });
      toast.success(`Отчёт загружен: ${filename}`);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось сформировать отчёт'));
    } finally {
      setActive(null);
    }
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8">
        <h1 className="text-3xl font-bold text-gray-900">Отчёты</h1>
        <p className="mt-2 text-sm text-gray-600">
          Выгрузка данных в CSV (открывается в Excel). Для отчётов с периодом укажите даты.
        </p>
      </div>

      {/* Параметры выгрузки (сворачивается) */}
      <Collapsible title="Параметры выгрузки" icon={SlidersHorizontal} persistKey="reports-params" className="mb-8" defaultOpen>
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">С (дата/время)</label>
            <input
              type="datetime-local"
              value={from}
              onChange={(e) => setFrom(e.target.value)}
              className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">По (дата/время)</label>
            <input
              type="datetime-local"
              value={to}
              onChange={(e) => setTo(e.target.value)}
              className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">
              Устройство (только для логов)
            </label>
            <input
              type="text"
              value={deviceNumber}
              onChange={(e) => setDeviceNumber(e.target.value)}
              placeholder="deviceId"
              className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
            />
          </div>
        </div>
      </Collapsible>

      {/* Карточки отчётов */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        {visibleReports.map((report) => {
          const Icon = report.icon;
          const isActive = active === report.kind;
          return (
            <div
              key={report.kind}
              className="bg-surface p-6 rounded-xl shadow-sm border border-border flex flex-col"
            >
              <div className="flex items-start space-x-3 mb-4">
                <div className="p-2.5 bg-indigo-50 dark:bg-indigo-500/10 rounded-lg">
                  <Icon className="h-5 w-5 text-indigo-600 dark:text-indigo-300" />
                </div>
                <div>
                  <h3 className="text-base font-semibold text-gray-900">{report.title}</h3>
                  <p className="text-sm text-gray-500 mt-1">{report.description}</p>
                </div>
              </div>
              <button
                onClick={() => handleDownload(report)}
                disabled={isActive}
                className="mt-auto inline-flex items-center justify-center px-4 py-2.5 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 disabled:opacity-50 text-sm font-medium"
              >
                {isActive ? (
                  <Loader2 className="h-4 w-4 mr-2 animate-spin" />
                ) : (
                  <FileDown className="h-4 w-4 mr-2" />
                )}
                Скачать CSV
              </button>
            </div>
          );
        })}
      </div>
    </div>
  );
}
