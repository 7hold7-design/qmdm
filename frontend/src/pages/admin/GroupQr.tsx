import { useMemo, useRef, useState } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { useSearchParams } from 'react-router';
import axios from 'axios';
import toast from 'react-hot-toast';
import {
  QrCode,
  Printer,
  Download,
  AlertTriangle,
  Layers,
  Plus,
  Trash2,
  Upload,
  Loader2,
  Eye,
  EyeOff,
  Signal,
  Wifi,
} from 'lucide-react';
import Collapsible from '../../components/ui/Collapsible';
import SearchSelect, { type SearchSelectOption } from '../../components/ui/SearchSelect';
import { useConfigurations } from '../../api/configurations';
import { useBuildGroupQr, useGroups } from '../../api/groups';
import { useComputeApkSignature } from '../../api/qr';
import { groupPathLabel } from '../../utils/groupTree';
import type { GroupQrRequest } from '../../types';

/** Классы полей — как в остальных формах панели (единый вид, см. 06 §6c). */
const SELECT_CLS =
  'block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5 bg-surface';
const INPUT_CLS =
  'block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5';

/** Экранирование для печатного окна: имя группы вводит администратор — не вставляем как разметку. */
function escapeHtml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

/** Строка «дополнительной записи» bundle: ключ + значение. */
interface ExtraRow {
  id: number;
  key: string;
  value: string;
}

/**
 * Генератор QR-кода развёртывания.
 *
 * <p><b>Что делает страница.</b> Администратор выбирает узел дерева (компанию/проект) и при
 * необходимости настраивает параметры развёртывания: Wi-Fi (SSID, тип защиты, пароль), URL APK DPC
 * (download location), signature checksum (можно посчитать прямо здесь, предзагрузив APK — файл не
 * сохраняется), дополнительные записи {@code PROVISIONING_ADMIN_EXTRAS_BUNDLE} и конфигурацию.
 * По кнопке «Сформировать» панель запрашивает payload
 * ({@code POST /api/groups/{id}/qr-payload}) и показывает QR: «чистое» устройство развернётся
 * сразу в выбранную группу. Группа и конфигурация выбираются с поиском при вводе
 * (`SearchSelect` — нативный {@code <input list>}).
 *
 * <p><b>Про deviceId.</b> В групповом QR <b>конкретного</b> идентификатора устройства нет — код
 * многоразовый; вместо него уходит {@code kz.qurity.mdm.DEVICE_ID_USE} ({@code serial} по умолчанию):
 * устройство определяет свой ID само (серийный номер или IMEI) и <b>не спрашивает</b> его у человека
 * при развёртывании. Устройство должно быть заранее импортировано (авто-создания при enrollment нет),
 * а группа/конфигурация применяются на сервере.
 */
