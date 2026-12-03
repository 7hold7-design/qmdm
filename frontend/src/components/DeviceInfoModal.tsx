import { useId, useMemo } from 'react';
import {
  X, Smartphone, Cpu, Battery, Wifi, MapPin, Activity, Signal, Clock, FileSpreadsheet, FileText,
} from 'lucide-react';
import type {
  DeviceInfo,
  DetailedInfo,
  DetailedInfoDevice,
  DetailedInfoWifi,
  DetailedInfoGps,
  DetailedInfoMobile,
} from '../types';

import { buildInfoRows } from '../utils/buildInfoRows';
import { exportToCsv, makeExportFilename } from '../utils/exportCsv';
import { exportToPdf } from '../utils/exportPdf';
import { useModalDialog } from '../hooks/useModalDialog';

interface DeviceInfoModalProps {
  isOpen: boolean;
  onClose: () => void;
  deviceInfo?: DeviceInfo;
  detailedInfo?: DetailedInfo[] | string | null;
  deviceName?: string;
}

const InfoRow = ({
  label, value,
}: { label: string; value?: string | number | boolean | null }) => (
  <div className="flex justify-between py-2 border-b border-gray-100">
    <span className="text-sm font-medium text-gray-500">{label}</span>
    <span className="text-sm text-gray-900 break-all text-right">{value ?? '—'}</span>
  </div>
);

const formatBool = (v?: boolean | null) =>
  v === undefined || v === null ? '—' : v ? 'Да' : 'Нет';

const formatDate = (ts?: number | null) =>
  ts ? new Date(ts).toLocaleString() : '—';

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
function LegacyInfoSections({ info, deviceName }: { info: DeviceInfo; deviceName?: string }) {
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
          <div className="bg-gray-50 rounded-lg p-4 max-h-60 overflow-auto">
            <table className="min-w-full text-sm">
              <thead className="text-gray-500">
                <tr>
                  <th className="text-left py-1">Название</th>
                  <th className="text-left py-1">Пакет</th>
                  <th className="text-left py-1">Версия</th>
                </tr>
              </thead>
              <tbody>
                {info.applications.map((app, idx) => (
                  <tr key={idx} className="border-t border-gray-200">
                    <td className="py-1">{app.name || '—'}</td>
                    <td className="py-1">{app.pkg || '—'}</td>
                    <td className="py-1">{app.version || app.versionCode || '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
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
  isOpen, onClose, deviceInfo, detailedInfo, deviceName,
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
        <div className="sticky top-0 bg-surface border-b border-gray-200 px-4 py-4 flex flex-wrap justify-between items-center gap-2 z-10 sm:px-6">
          <h2 id={titleId} className="text-lg font-bold text-gray-900 min-w-0 sm:text-xl">
            Детальная информация устройства
            {deviceName ? ` — ${deviceName}` : ''}
          </h2>
          <div className="flex items-center gap-2 shrink-0 flex-wrap">
            <button
              onClick={handleExportCsv}
              disabled={!canExport}
              className="inline-flex items-center px-3 py-1.5 text-sm font-medium text-gray-700 bg-surface border border-gray-200 rounded-lg hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
              title="Экспорт в CSV"
            >
              <FileSpreadsheet className="w-4 h-4 mr-1.5 text-green-600 dark:text-green-300" />
              CSV
            </button>

            <button
              onClick={handleExportPdf}
              disabled={!canExport}
              className="inline-flex items-center px-3 py-1.5 text-sm font-medium text-gray-700 bg-surface border border-gray-200 rounded-lg hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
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
              <LegacyInfoSections info={deviceInfo!} deviceName={deviceName} />
            </div>
          )}

          {hasDetailed && (
            <div className="space-y-8">
              <h2 className="text-lg font-bold text-gray-800 border-t pt-4">
                Данные плагина deviceinfo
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
