import { useId, useMemo, useState } from 'react';
import {
  X, Smartphone, Cpu, Battery, Wifi, MapPin, Activity, Signal, Clock, FileSpreadsheet, FileText,
  Settings, AlertTriangle,
} from 'lucide-react';
import type {
  DeviceInfo,
  DetailedInfo,
  DetailedInfoDevice,
  DetailedInfoWifi,
  DetailedInfoGps,
  DetailedInfoMobile,
  AppSettingHistoryEntry,
} from '../types';

import { buildInfoRows } from '../utils/buildInfoRows';
import { exportToCsv, makeExportFilename } from '../utils/exportCsv';
import { exportToPdf } from '../utils/exportPdf';
import { useModalDialog } from '../hooks/useModalDialog';
import { useConfiguration } from '../api/configurations';
import { useApplyReportedSetting, useAppSettingHistory } from '../api/appSettings';
import { compareReportedSettings } from '../utils/appSettingsDiff';
import { parseServerDate } from '../utils/date';

interface DeviceInfoModalProps {
  isOpen: boolean;
  onClose: () => void;
  deviceInfo?: DeviceInfo;
  detailedInfo?: DetailedInfo[] | string | null;
  deviceName?: string;
  /** Конфигурация устройства — нужна для сравнения сообщённых значений (техдолг №45.2). */
  configurationId?: string;
  /** Право записи (`device:write`): без него кнопка «Записать в конфигурацию» не показывается. */
  canWrite?: boolean;
}

const InfoRow = ({
  label, value,
}: { label: string; value?: string | number | boolean | null }) => (
  <div className="flex justify-between py-2 border-b border-border">
    <span className="text-sm font-medium text-gray-500">{label}</span>
    <span className="text-sm text-gray-900 break-all text-right">{value ?? '—'}</span>
  </div>
);

const formatBool = (v?: boolean | null) =>
  v === undefined || v === null ? '—' : v ? 'Да' : 'Нет';

const formatDate = (ts?: number | null) =>
  ts ? new Date(ts).toLocaleString() : '—';

/** Подписи типов перехода истории «Настроек приложений» (D18, №45.3). */
const CHANGE_TYPE_LABELS: Record<AppSettingHistoryEntry['changeType'], string> = {
  FIRST_SEEN: 'появилась',
  CHANGED: 'изменено',
  REMOVED: 'удалено',
};
const changeTypeLabel = (t: AppSettingHistoryEntry['changeType']) => CHANGE_TYPE_LABELS[t];

const PERMISSION_LABELS = [
  'Администратор устройства',
  'Наложение поверх других окон',
  'Доступ к истории использования',
  'Доступ к специальным возможностям',
] as const;

/** Выбирает IP по приоритету: wifi → mobile → mobile2 → device */
function resolveDeviceIp(info: DetailedInfo): { ip?: string; source?: string } {
  const candidates: { ip?: string | null; source: string }[] = [
    { ip: info.wifi?.ip,    source: 'Wi-Fi' },
    { ip: info.mobile?.ip,  source: 'Мобильная связь 1' },
    { ip: info.mobile2?.ip, source: 'Мобильная связь 2' },
    { ip: info.device?.ip,  source: 'Устройство' },
  ];
  const found = candidates.find(c => c.ip && c.ip.trim() !== '');
  const ip = found?.ip;
  return ip ? { ip, source: found?.source } : {};
}