export default function GroupQr() {
  const [searchParams, setSearchParams] = useSearchParams();
  const groupId = searchParams.get('groupId') ?? '';

  const [configurationId, setConfigurationId] = useState('');
  const [deviceIdUse, setDeviceIdUse] = useState('serial');
  const [wifiSsid, setWifiSsid] = useState('');
  const [wifiPassword, setWifiPassword] = useState('');
  const [wifiSecurity, setWifiSecurity] = useState('WPA');
  const [showWifiPassword, setShowWifiPassword] = useState(false);
  const [apnUseConfig, setApnUseConfig] = useState(true);
  const [roamingInQr, setRoamingInQr] = useState(false);
  const [apnEntryName, setApnEntryName] = useState('');
  const [apnName, setApnName] = useState('');
  const [apnUser, setApnUser] = useState('');
  const [apnPassword, setApnPassword] = useState('');
  const [apnAuthType, setApnAuthType] = useState('0');
  const [apnMcc, setApnMcc] = useState('');
  const [apnMnc, setApnMnc] = useState('');
  const [showApnPassword, setShowApnPassword] = useState(false);
  const [downloadLocation, setDownloadLocation] = useState('');
  const [signatureChecksum, setSignatureChecksum] = useState('');
  const [extraRows, setExtraRows] = useState<ExtraRow[]>([]);
  const [apkInfo, setApkInfo] = useState<string | null>(null);

  const { data: groups = [] } = useGroups();
  const { data: configurations = [] } = useConfigurations();

  const buildMut = useBuildGroupQr();
  const checksumMut = useComputeApkSignature();
  const fileRef = useRef<HTMLInputElement | null>(null);
  const rowSeq = useRef(0);

  const selectedGroup = useMemo(
    () => groups.find((group) => group.id === groupId),
    [groups, groupId],
  );

  // Подписи для поиска: у группы — полный путь от корня (он уникален), у конфигурации — имя
  // (имена могут повторяться; SearchSelect добавит различитель).
  const groupOptions: SearchSelectOption[] = useMemo(
    () => groups.map((group) => ({ value: group.id, label: groupPathLabel(group, groups) })),
    [groups],
  );

  const selectedConfiguration = useMemo(
    () => configurations.find((config) => config.id === configurationId),
    [configurations, configurationId],
  );

  const defaultConfigLabel = selectedGroup?.defaultConfigurationName
    ? `По умолчанию у группы: ${selectedGroup.defaultConfigurationName}`
    : 'По умолчанию (как задано у группы)';

  const configOptions: SearchSelectOption[] = useMemo(
    () => [
      { value: '', label: defaultConfigLabel },
      ...configurations.map((config) => ({ value: config.id, label: config.name })),
    ],
    [configurations, defaultConfigLabel],
  );

  // Подсказка по Wi-Fi: пустое поле означает «взять Wi-Fi из выбранной конфигурации».
  const wifiHint = wifiSsid.trim()
    ? undefined
    : selectedConfiguration?.wifiSsid
      ? `Пусто → Wi-Fi из конфигурации: ${selectedConfiguration.wifiSsid}`
      : 'Пусто → Wi-Fi из конфигурации (если он там задан)';

  const setGroup = (id: string) => {
    const next = new URLSearchParams(searchParams);
    if (id) next.set('groupId', id);
    else next.delete('groupId');
    setSearchParams(next, { replace: true });
    // Смена цели сбрасывает показанный QR: он относился к другой группе.
    buildMut.reset();
  };

  const handleBuild = () => {
    if (!groupId) return;
    const extraBundle: Record<string, string> = {};
    for (const row of extraRows) {
      const key = row.key.trim();
      if (key) extraBundle[key] = row.value;
    }
    // APN: по умолчанию «взять из конфигурации» (решает сервер), иначе — ручной ввод.
    // Полупустой ручной APN не отправляем: устройство получило бы непригодную запись.
    if (!apnUseConfig && (!apnEntryName.trim() || !apnName.trim())) {
      toast.error('Для APN заполните «Имя точки» и «APN» — либо включите «взять из конфигурации»');
      return;
    }
    const request: GroupQrRequest = {
      configurationId: configurationId || null,
      // Роуминг в QR: галочка = включить явно; снята = «как в конфигурации» (сервер сам решит).
      allowDataRoaming: roamingInQr ? true : null,
      apn: apnUseConfig
        ? null
        : {            entryName: apnEntryName.trim(),
            apn: apnName.trim(),
            user: apnUser.trim() || null,
            password: apnPassword || null,
            mcc: apnMcc.trim() || null,
            mnc: apnMnc.trim() || null,
            authType: Number(apnAuthType),
          },
      // Чем устройство считает свой ID: без этого клиент спрашивает его у человека
      // (сборка DEVICE_ID_CHOICE="user"), и развёртывание не проходит без ручного ввода.
      deviceIdUse: deviceIdUse || null,
      wifiSsid: wifiSsid.trim() || null,
      // Для открытой сети пароль не отправляем: у неё его нет, а пустое значение
      // мастер настройки считает ошибкой.
      wifiPassword:
        wifiSecurity === 'NONE' ? null : wifiPassword.trim() ? wifiPassword : null,
      wifiSecurity: wifiSsid.trim() ? wifiSecurity : null,
      downloadLocation: downloadLocation.trim() || null,
      signatureChecksum: signatureChecksum.trim() || null,
      extraBundle: Object.keys(extraBundle).length > 0 ? extraBundle : null,
    };
    buildMut.mutate({ groupId, request });
  };

  /** Предзагрузка APK для подсчёта checksum (файл на сервере не сохраняется). */
  const handleComputeChecksum = async (file: File) => {
    try {
      const res = await checksumMut.mutateAsync(file);
      setSignatureChecksum(res.signatureChecksum);
      const label = res.packageName
        ? `${res.packageName}${res.versionName ? ` ${res.versionName}` : ''}`
        : res.bundle
          ? 'split-пакет'
          : 'APK';
      setApkInfo(`Подпись определена: ${label}`);
      toast.success('Контрольная сумма подписи вычислена');
    } catch (err) {
      const message = axios.isAxiosError(err)
        ? (err.response?.data as { message?: string } | undefined)?.message
        : undefined;
      toast.error(message ?? 'Не удалось вычислить контрольную сумму');
    }
  };

  const addExtraRow = () => {
    rowSeq.current += 1;
    setExtraRows((rows) => [...rows, { id: rowSeq.current, key: '', value: '' }]);
  };
  const updateExtraRow = (id: number, patch: Partial<ExtraRow>) =>
    setExtraRows((rows) => rows.map((row) => (row.id === id ? { ...row, ...patch } : row)));
  const removeExtraRow = (id: number) =>
    setExtraRows((rows) => rows.filter((row) => row.id !== id));

  const data = buildMut.data;
  const errorText = buildMut.error
    ? (axios.isAxiosError(buildMut.error)
        ? ((buildMut.error.response?.data as { message?: string } | undefined)?.message ??
          'Не удалось сформировать QR-код')
        : 'Не удалось сформировать QR-код')
    : null;

  const handlePrint = () => {
    if (!data) return;
    const svgElement = document.getElementById('group-qr-svg');
    const svgHtml = svgElement ? svgElement.outerHTML : '';
    const printWindow = window.open('', '', 'width=600,height=700');
    if (!printWindow) return;
    printWindow.document.write(`<html><head><title>QR-код развёртывания</title>
      <style>
        body { display:flex; flex-direction:column; align-items:center; justify-content:center; min-height:100vh; font-family:sans-serif; margin:0; }
        .qr { text-align:center; }
        h2 { margin:0 0 4px; }
        p { color:#555; margin:2px 0; font-size:14px; word-break:break-all; }
      </style></head><body>
        <div class="qr">
          <h2>${escapeHtml(data.groupName)}</h2>
          <p>${escapeHtml(data.groupPath)}</p>
          ${data.configurationName ? `<p>Конфигурация: ${escapeHtml(data.configurationName)}</p>` : ''}
          ${svgHtml}
          <p>${escapeHtml(data.serverUrl)}</p>
        </div>
      </body></html>`);
    printWindow.document.close();
    printWindow.focus();
    setTimeout(() => {
      printWindow.print();
      printWindow.close();
    }, 250);
  };

  /** Скачивание QR как SVG (стандартный Blob — PNG через canvas не используем, гайд закрыт как volatile). */
  const handleDownloadSvg = () => {
    if (!data) return;
    const svgElement = document.getElementById('group-qr-svg');
    if (!svgElement) return;
    const blob = new Blob([svgElement.outerHTML], { type: 'image/svg+xml;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = `qr-${(data.groupPath || 'group').replace(/[^\w.-]+/g, '_')}.svg`;
    document.body.appendChild(anchor);
    anchor.click();
    anchor.remove();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      {/* Заголовок — единый каркас страниц панели (06 §6c): h1 без иконки + пояснение. */}
      <div className="mb-8">
        <h1 className="text-3xl font-bold text-gray-900">Генератор QR-кода</h1>
        <p className="mt-2 text-sm text-gray-600">
          Соберите код развёртывания для узла дерева: «чистое» устройство при сканировании
          развернётся сразу в выбранную группу. Устройство должно быть заранее импортировано.
        </p>
      </div>

      <Collapsible title="Параметры" icon={QrCode} persistKey="group-qr-options" defaultOpen className="mb-6">
        <div className="grid gap-4 sm:grid-cols-2">
          <SearchSelect
            id="qr-group"
            label="Группа (компания / проект)"
            value={groupId}
            options={groupOptions}
            emptyPlaceholder="— начните вводить название —"
            onChange={setGroup}
            hint="Поиск по названию или пути («Sales» или «My Company / Sales»)."
          />
          <SearchSelect
            id="qr-config"
            label="Конфигурация (необязательно)"
            value={configurationId}
            options={configOptions}
            emptyPlaceholder={defaultConfigLabel}
            onChange={setConfigurationId}
            hint="Поиск по названию. Пусто — конфигурация по умолчанию у группы."
          />

          {/* Чем устройство считает свой ID: без этого мастер настройки спросит его у человека. */}
          <div className="sm:col-span-2">
            <label htmlFor="qr-device-id-use" className="block text-sm font-medium text-gray-700 mb-1.5">
              ID устройства при развёртывании
            </label>
            <select
              id="qr-device-id-use"
              className={`${SELECT_CLS} sm:max-w-sm`}
              value={deviceIdUse}
              onChange={(event) => setDeviceIdUse(event.target.value)}
            >
              <option value="serial">По серийному номеру (рекомендуется)</option>
              <option value="imei">По IMEI</option>
            </select>
            <p className="mt-1 text-xs text-gray-500">
              Устройство определит свой номер само и не будет спрашивать его при развёртывании.
              Этот номер должен быть уже импортирован в панель — авто-создания при развёртывании нет.
            </p>
          </div>

          {/* Wi-Fi развёртывания. Пустой SSID = «взять Wi-Fi из выбранной конфигурации». */}
          <div className="sm:col-span-2 rounded-lg border border-border p-4">
            <div className="flex items-center gap-2 text-sm font-medium text-gray-700 mb-3">
              <Wifi className="w-4 h-4" aria-hidden="true" />
              Wi-Fi для развёртывания (необязательно)
            </div>
            <div className="grid gap-4 sm:grid-cols-3">
              <div>
                <label htmlFor="qr-wifi-ssid" className="block text-sm font-medium text-gray-700 mb-1.5">
                  WiFi SSID
                </label>
                <input
                  id="qr-wifi-ssid"
                  type="text"
                  className={`${INPUT_CLS} font-mono`}
                  value={wifiSsid}
                  onChange={(event) => setWifiSsid(event.target.value)}
                  placeholder="имя сети"
                  autoComplete="off"
                  autoCorrect="off"
                  autoCapitalize="none"
                  spellCheck={false}
                />
              </div>
              <div>
                <label htmlFor="qr-wifi-security" className="block text-sm font-medium text-gray-700 mb-1.5">
                  Тип защиты WiFi
                </label>
                <select
                  id="qr-wifi-security"
                  className={SELECT_CLS}
                  value={wifiSecurity}
                  onChange={(event) => setWifiSecurity(event.target.value)}
                >
                  <option value="WPA">WPA / WPA2 / WPA3 (пароль)</option>
                  <option value="WEP">WEP (устаревший)</option>
                  <option value="EAP">EAP (корпоративная)</option>
                  <option value="NONE">Открытая (без пароля)</option>
                </select>
              </div>
              <div>
                <label htmlFor="qr-wifi-password" className="block text-sm font-medium text-gray-700 mb-1.5">
                  WiFi пароль
                </label>
                <div className="flex gap-2">
                  <input
                    id="qr-wifi-password"
                    type={showWifiPassword ? 'text' : 'password'}
                    className={`${INPUT_CLS} font-mono`}
                    value={wifiPassword}
                    onChange={(event) => setWifiPassword(event.target.value)}
                    placeholder={wifiSecurity === 'NONE' ? 'не требуется' : 'пароль сети'}
                    disabled={wifiSecurity === 'NONE'}
                    autoComplete="new-password"
                  />
                  <button
                    type="button"
                    onClick={() => setShowWifiPassword((shown) => !shown)}
                    disabled={wifiSecurity === 'NONE'}
                    aria-label={showWifiPassword ? 'Скрыть пароль' : 'Показать пароль'}
                    className="px-3 py-2.5 border border-border rounded-lg text-gray-500 dark:text-gray-400 hover:bg-gray-50 disabled:opacity-40"
                  >
                    {showWifiPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                  </button>
                </div>
              </div>
            </div>
            <p className="mt-2 text-xs text-gray-500">{wifiHint}</p>
            {wifiSecurity === 'NONE' && (
              <p className="mt-1 text-xs text-amber-700 dark:text-amber-300">
                Открытая сеть: пароль устройствам не передаётся.
              </p>
            )}
          </div>

          {/* APN для развёртывания: нужен, чтобы устройство дошло до сервера ДО первой синхронизации. */}
          <div className="sm:col-span-2 rounded-lg border border-border p-4">
            <div className="flex items-center gap-2 text-sm font-medium text-gray-700 mb-3">
              <Signal className="w-4 h-4" aria-hidden="true" />
              APN для развёртывания (необязательно)
            </div>
            <label className="flex items-start gap-2 text-sm text-gray-700">
              <input
                type="checkbox"
                className="mt-0.5 h-4 w-4 rounded border-border-strong text-indigo-600 dark:text-indigo-300 focus:ring-indigo-500"
                checked={apnUseConfig}
                onChange={(event) => setApnUseConfig(event.target.checked)}
              />
              <span>
                Взять APN из выбранной конфигурации
                <span className="block text-xs text-gray-500">
                  {selectedConfiguration?.apnOverrideEnabled
                    ? `Override APN в конфигурации включён (точек: ${selectedConfiguration.apnSettings?.length ?? 0})`
                    : 'Override APN в конфигурации выключен — такая запись после первой синхронизации будет снята'}
                </span>
              </span>
            </label>
            {!apnUseConfig && (
              <div className="mt-4 grid gap-4 sm:grid-cols-3">
                <div>
                  <label htmlFor="qr-apn-name" className="block text-sm font-medium text-gray-700 mb-1.5">
                    Имя точки *
                  </label>
                  <input
                    id="qr-apn-name"
                    type="text"
                    className={`${INPUT_CLS} font-mono`}
                    value={apnEntryName}
                    onChange={(event) => setApnEntryName(event.target.value)}
                    placeholder="Qrity"
                    maxLength={64}
                    autoComplete="off"
                    spellCheck={false}
                  />
                </div>
                <div>
                  <label htmlFor="qr-apn-apn" className="block text-sm font-medium text-gray-700 mb-1.5">
                    APN *
                  </label>
                  <input
                    id="qr-apn-apn"
                    type="text"
                    className={`${INPUT_CLS} font-mono`}
                    value={apnName}
                    onChange={(event) => setApnName(event.target.value)}
                    placeholder="internet.operator.kz"
                    maxLength={100}
                    autoComplete="off"
                    spellCheck={false}
                  />
                </div>
                <div>
                  <label htmlFor="qr-apn-auth" className="block text-sm font-medium text-gray-700 mb-1.5">
                    Тип авторизации
                  </label>
                  <select
                    id="qr-apn-auth"
                    className={SELECT_CLS}
                    value={apnAuthType}
                    onChange={(event) => setApnAuthType(event.target.value)}
                  >
                    <option value="0">Нет (NONE)</option>
                    <option value="1">PAP</option>
                    <option value="2">CHAP</option>
                    <option value="3">PAP или CHAP</option>
                  </select>
                </div>
                <div>
                  <label htmlFor="qr-apn-user" className="block text-sm font-medium text-gray-700 mb-1.5">
                    Пользователь
                  </label>
                  <input
                    id="qr-apn-user"
                    type="text"
                    className={`${INPUT_CLS} font-mono`}
                    value={apnUser}
                    onChange={(event) => setApnUser(event.target.value)}
                    maxLength={64}
                    autoComplete="off"
                    spellCheck={false}
                  />
                </div>
                <div>
                  <label htmlFor="qr-apn-password" className="block text-sm font-medium text-gray-700 mb-1.5">
                    Пароль
                  </label>
                  <div className="flex gap-2">
                    <input
                      id="qr-apn-password"
                      type={showApnPassword ? 'text' : 'password'}
                      className={`${INPUT_CLS} font-mono`}
                      value={apnPassword}
                      onChange={(event) => setApnPassword(event.target.value)}
                      maxLength={64}
                      autoComplete="new-password"
                    />
                    <button
                      type="button"
                      onClick={() => setShowApnPassword((shown) => !shown)}
                      aria-label={showApnPassword ? 'Скрыть пароль' : 'Показать пароль'}
                      className="px-3 py-2.5 border border-border rounded-lg text-gray-500 dark:text-gray-400 hover:bg-gray-50"
                    >
                      {showApnPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                    </button>
                  </div>
                </div>
                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label htmlFor="qr-apn-mcc" className="block text-sm font-medium text-gray-700 mb-1.5">
                      MCC
                    </label>
                    <input
                      id="qr-apn-mcc"
                      type="text"
                      inputMode="numeric"
                      className={`${INPUT_CLS} font-mono`}
                      value={apnMcc}
                      onChange={(event) => setApnMcc(event.target.value)}
                      placeholder="401"
                      maxLength={3}
                      autoComplete="off"
                      spellCheck={false}
                    />
                  </div>
                  <div>
                    <label htmlFor="qr-apn-mnc" className="block text-sm font-medium text-gray-700 mb-1.5">
                      MNC
                    </label>
                    <input
                      id="qr-apn-mnc"
                      type="text"
                      inputMode="numeric"
                      className={`${INPUT_CLS} font-mono`}
                      value={apnMnc}
                      onChange={(event) => setApnMnc(event.target.value)}
                      placeholder="01"
                      maxLength={3}
                      autoComplete="off"
                      spellCheck={false}
                    />
                  </div>
                </div>
              </div>
            )}
            <label className="mt-3 flex items-start gap-2 text-sm text-gray-700">
              <input
                type="checkbox"
                className="mt-0.5 h-4 w-4 rounded border-border-strong text-indigo-600 dark:text-indigo-300 focus:ring-indigo-500"
                checked={roamingInQr}
                onChange={(event) => setRoamingInQr(event.target.checked)}
              />
              <span>
                Разрешить данные в роуминге при развёртывании
                <span className="block text-xs text-gray-500">
                  Нужно, если точка доступа оператора работает только в роуминге (сервер MDM доступен
                  лишь через неё). Снятая галочка означает «как задано в конфигурации».
                </span>
              </span>
            </label>
            <p className="mt-2 text-xs text-gray-500">
              APN применяется устройством <b>сразу при развёртывании</b> — до синхронизации конфигурации
              (нужен Device Owner и Android 9+). Пароль в панель не возвращается. APN из QR нужно
              <b> продублировать в конфигурации группы</b>: после первой синхронизации владельцем записи
              становится конфигурация, и «лишний» APN будет снят.
            </p>
          </div>

          <div className="sm:col-span-2">
            <label htmlFor="qr-download" className="block text-sm font-medium text-gray-700 mb-1.5">
              Download location — URL APK лаунчера (необязательно)
            </label>
            <input
              id="qr-download"
              type="url"
              inputMode="url"
              className={INPUT_CLS}
              value={downloadLocation}
              onChange={(event) => setDownloadLocation(event.target.value)}
              placeholder="по умолчанию — APK лаунчера из раздела «Приложения»"
            />
            <p className="mt-1 text-xs text-gray-500">
              Указывайте, только если APK ещё не заведён в панели. Адрес должен начинаться с http(s).
            </p>
          </div>

          <div className="sm:col-span-2">
            <label htmlFor="qr-checksum" className="block text-sm font-medium text-gray-700 mb-1.5">
              Admin signature checksum (необязательно)
            </label>
            <div className="flex flex-col sm:flex-row gap-2">
              <input
                id="qr-checksum"
                type="text"
                spellCheck={false}
                className={`${INPUT_CLS} font-mono`}
                value={signatureChecksum}
                onChange={(event) => {
                  setSignatureChecksum(event.target.value);
                  setApkInfo(null);
                }}
                placeholder="по умолчанию — подпись из APK в разделе «Приложения»"
              />
              <button
                type="button"
                onClick={() => fileRef.current?.click()}
                disabled={checksumMut.isPending}
                className="inline-flex items-center justify-center gap-1.5 px-4 py-2.5 border border-border rounded-lg text-sm whitespace-nowrap hover:bg-gray-50 disabled:opacity-60"
              >
                {checksumMut.isPending ? (
                  <Loader2 className="w-4 h-4 animate-spin" />
                ) : (
                  <Upload className="w-4 h-4" />
                )}
                Посчитать из APK
              </button>
              <input
                ref={fileRef}
                type="file"
                accept=".apk,.apks,.xapk,.apkm,application/vnd.android.package-archive"
                className="hidden"
                onChange={(event) => {
                  const file = event.target.files?.[0];
                  event.target.value = '';
                  if (file) void handleComputeChecksum(file);
                }}
              />
            </div>
            <p className="mt-1 text-xs text-gray-500">
              {apkInfo ?? 'APK предзагружается только для подсчёта — файл на сервере не сохраняется.'}
            </p>
          </div>
        </div>

        {/* Дополнительные записи ADMIN_EXTRAS_BUNDLE */}
        <div className="mt-6 pt-4 border-t border-border">
          <div className="flex items-center justify-between gap-3 mb-2">
            <span className="text-sm font-medium text-gray-700">Extra bundle (дополнительные записи)</span>
            <button
              type="button"
              onClick={addExtraRow}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 border border-border rounded-lg text-xs hover:bg-gray-50"
            >
              <Plus className="w-3.5 h-3.5" /> Добавить запись
            </button>
          </div>
          <p className="text-xs text-gray-500 mb-2">
            Записи добавляются в <code>PROVISIONING_ADMIN_EXTRAS_BUNDLE</code>. Ключи, которыми
            управляет генератор (<span className="font-mono">BASE_URL</span>,{' '}
            <span className="font-mono">DEVICE_ID</span>, <span className="font-mono">DEVICE_ID_USE</span>,{' '}
            <span className="font-mono">GROUP</span>, <span className="font-mono">CONFIG</span>,{' '}
            <span className="font-mono">SERVER_PROJECT</span>{' '}
            <span className="font-mono">SECONDARY_BASE_URL</span>, mdmServerUrl), задаются полями формы
            выше — в bundle они игнорируются.
          </p>
          {extraRows.length === 0 ? (
            <p className="text-xs text-gray-500">Дополнительных записей нет.</p>
          ) : (
            <div className="space-y-2">
              {extraRows.map((row) => (
                <div key={row.id} className="flex flex-col sm:flex-row gap-2">
                  <input
                    type="text"
                    aria-label="Ключ записи"
                    className={`${INPUT_CLS} font-mono sm:w-2/5`}
                    value={row.key}
                    onChange={(event) => updateExtraRow(row.id, { key: event.target.value })}
                    placeholder="ключ (напр. kz.qurity.mdm.OPEN_WIFI)"
                  />
                  <input
                    type="text"
                    aria-label="Значение записи"
                    className={`${INPUT_CLS} font-mono flex-1`}
                    value={row.value}
                    onChange={(event) => updateExtraRow(row.id, { value: event.target.value })}
                    placeholder="значение"
                  />
                  <button
                    type="button"
                    onClick={() => removeExtraRow(row.id)}
                    aria-label="Удалить запись"
                    className="self-start sm:self-center p-2 rounded hover:bg-red-50 dark:bg-red-500/10 text-red-500 dark:text-red-400"
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>

        <div className="mt-6 flex flex-wrap items-center gap-3">
          <button
            type="button"
            onClick={handleBuild}
            disabled={!groupId || buildMut.isPending}
            className="inline-flex items-center gap-1.5 px-5 py-2.5 bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg text-sm font-medium disabled:opacity-60"
          >
            {buildMut.isPending ? (
              <Loader2 className="w-4 h-4 animate-spin" />
            ) : (
              <QrCode className="w-4 h-4" />
            )}
            Сформировать QR-код
          </button>
          {!groupId && <span className="text-xs text-gray-500">Сначала выберите группу.</span>}
        </div>
      </Collapsible>

      {buildMut.isPending ? (
        <div className="bg-surface rounded-xl shadow-sm border border-border p-12 text-center text-gray-500 animate-pulse">
          Генерация QR-кода…
        </div>
      ) : errorText ? (
        <div
          role="alert"
          className="bg-surface rounded-xl shadow-sm border border-red-200 dark:border-red-500/30 p-6 flex items-start gap-3"
        >
          <AlertTriangle className="h-5 w-5 text-red-500 dark:text-red-400 mt-0.5 shrink-0" aria-hidden="true" />
          <div>
            <p className="font-medium text-gray-900">Не удалось сформировать QR-код</p>
            <p className="text-sm text-gray-600 mt-1">{errorText}</p>
          </div>
        </div>
      ) : data ? (
        <div className="bg-surface rounded-xl shadow-sm border border-border p-6 flex flex-col items-center gap-6 sm:flex-row sm:items-start">
          <div className="bg-white p-4 rounded-xl border border-border shrink-0">
            <QRCodeSVG
              id="group-qr-svg"
              value={data.payload}
              size={240}
              level="M"
              fgColor="#111827"
              bgColor="#ffffff"
              includeMargin={false}
              className="h-auto w-full max-w-[240px]"
            />
          </div>
          <div className="min-w-0 flex-1 w-full">
            <div className="flex items-center gap-2 text-gray-900">
              <Layers className="w-4 h-4 text-indigo-500 dark:text-indigo-400 shrink-0" aria-hidden="true" />
              <span className="font-semibold truncate">{data.groupName}</span>
            </div>
            <dl className="mt-3 text-sm text-gray-600 space-y-1.5">
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">Путь группы</dt>
                <dd className="font-mono break-words">{data.groupPath}</dd>
              </div>
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">Конфигурация</dt>
                <dd>{data.configurationName ?? 'по умолчанию у группы'}</dd>
              </div>
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">ID устройства</dt>
                <dd>
                  {data.deviceIdUse === 'imei'
                    ? 'по IMEI (устройство определяет само)'
                    : data.deviceIdUse
                      ? 'по серийному номеру (устройство определяет само)'
                      : 'задан явно в QR'}
                </dd>
              </div>
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">APN</dt>
                <dd className="font-mono break-words">
                  {data.apnNames && data.apnNames.length > 0
                    ? `${data.apnNames.join(', ')} (${
                        data.apnSource === 'CONFIG' ? 'из конфигурации' : 'задан вручную'
                      })`
                    : 'нет'}
                </dd>
              </div>
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">Роуминг</dt>
                <dd>{data.allowDataRoaming ? 'разрешена передача данных в роуминге' : 'в QR не задан'}</dd>
              </div>
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">Wi-Fi</dt>
                <dd className="font-mono break-words">
                  {data.wifiSsid ? `${data.wifiSsid} (${data.wifiSecurity ?? '—'})` : 'не задан'}
                </dd>
              </div>
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">Download location</dt>
                <dd className="font-mono break-all">{data.downloadLocation ?? '—'}</dd>
              </div>
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">Signature checksum</dt>
                <dd className="font-mono break-all">{data.signatureChecksum ?? '—'}</dd>
              </div>
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">Extra bundle</dt>
                <dd className="font-mono break-words">
                  {data.extraKeys && data.extraKeys.length > 0 ? data.extraKeys.join(', ') : 'нет'}
                </dd>
              </div>
              <div className="flex gap-2">
                <dt className="text-gray-500 w-36 shrink-0">Сервер</dt>
                <dd className="break-all">{data.serverUrl}</dd>
              </div>
            </dl>
            {data.ignoredExtraKeys && data.ignoredExtraKeys.length > 0 && (
              <p className="mt-4 flex items-start gap-2 rounded-lg border border-amber-200 dark:border-amber-500/30 bg-amber-50 dark:bg-amber-500/10 px-3 py-2 text-xs text-amber-800 dark:text-amber-300">
                <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                <span>
                  В QR <b>не попали</b> записи:{' '}
                  <span className="font-mono">{data.ignoredExtraKeys.join(', ')}</span>. Этими ключами
                  управляет генератор (адрес сервера, группа, конфигурация, ID устройства) — они
                  задаются полями формы выше, а не extra bundle.
                </span>
              </p>
            )}
            <div className="mt-5 flex flex-wrap gap-2">
              <button
                type="button"
                onClick={handlePrint}
                className="inline-flex items-center gap-1.5 px-4 py-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg text-sm font-medium"
              >
                <Printer className="w-4 h-4" /> Распечатать
              </button>
              <button
                type="button"
                onClick={handleDownloadSvg}
                className="inline-flex items-center gap-1.5 px-4 py-2 border border-border rounded-lg text-sm hover:bg-gray-50"
              >
                <Download className="w-4 h-4" /> Скачать SVG
              </button>
            </div>
          </div>
        </div>
      ) : (
        <div className="bg-surface rounded-xl shadow-sm border border-border p-12 text-center">
          <QrCode className="h-10 w-10 text-gray-300 mx-auto mb-3" aria-hidden="true" />
          <p className="text-gray-500">
            Выберите группу и нажмите «Сформировать QR-код» — результат появится здесь.
          </p>
        </div>
      )}
    </div>
  );
}

