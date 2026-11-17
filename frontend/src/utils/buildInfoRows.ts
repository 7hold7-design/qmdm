import type { DeviceInfo, DetailedInfo } from '../types';

export interface InfoExportRow {
  section: string;
  field: string;
  value: string;
}

const EMPTY = '—';

const fmtBool = (v?: boolean | null) =>
  v === undefined || v === null ? EMPTY : v ? 'Да' : 'Нет';

const fmt = (v?: string | number | boolean | null) => {
  if (v === undefined || v === null || v === '') return EMPTY;
  if (typeof v === 'boolean') return fmtBool(v);
  return String(v);
};

const PERMISSION_LABELS = [
  'Администратор устройства',
  'Наложение поверх других окон',
  'Доступ к истории использования',
  'Доступ к специальным возможностям',
] as const;

export function buildInfoRows(
  deviceInfo?: DeviceInfo,
  detailedInfo?: DetailedInfo[],
  deviceName?: string,
): InfoExportRow[] {
  const rows: InfoExportRow[] = [];
  const add = (section: string, field: string, value: unknown) =>
    rows.push({ section, field, value: fmt(value as string | number | boolean | null | undefined) });

  // ==================== DeviceInfo (/public/sync/info) ====================
  if (deviceInfo && Object.keys(deviceInfo).length > 0) {
    add('Основное', 'Название', deviceName);
    add('Основное', 'Device ID', deviceInfo.deviceId);
    add('Основное', 'Модель', deviceInfo.model);
    add('Основное', 'Производитель', deviceInfo.manufacturer);
    add('Основное', 'Android версия', deviceInfo.androidVersion);
    add('Основное', 'Уровень API', deviceInfo.apiLevel);
    add('Основное', 'MDM режим', deviceInfo.mdmMode);
    add('Основное', 'Режим киоска', deviceInfo.kioskMode);

    // Разрешения
    const perms = deviceInfo.permissions;
    if (perms && perms.length > 0) {
      PERMISSION_LABELS.forEach((label, idx) => {
        const raw = perms[idx];
        const v = raw === 0 || raw === 1 ? (raw === 1 ? 'Да' : 'Нет') : undefined;
        add('Основное', label, v);
      });
    }

    add('Аппаратные средства', 'IMEI', deviceInfo.imei);
    add('Аппаратные средства', 'IMEI2', deviceInfo.imei2);
    add('Аппаратные средства', 'Телефон', deviceInfo.phone);
    add('Аппаратные средства', 'Телефон 2', deviceInfo.phone2);
    add('Аппаратные средства', 'ICCID', deviceInfo.iccid);
    add('Аппаратные средства', 'ICCID2', deviceInfo.iccid2);
    add('Аппаратные средства', 'IMSI', deviceInfo.imsi);
    add('Аппаратные средства', 'IMSI2', deviceInfo.imsi2);
    add('Аппаратные средства', 'Серийный номер', deviceInfo.serial);
    add('Аппаратные средства', 'Процессор', deviceInfo.cpu);

    const charging =
      deviceInfo.batteryCharging === 'usb' ? 'USB'
        : deviceInfo.batteryCharging === 'ac' ? 'Сеть'
        : deviceInfo.batteryCharging === 'wireless' ? 'Беспроводная'
        : deviceInfo.batteryCharging;

    add('Питание', 'Уровень заряда',
      deviceInfo.batteryLevel != null ? `${deviceInfo.batteryLevel}%` : undefined);
    add('Питание', 'Зарядка', charging);

    if (deviceInfo.applications && deviceInfo.applications.length > 0) {
      deviceInfo.applications.forEach((app, i) => {
        add(
          `Приложения (${deviceInfo.applications!.length})`,
          `${i + 1}. ${app.name || app.pkg || 'Приложение'}`,
          `${app.pkg || ''}${app.version ? ` v${app.version}` : ''}${app.versionCode ? ` (${app.versionCode})` : ''}`,
        );
      });
    }

    if (deviceInfo.location && (deviceInfo.location.lat || deviceInfo.location.lon)) {
      add('Местоположение', 'Широта', deviceInfo.location.lat?.toFixed(6));
      add('Местоположение', 'Долгота', deviceInfo.location.lon?.toFixed(6));
      add('Местоположение', 'Временная метка',
        deviceInfo.location.ts ? new Date(deviceInfo.location.ts).toLocaleString('ru-RU') : undefined);
    }

    if (deviceInfo.custom1 || deviceInfo.custom2 || deviceInfo.custom3) {
      add('Кастомные поля', 'custom1', deviceInfo.custom1);
      add('Кастомные поля', 'custom2', deviceInfo.custom2);
      add('Кастомные поля', 'custom3', deviceInfo.custom3);
    }
  }

  // ==================== DetailedInfo (плагин deviceinfo) ====================
  if (detailedInfo && detailedInfo.length > 0) {
    detailedInfo.forEach((info, idx) => {
      const prefix = detailedInfo.length > 1 ? `Запись #${idx + 1} · ` : '';
      const s = (name: string) => `${prefix}${name}`;

      add(s('Общее'), 'ID', info.id);
      add(s('Общее'), 'Время (ts)',
        info.ts ? new Date(info.ts).toLocaleString('ru-RU') : undefined);

      if (info.device) {
  const d = info.device;

  // выбираем IP по приоритету: wifi → mobile → mobile2 → device
  const ipInfo = [
    { ip: info.wifi?.ip,    source: 'Wi-Fi' },
    { ip: info.mobile?.ip,  source: 'Мобильная связь 1' },
    { ip: info.mobile2?.ip, source: 'Мобильная связь 2' },
    { ip: d.ip,             source: 'Устройство' },
  ].find(c => c.ip && c.ip.trim() !== '');

  add(s('Устройство'), 'Уровень заряда', d.batteryLevel != null ? `${d.batteryLevel}%` : undefined);
  add(s('Устройство'), 'Зарядка', d.batteryCharging);
  add(s('Устройство'), 'Wi-Fi', d.wifi);
  add(s('Устройство'), 'GPS', d.gps);

  add(
    s('Устройство'),
    ipInfo?.source ? `IP (${ipInfo.source})` : 'IP',
    ipInfo?.ip,
  );

  add(s('Устройство'), 'Keyguard', d.keyguard);
  add(s('Устройство'), 'Громкость звонка', d.ringVolume);
  add(s('Устройство'), 'Мобильные данные', d.mobileData);
  add(s('Устройство'), 'Bluetooth', d.bluetooth);
  add(s('Устройство'), 'USB накопитель', d.usbStorage);
  add(s('Устройство'), 'Память всего', d.memoryTotal);
  add(s('Устройство'), 'Память доступно', d.memoryAvailable);
}

      if (info.wifi) {
        const w = info.wifi;
        const ssid = !w.ssid || w.ssid === '<unknown ssid>' || w.ssid === '0x' ? undefined : w.ssid;
        add(s('Wi-Fi'), 'RSSI', w.rssi);
        add(s('Wi-Fi'), 'SSID', ssid);
        add(s('Wi-Fi'), 'Безопасность', w.security);
        add(s('Wi-Fi'), 'Состояние', w.state);
        add(s('Wi-Fi'), 'IP', w.ip);
        add(s('Wi-Fi'), 'Tx', w.tx);
        add(s('Wi-Fi'), 'Rx', w.rx);
      }

      if (info.gps) {
        const g = info.gps;
        add(s('GPS'), 'Состояние', g.state);
        add(s('GPS'), 'Провайдер', g.provider);
        add(s('GPS'), 'Широта', g.lat != null ? g.lat.toFixed(6) : undefined);
        add(s('GPS'), 'Долгота', g.lon != null ? g.lon.toFixed(6) : undefined);
        add(s('GPS'), 'Высота', g.alt);
        add(s('GPS'), 'Скорость', g.speed);
        add(s('GPS'), 'Курс', g.course);
      }

      if (info.mobile) {
        const m = info.mobile;
        const t = s('Мобильная связь 1');
        add(t, 'RSSI', m.rssi);
        add(t, 'Оператор', m.carrier);
        add(t, 'Номер', m.number);
        add(t, 'IMSI', m.imsi);
        add(t, 'Данные', m.data);
        add(t, 'IP', m.ip);
        add(t, 'Состояние', m.state);
        add(t, 'Состояние SIM', m.simState);
        add(t, 'Tx', m.tx);
        add(t, 'Rx', m.rx);
      }

      if (info.mobile2) {
        const m = info.mobile2;
        const t = s('Мобильная связь 2');
        add(t, 'RSSI', m.rssi);
        add(t, 'Оператор', m.carrier);
        add(t, 'Номер', m.number);
        add(t, 'IMSI', m.imsi);
        add(t, 'Данные', m.data);
        add(t, 'IP', m.ip);
        add(t, 'Состояние', m.state);
        add(t, 'Состояние SIM', m.simState);
        add(t, 'Tx', m.tx);
        add(t, 'Rx', m.rx);
      }
    });
  }

  return rows;
}