function PermissionsRows({ permissions }: { permissions?: number[] }) {
  if (!permissions || permissions.length === 0) return null;

  return (
    <>
      {PERMISSION_LABELS.map((label, idx) => {
        const raw = permissions[idx];
        const known = raw === 0 || raw === 1;
        return (
          <InfoRow
            key={label}
            label={label}
            value={known ? (raw === 1 ? 'Да' : 'Нет') : undefined}
          />
        );
      })}
    </>
  );
}
// ---------- Секции DeviceInfo (старый /public/sync/info) ----------
function LegacyInfoSections({
  info,
  deviceName,
  configurationId,
  canWrite,
}: {
  info: DeviceInfo;
  deviceName?: string;
  configurationId?: string;
  canWrite?: boolean;
}) {
  // Сравнение сообщённых значений с конфигурацией устройства (техдолг №45.2, вариант C).
  // Конфигурация приходит из кэша React Query — отдельный запрос уходит только тогда, когда
  // у устройства есть конфигурация (внутри хука `enabled`), и только при открытом окне.
  const { data: configuration } = useConfiguration(configurationId ?? '');
  const applyReported = useApplyReportedSetting(info.deviceId ?? '', configurationId);
  const reportedComparisons = useMemo(
    () => compareReportedSettings(info.applicationSettings, configuration?.applicationSettings),
    [info.applicationSettings, configuration],
  );
  const applyError = applyReported.error instanceof Error ? applyReported.error.message : null;

  // История изменений (№45.3) грузится по требованию: журнал может быть длинным.
  const [historyOpen, setHistoryOpen] = useState(false);
  const history = useAppSettingHistory(info.deviceId ?? '', historyOpen);

  return (
    <>
      <div>
        <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
          <Smartphone className="w-4 h-4 mr-2" /> Основное
        </h3>
        <div className="bg-gray-50 rounded-lg p-4">
          <InfoRow label="Название" value={deviceName} />
          <InfoRow label="Device ID" value={info.deviceId} />
          <InfoRow label="Модель" value={info.model} />
          <InfoRow label="Производитель" value={info.manufacturer} />
          <InfoRow label="Android версия" value={info.androidVersion} />
          <InfoRow label="Уровень API" value={info.apiLevel} />
          {/* Провенанс сборки клиента: по commit находят исходники релиза (вместе с mapping.txt). */}
          <InfoRow label="Сборка клиента (commit)" value={info.gitCommit} />
          <InfoRow label="MDM режим" value={formatBool(info.mdmMode)} />
          <InfoRow label="Режим киоска" value={formatBool(info.kioskMode)} />
          <PermissionsRows permissions={info.permissions} />
        </div>
      </div>

      <div>
        <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
          <Cpu className="w-4 h-4 mr-2" /> Аппаратные средства
        </h3>
        <div className="bg-gray-50 rounded-lg p-4">
          <InfoRow label="IMEI" value={info.imei} />
          <InfoRow label="IMEI2" value={info.imei2} />
          <InfoRow label="Телефон" value={info.phone} />
          <InfoRow label="Телефон 2" value={info.phone2} />
          <InfoRow label="ICCID" value={info.iccid} />
          <InfoRow label="ICCID2" value={info.iccid2} />
          <InfoRow label="Серийный номер" value={info.serial} />
          <InfoRow label="Процессор" value={info.cpu} />
        </div>
      </div>

      <div>
        <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
          <Battery className="w-4 h-4 mr-2" /> Питание
        </h3>
        <div className="bg-gray-50 rounded-lg p-4">
          <InfoRow
            label="Уровень заряда"
            value={info.batteryLevel != null ? `${info.batteryLevel}%` : undefined}
          />
          <InfoRow
            label="Тип зарядки"
            value={
              info.batteryCharging === 'usb' ? 'USB'
                : info.batteryCharging === 'ac' ? 'Сеть'
                : info.batteryCharging === 'wireless' ? 'Беспроводная'
                : info.batteryCharging
            }
          />
        </div>
      </div>

      {info.applications && info.applications.length > 0 && (
        <div>
          <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
            <Activity className="w-4 h-4 mr-2" /> Приложения ({info.applications.length})
          </h3>
          {/* Таблица приложений (запрос владельца): список показывается ТАБЛИЦЕЙ, а не карточками.
              Прежний `rt-host` делал контейнером запросов сам бокс (~688px < 768px), поэтому
              правило `@container rt-table` срабатывало ВСЕГДА и список всегда выглядел карточками.
              Здесь — та же модель, что у обычной таблицы панели: горизонтальная прокрутка внутри
              своего бокса (`table-scroll`), `role="region"` + `tabIndex` для доступности (WCAG 1.4.10). */}
          <div
            className="table-scroll max-h-60 overflow-y-auto rounded-lg bg-gray-50 p-4"
            tabIndex={0}
            role="region"
            aria-label="Приложения устройства"
          >
            <table className="min-w-full text-sm">
              <caption className="sr-only">Приложения устройства</caption>
              <thead className="text-gray-500">
                <tr>
                  <th scope="col" className="whitespace-nowrap py-1 pr-4 text-left">Название</th>
                  <th scope="col" className="whitespace-nowrap py-1 pr-4 text-left">Пакет</th>
                  <th scope="col" className="whitespace-nowrap py-1 text-left">Версия</th>
                </tr>
              </thead>
              <tbody>
                {info.applications.map((app, idx) => (
                  <tr key={idx} className="border-t border-border">
                    <td className="py-1 pr-4">{app.name || '—'}</td>
                    <td className="py-1 pr-4 font-mono text-xs break-all">{app.pkg || '—'}</td>
                    <td className="py-1 whitespace-nowrap">{app.version || app.versionCode || '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {reportedComparisons.length > 0 && (
        <div>
          <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
            <Settings className="w-4 h-4 mr-2" /> Настройки приложений (с устройства)
          </h3>
          <div className="bg-gray-50 rounded-lg p-4">
            <p className="text-xs text-gray-500 mb-2">
              Значения, которые устройство сообщило в последнем отчёте (обратная запись).
              «Записать в конфигурацию» переносит значение устройства в общую конфигурацию —
              это затронет <strong>все</strong> устройства этой конфигурации.
            </p>
            {applyError && (
              <p className="text-xs text-red-600 dark:text-red-400 mb-2" role="alert">
                Не удалось применить значение: {applyError}
              </p>
            )}
            {/* Прокручиваемый контейнер таблицы: гайд `responsive-table` требует
                `role="region"` + доступное имя + `tabIndex`, а класс `.table-scroll`
                (см. index.css) даёт горизонтальную прокрутку на узких экранах. */}
            <div
              className="table-scroll max-h-60 overflow-y-auto rt-host"
              tabIndex={0}
              role="region"
              aria-label="Настройки приложений (с устройства)"
            >
              <table className="rt min-w-full text-sm">
                <caption className="sr-only">Настройки приложений (с устройства)</caption>
                <thead className="text-gray-500">
                  <tr className="sticky top-0 bg-gray-50 text-left">
                    <th scope="col" className="text-left py-1">Приложение</th>
                    <th scope="col" className="text-left py-1">Настройка</th>
                    <th scope="col" className="text-left py-1">На устройстве</th>
                    <th scope="col" className="text-left py-1">В конфигурации</th>
                    <th scope="col" className="text-left py-1">Обновлено</th>
                    {canWrite && <th scope="col" className="text-left py-1">Действие</th>}
                  </tr>
                </thead>
                <tbody>
                  {reportedComparisons.map((row) => (
                    <tr
                      key={`${row.packageId}.${row.name}`}
                      className="border-t border-border align-top"
                    >
                      <td data-label="Приложение" className="py-1 font-mono text-xs">{row.packageId || '—'}</td>
                      <td data-label="Настройка" className="py-1 font-mono text-xs">{row.name || '—'}</td>
                      <td data-label="На устройстве" className="py-1 break-all">{row.reportedValue !== '' ? row.reportedValue : '—'}</td>
                      <td data-label="В конфигурации" className="py-1 break-all">
                        {row.configValue === null || row.configValue === '' ? '—' : row.configValue}
                        <span className="block text-xs">
                          {row.state === 'match' && (
                            <span className="text-emerald-600 dark:text-emerald-400">совпадает</span>
                          )}
                          {row.state === 'differs' && (
                            <span className="text-amber-600 dark:text-amber-400">
                              <AlertTriangle className="w-3 h-3 inline mr-1" />
                              отличается от конфигурации
                            </span>
                          )}
                          {row.state === 'device_only' && (
                            <span className="text-gray-500">нет в конфигурации</span>
                          )}
                        </span>
                      </td>
                      <td data-label="Обновлено" className="py-1 whitespace-nowrap">
                        {row.lastUpdate ? new Date(row.lastUpdate).toLocaleString() : '—'}
                      </td>
                      {canWrite && (
                        <td data-label="Действие" className="py-1 whitespace-nowrap">
                          {row.state === 'match' ? (
                            <span className="text-xs text-gray-400">не требуется</span>
                          ) : (
                            <button
                              type="button"
                              disabled={applyReported.isPending}
                              onClick={() =>
                                applyReported.mutate({ packageId: row.packageId, name: row.name })
                              }
                              aria-label={`Записать значение настройки ${row.packageId}.${row.name} в конфигурацию`}
                              className="text-indigo-600 dark:text-indigo-300 hover:text-indigo-700 text-sm font-medium disabled:opacity-50"
                            >
                              Записать в конфигурацию
                            </button>
                          )}
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {info.deviceId && (
        <div>
          <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
            <Clock className="w-4 h-4 mr-2" /> История настроек приложений
          </h3>
          <div className="bg-gray-50 rounded-lg p-4">
            <button
              type="button"
              onClick={() => setHistoryOpen((open) => !open)}
              aria-expanded={historyOpen}
              className="text-sm font-medium text-indigo-600 dark:text-indigo-300 hover:text-indigo-700"
            >
              {historyOpen ? 'Скрыть историю изменений' : 'Показать историю изменений'}
            </button>

            {historyOpen && (
              <div className="mt-3">
                {history.isLoading && (
                  <p className="text-xs text-gray-500">Загрузка…</p>
                )}
                {history.error && (
                  <p className="text-xs text-red-600 dark:text-red-400" role="alert">
                    Не удалось загрузить историю изменений.
                  </p>
                )}
                {history.data && history.data.content.length === 0 && (
                  <p className="text-xs text-gray-500">
                    Изменений пока не зафиксировано (журнал заполняется при изменении значений
                    на устройстве).
                  </p>
                )}
                {history.data && history.data.content.length > 0 && (
                  <div
                    className="table-scroll max-h-60 overflow-y-auto rt-host"
                    tabIndex={0}
                    role="region"
                    aria-label="История изменений настроек приложений"
                  >
                    <table className="rt min-w-full text-sm">
                      <caption className="sr-only">История изменений настроек приложений</caption>
                      <thead className="text-gray-500">
                        <tr className="sticky top-0 bg-gray-50 text-left">
                          <th scope="col" className="text-left py-1">Когда</th>
                          <th scope="col" className="text-left py-1">Настройка</th>
                          <th scope="col" className="text-left py-1">Значение</th>
                          <th scope="col" className="text-left py-1">Тип</th>
                        </tr>
                      </thead>
                      <tbody>
                        {history.data.content.map((entry) => (
                          <tr key={entry.id} className="border-t border-border align-top">
                            <td data-label="Когда" className="py-1 whitespace-nowrap">
                              {parseServerDate(entry.detectedAt)?.toLocaleString() ?? '—'}
                            </td>
                            <td data-label="Настройка" className="py-1 font-mono text-xs">
                              {entry.packageId}.{entry.name}
                            </td>
                            <td data-label="Значение" className="py-1 break-all">
                              {entry.value ? entry.value : '—'}
                            </td>
                            <td data-label="Тип" className="py-1 whitespace-nowrap">
                              {changeTypeLabel(entry.changeType)}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            )}
          </div>
        </div>
      )}

      {info.location && (info.location.lat || info.location.lon) && (
        <div>
          <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
            <MapPin className="w-4 h-4 mr-2" /> Местоположение
          </h3>
          <div className="bg-gray-50 rounded-lg p-4">
            <InfoRow label="Широта" value={info.location.lat?.toFixed(6)} />
            <InfoRow label="Долгота" value={info.location.lon?.toFixed(6)} />
            {info.location.ts && (
              <InfoRow label="Временная метка" value={new Date(info.location.ts).toLocaleString()} />
            )}
          </div>
        </div>
      )}

      {(info.custom1 || info.custom2 || info.custom3) && (
        <div>
          <h3 className="text-md font-semibold text-gray-800 mb-3">Кастомные поля</h3>
          <div className="bg-gray-50 rounded-lg p-4">
            <InfoRow label="custom1" value={info.custom1} />
            <InfoRow label="custom2" value={info.custom2} />
            <InfoRow label="custom3" value={info.custom3} />
          </div>
        </div>
      )}
    </>
  );
}

// ---------- Секции DetailedInfo (плагин deviceinfo) ----------
function DeviceSection({
  device,
  ip,
  ipSource,
}: {
  device: DetailedInfoDevice;
  ip?: string;
  ipSource?: string;
}) {
  return (
    <div>
      <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
        <Smartphone className="w-4 h-4 mr-2" /> Устройство
      </h3>
      <div className="bg-gray-50 rounded-lg p-4">
        <InfoRow label="Уровень заряда" value={device.batteryLevel != null ? `${device.batteryLevel}%` : undefined} />
        <InfoRow label="Тип зарядки" value={device.batteryCharging} />
        <InfoRow label="Включен Wi-Fi" value={formatBool(device.wifi)} />
        <InfoRow label="Включен GPS" value={formatBool(device.gps)} />

        {/* IP с подписью источника */}
        <InfoRow label={ipSource ? `IP (${ipSource})` : 'IP'} value={ip} />

        <InfoRow label="Keyguard" value={formatBool(device.keyguard)} />
        <InfoRow label="Громкость звонка" value={device.ringVolume} />
        <InfoRow label="Включены мобильные данные" value={formatBool(device.mobileData)} />
        <InfoRow label="Включен Bluetooth" value={formatBool(device.bluetooth)} />
        <InfoRow label="Включен USB-накопитель" value={formatBool(device.usbStorage)} />
        <InfoRow label="Общая память (Мб)" value={device.memoryTotal} />
        <InfoRow label="Свободная память (Мб)" value={device.memoryAvailable} />
      </div>
    </div>
  );
}

function WifiSection({ wifi }: { wifi: DetailedInfoWifi }) {
  return (
    <div>
      <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
        <Wifi className="w-4 h-4 mr-2" /> Wi-Fi
      </h3>
      <div className="bg-gray-50 rounded-lg p-4">
        <InfoRow label="RSSI" value={wifi.rssi} />
        <InfoRow label="SSID" value={wifi.ssid} />
        <InfoRow label="Безопасность" value={wifi.security} />
        <InfoRow label="Состояние" value={wifi.state} />
        <InfoRow label="IP" value={wifi.ip} />
        <InfoRow label="Tx" value={wifi.tx} />
        <InfoRow label="Rx" value={wifi.rx} />
      </div>
    </div>
  );
}

function GpsSection({ gps }: { gps: DetailedInfoGps }) {
  return (
    <div>
      <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
        <MapPin className="w-4 h-4 mr-2" /> GPS
      </h3>
      <div className="bg-gray-50 rounded-lg p-4">
        <InfoRow label="Состояние" value={gps.state} />
        <InfoRow label="Провайдер" value={gps.provider} />
        <InfoRow label="Широта" value={gps.lat != null ? gps.lat.toFixed(6) : undefined} />
        <InfoRow label="Долгота" value={gps.lon != null ? gps.lon.toFixed(6) : undefined} />
        <InfoRow label="Высота" value={gps.alt} />
        <InfoRow label="Скорость" value={gps.speed} />
        <InfoRow label="Курс" value={gps.course} />
      </div>
    </div>
  );
}

function MobileSection({ mobile, title }: { mobile: DetailedInfoMobile; title: string }) {
  return (
    <div>
      <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
        <Signal className="w-4 h-4 mr-2" /> {title}
      </h3>
      <div className="bg-gray-50 rounded-lg p-4">
        <InfoRow label="RSSI" value={mobile.rssi} />
        <InfoRow label="Оператор" value={mobile.carrier} />
        <InfoRow label="Номер" value={mobile.number} />
        <InfoRow label="IMSI" value={mobile.imsi} />
        <InfoRow label="Данные" value={formatBool(mobile.data)} />
        <InfoRow label="IP" value={mobile.ip} />
        <InfoRow label="Состояние" value={mobile.state} />
        <InfoRow label="Состояние SIM" value={mobile.simState} />
        <InfoRow label="Tx" value={mobile.tx} />
        <InfoRow label="Rx" value={mobile.rx} />
      </div>
    </div>
  );
}

function DetailedInfoBlock({ info, index }: { info: DetailedInfo; index?: number }) {
  const ipInfo = resolveDeviceIp(info);

  return (
    <div className="space-y-6">
      {index !== undefined && (
        <h3 className="text-lg font-bold text-gray-800">Запись #{index + 1}</h3>
      )}

      <div>
        <h3 className="text-md font-semibold text-gray-800 mb-3 flex items-center">
          <Clock className="w-4 h-4 mr-2" /> Время
        </h3>
        <div className="bg-gray-50 rounded-lg p-4">
          <InfoRow label="Время (ts)" value={formatDate(info.ts)} />
        </div>
      </div>

      {info.device && (
        <DeviceSection
          device={info.device}
          ip={ipInfo.ip}
          ipSource={ipInfo.source}
        />
      )}

      {info.wifi && <WifiSection wifi={info.wifi} />}
      {info.gps && <GpsSection gps={info.gps} />}
      {info.mobile && <MobileSection mobile={info.mobile} title="Мобильная связь 1" />}
      {info.mobile2 && <MobileSection mobile={info.mobile2} title="Мобильная связь 2" />}
    </div>
  );
}

// ---------- Корневой компонент ----------
export default function DeviceInfoModal({
  isOpen, onClose, deviceInfo, detailedInfo, deviceName, configurationId, canWrite,
}: DeviceInfoModalProps) {
  const titleId = useId();
  // Окно просмотра телеметрии — светлый откат сохранён, как было у прежнего
  // оверлея (`onClick={onClose}` на фоне).
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose, isOpen, true);
  const items: DetailedInfo[] = useMemo(() => {
    if (!detailedInfo) return [];
    if (Array.isArray(detailedInfo)) return detailedInfo;
    try {
      const parsed = JSON.parse(detailedInfo);
      return Array.isArray(parsed) ? parsed : [parsed];
    } catch {
      return [];
    }
  }, [detailedInfo]);

   const baseName = deviceName || deviceInfo?.deviceId || 'device';

  const handleExportCsv = () => {
    const rows = buildInfoRows(deviceInfo, items, deviceName);
    exportToCsv(rows, makeExportFilename(`device-info_${baseName}`, 'csv'));
  };

  const handleExportPdf = () => {
    const rows = buildInfoRows(deviceInfo, items, deviceName);
    exportToPdf(rows, `Детальная информация устройства — ${baseName}`);
  };

  if (!isOpen) return null;

  const hasLegacy = !!deviceInfo && Object.keys(deviceInfo).length > 0;
  const hasDetailed = items.length > 0;
  const canExport = hasLegacy || hasDetailed;

  return (
    <dialog
      ref={dialogRef}
      className="modal-dialog max-w-3xl"
      aria-labelledby={titleId}
      closedby="any"
    >
      <div className="bg-surface max-h-[calc(100dvh-2rem)] flex flex-col">
        <div className="sticky top-0 bg-surface border-b border-border px-4 py-4 flex flex-wrap justify-between items-center gap-2 z-10 sm:px-6">
          <h2 id={titleId} className="text-lg font-bold text-gray-900 min-w-0 sm:text-xl">
            Детальная информация устройства
            {deviceName ? ` — ${deviceName}` : ''}
          </h2>
          <div className="flex items-center gap-2 shrink-0 flex-wrap">
            <button
              onClick={handleExportCsv}
              disabled={!canExport}
              className="inline-flex items-center px-3 py-1.5 text-sm font-medium text-gray-700 bg-surface border border-border rounded-lg hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
              title="Экспорт в CSV"
            >
              <FileSpreadsheet className="w-4 h-4 mr-1.5 text-green-600 dark:text-green-300" />
              CSV
            </button>

            <button
              onClick={handleExportPdf}
              disabled={!canExport}
              className="inline-flex items-center px-3 py-1.5 text-sm font-medium text-gray-700 bg-surface border border-border rounded-lg hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
              title="Экспорт в PDF"
            >
              <FileText className="w-4 h-4 mr-1.5 text-red-600 dark:text-red-300" />
              PDF
            </button>
          <button
            onClick={() => dialogRef.current?.close()}
            aria-label="Закрыть"
            className="touch-target p-1 hover:bg-gray-100 rounded-lg transition-colors"
            title="Закрыть"
          >
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>
        </div>

        <div className="p-6 space-y-8 overflow-auto">
          {!hasLegacy && !hasDetailed && (
            <p className="text-gray-500">Нет данных</p>
          )}

          {hasLegacy && (
            <div className="space-y-6">
              <LegacyInfoSections
                info={deviceInfo!}
                deviceName={deviceName}
                configurationId={configurationId}
                canWrite={canWrite}
              />
            </div>
          )}

          {hasDetailed && (
            <div className="space-y-8">
              <h2 className="text-lg font-bold text-gray-800 border-t pt-4">
                Дополнительная информация
              </h2>
              {items.map((info, idx) => (
                <DetailedInfoBlock
                  key={info.id ?? idx}
                  info={info}
                  index={items.length > 1 ? idx : undefined}
                />
              ))}
            </div>
          )}
        </div>
      </div>
    </dialog>
  );
}
