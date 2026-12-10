import { ShieldAlert, MapPin, Route, Bell, FolderDown, Archive, KeyRound, Target } from 'lucide-react';
import toast from 'react-hot-toast';
import { useMapSettings, useUpdateMapSettings } from '../api/settings';
import { useAlertSettings, useUpdateAlertSettings } from '../api/alertSettings';
import { useArtifactSettings, useUpdateArtifactSettings } from '../api/artifacts';
import { useRetentionSettings, useUpdateRetentionSettings } from '../api/retentionSettings';
import { useTrackMatchingSettings, useUpdateTrackMatchingSettings } from '../api/trackMatchingSettings';
import { useLocationSettings, useUpdateLocationSettings } from '../api/locationSettings';
import { getApiErrorMessage } from '../utils/apiError';
import { useAuth } from '../contexts/auth';
import MapSettingsForm from '../components/settings/MapSettingsForm';
import AlertSettingsForm from '../components/settings/AlertSettingsForm';
import ArtifactSettingsForm from '../components/settings/ArtifactSettingsForm';
import RetentionSettingsForm from '../components/settings/RetentionSettingsForm';
import LicenseStatusCard from '../components/settings/LicenseStatusCard';
import TrackMatchingSettingsForm from '../components/settings/TrackMatchingSettingsForm';
import LocationSettingsForm from '../components/settings/LocationSettingsForm';
import Collapsible from '../components/ui/Collapsible';
import type {
  AlertSettings,
  ArtifactSettings,
  LocationSettings,
  MapSettings,
  RetentionSettings,
  TrackMatchingSettings,
} from '../types';

/**
 * Раздел «Настройки» панели.
 *
 * Здесь меняются несекретные параметры контура, влияющие на отображение и оповещения:
 * источник тайлов карты геолокации и каналы доставки оповещений (флаги, получатели,
 * срок хранения). Значения хранятся в БД (`app_settings`), поэтому применяются без
 * пересборки frontend и перезапуска backend.
 *
 * Права: чтение — все роли, изменение — только ADMIN (проверяется на сервере,
 * дублируется скрытием кнопок в формах).
 */
export default function SettingsPage() {
  const { user } = useAuth();
  const isAdmin = user?.roles?.includes('ROLE_ADMIN') ?? false;

  const { data, isLoading, isError } = useMapSettings();
  const updateMut = useUpdateMapSettings();
  const { data: alertData, isLoading: alertLoading, isError: alertError } = useAlertSettings();
  const updateAlertMut = useUpdateAlertSettings();

  const { data: artifactData, isLoading: artifactLoading, isError: artifactError } = useArtifactSettings();
  const updateArtifactMut = useUpdateArtifactSettings();

  const { data: retentionData, isLoading: retentionLoading, isError: retentionError } = useRetentionSettings();
  const updateRetentionMut = useUpdateRetentionSettings();

  const { data: matchingData, isLoading: matchingLoading, isError: matchingError } = useTrackMatchingSettings();
  const updateMatchingMut = useUpdateTrackMatchingSettings();

  const { data: locationData, isLoading: locationLoading, isError: locationError } = useLocationSettings();
  const updateLocationMut = useUpdateLocationSettings();

  const handleSaveLocation = async (next: LocationSettings) => {
    try {
      await updateLocationMut.mutateAsync(next);
      toast.success('Настройки геолокации сохранены');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось сохранить настройки геолокации'));
    }
  };

  const handleSaveMatching = async (next: TrackMatchingSettings) => {
    try {
      await updateMatchingMut.mutateAsync(next);
      toast.success('Настройки привязки трека сохранены');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось сохранить настройки привязки'));
    }
  };

  const handleSaveRetention = async (next: RetentionSettings) => {
    try {
      await updateRetentionMut.mutateAsync(next);
      toast.success('Политики хранения сохранены');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось сохранить политики хранения'));
    }
  };

  const handleSaveArtifacts = async (next: ArtifactSettings) => {
    try {
      await updateArtifactMut.mutateAsync(next);
      toast.success('Настройки удалённой поддержки сохранены');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось сохранить настройки'));
    }
  };

  const handleSave = async (next: MapSettings) => {
    try {
      await updateMut.mutateAsync(next);
      toast.success('Настройки карты сохранены');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось сохранить настройки'));
    }
  };

  const handleSaveAlerts = async (next: AlertSettings) => {
    try {
      await updateAlertMut.mutateAsync(next);
      toast.success('Настройки оповещений сохранены');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось сохранить настройки оповещений'));
    }
  };

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8">
        <h1 className="text-3xl font-bold text-gray-900">Настройки</h1>
        <p className="mt-2 text-sm text-gray-600">
          Параметры панели, которые применяются без пересборки приложения.
        </p>
      </div>

      <Collapsible title="Карта геолокации" icon={MapPin} persistKey="settings-map" defaultOpen>
        <p className="text-sm text-gray-600 mb-4">
          Источник растровых тайлов для карты трека устройства. Значение хранится в базе
          и применяется ко всем картам панели сразу.
        </p>

        {isLoading ? (
          <div className="py-8 text-center text-gray-500">Загрузка...</div>
        ) : isError || !data ? (
          <div className="flex items-start space-x-2 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg p-3">
            <ShieldAlert className="h-4 w-4 text-amber-600 dark:text-amber-300 mt-0.5 flex-shrink-0" />
            <p className="text-xs text-amber-800 dark:text-amber-300">
              Не удалось загрузить настройки. Используется внешний тайлсервер OpenStreetMap
              по умолчанию.
            </p>
          </div>
        ) : (
          <MapSettingsForm
            key={`${data.kind}|${data.tilesUrl}|${data.styleUrl}|${data.maxNativeZoom}|${data.attribution}`}
            value={data}
            saving={updateMut.isPending}
            canEdit={isAdmin}
            onSubmit={handleSave}
          />
        )}

        <p className="mt-6 text-xs text-gray-400">
          Приоритет источников: значения из базы → внешний OpenStreetMap (по умолчанию).
          Если источник недоступен из сети панели, карта покажет серый слой — данные трека
          в таблице ниже остаются корректными.
        </p>
      </Collapsible>

      <Collapsible title="Привязка трека к дорогам" icon={Route} persistKey="settings-track-matching" className="mt-6" defaultOpen>
        <p className="text-sm text-gray-600 mb-4">
          «Притягивание» линии трека к дорожной сети, чтобы маршрут читался глазами.
          Это представление, а не данные: координаты в БД не меняются, а привязка может
          ошибаться (дворы, парковки, пешеходные зоны). Выключена по умолчанию.
        </p>

        {matchingLoading ? (
          <div className="py-8 text-center text-gray-500">Загрузка...</div>
        ) : matchingError || !matchingData ? (
          <div className="flex items-start space-x-2 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg p-3">
            <ShieldAlert className="h-4 w-4 text-amber-600 dark:text-amber-300 mt-0.5 flex-shrink-0" />
            <p className="text-xs text-amber-800 dark:text-amber-300">
              Не удалось загрузить настройки привязки. Действуют значения по умолчанию
              (привязка выключена).
            </p>
          </div>
        ) : (
          <TrackMatchingSettingsForm
            key={`${matchingData.enabled}|${matchingData.profile}|${matchingData.maxRadiusM}|${matchingData.simplifyToleranceM}`}
            value={matchingData}
            saving={updateMatchingMut.isPending}
            canEdit={isAdmin}
            onSubmit={handleSaveMatching}
          />
        )}
      </Collapsible>

      <Collapsible title="Геолокация и трек" icon={Target} persistKey="settings-locations" className="mt-6" defaultOpen>
        <p className="text-sm text-gray-600 mb-4">
          Фильтрация геолокации: порог скорости для отображения трека на карте и порог точности
          фикса на устройстве (грубые сетевые точки не отправляются). Применяется без пересборки.
        </p>

        {locationLoading ? (
          <div className="py-8 text-center text-gray-500">Загрузка...</div>
        ) : locationError || !locationData ? (
          <div className="flex items-start space-x-2 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg p-3">
            <ShieldAlert className="h-4 w-4 text-amber-600 dark:text-amber-300 mt-0.5 flex-shrink-0" />
            <p className="text-xs text-amber-800 dark:text-amber-300">
              Не удалось загрузить настройки геолокации. Действуют значения по умолчанию
              (скорость 55 м/с, точность 100 м).
            </p>
          </div>
        ) : (
          <LocationSettingsForm
            key={`${locationData.maxPlausibleSpeedMps}|${locationData.maxAccuracyM}`}
            value={locationData}
            saving={updateLocationMut.isPending}
            canEdit={isAdmin}
            onSubmit={handleSaveLocation}
          />
        )}
      </Collapsible>

      <Collapsible title="Оповещения и геозоны" icon={Bell} persistKey="settings-alerts" className="mt-6" defaultOpen>
        <p className="text-sm text-gray-600 mb-4">
          Каналы доставки оповещений о пересечении границ геозон и срок их хранения.
          Сами зоны задаются в разделе «Геозоны».
        </p>

        {alertLoading ? (
          <div className="py-8 text-center text-gray-500">Загрузка...</div>
        ) : alertError || !alertData ? (
          <div className="flex items-start space-x-2 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg p-3">
            <ShieldAlert className="h-4 w-4 text-amber-600 dark:text-amber-300 mt-0.5 flex-shrink-0" />
            <p className="text-xs text-amber-800 dark:text-amber-300">
              Не удалось загрузить настройки оповещений. Контроль геозон работает по значениям
              по умолчанию.
            </p>
          </div>
        ) : (
          <AlertSettingsForm
            key={`${alertData.geofenceEnabled}|${alertData.webhookEnabled}|${alertData.emailEnabled}|${alertData.emailRecipients?.join(',')}|${alertData.retentionDays}`}
            value={alertData}
            saving={updateAlertMut.isPending}
            canEdit={isAdmin}
            onSubmit={handleSaveAlerts}
          />
        )}
      </Collapsible>

      <Collapsible title="Удалённая поддержка" icon={FolderDown} persistKey="settings-artifacts" className="mt-6" defaultOpen>
        <p className="text-sm text-gray-600 mb-4">
          Хранение артефактов (снимков экрана и выгруженных файлов) и предел размера одного
          файла. Запросы отправляются из карточки устройства.
        </p>

        {artifactLoading ? (
          <div className="py-8 text-center text-gray-500">Загрузка...</div>
        ) : artifactError || !artifactData ? (
          <div className="flex items-start space-x-2 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg p-3">
            <ShieldAlert className="h-4 w-4 text-amber-600 dark:text-amber-300 mt-0.5 flex-shrink-0" />
            <p className="text-xs text-amber-800 dark:text-amber-300">
              Не удалось загрузить настройки. Действуют значения по умолчанию: хранение 7 дней,
              предел файла 25 МБ.
            </p>
          </div>
        ) : (
          <ArtifactSettingsForm
            key={`${artifactData.retentionDays}|${artifactData.maxFileMb}`}
            value={artifactData}
            saving={updateArtifactMut.isPending}
            canEdit={isAdmin}
            onSubmit={handleSaveArtifacts}
          />
        )}

        <p className="mt-6 text-xs text-gray-400">
          Каталог хранения артефактов задаётся на сервере переменной окружения и через панель
          не меняется: артефакты лежат отдельно от публично раздаваемых файлов.
        </p>
      </Collapsible>

      <Collapsible title="Хранение данных" icon={Archive} persistKey="settings-retention" className="mt-6" defaultOpen>
        <p className="text-sm text-gray-600 mb-4">
          Сроки хранения телеметрии и журналов (ротация). Значение 0 — не удалять
          автоматически. Для логов и подробной информации срок по умолчанию переопределяется
          настройками конкретной конфигурации.
        </p>

        {retentionLoading ? (
          <div className="py-8 text-center text-gray-500">Загрузка...</div>
        ) : retentionError || !retentionData ? (
          <div className="flex items-start space-x-2 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg p-3">
            <ShieldAlert className="h-4 w-4 text-amber-600 dark:text-amber-300 mt-0.5 flex-shrink-0" />
            <p className="text-xs text-amber-800 dark:text-amber-300">
              Не удалось загрузить политики хранения. Действуют значения по умолчанию.
            </p>
          </div>
        ) : (
          <RetentionSettingsForm
            key={Object.values(retentionData).join('|')}
            value={retentionData}
            saving={updateRetentionMut.isPending}
            canEdit={isAdmin}
            onSubmit={handleSaveRetention}
          />
        )}

        <p className="mt-6 text-xs text-gray-400">
          Ротация выполняется ночными задачами (03:30–05:55). Удаление телеметрии и журналов
          фиксируется в аудите; факт очистки самого журнала аудита также записывается.
        </p>
      </Collapsible>

      <Collapsible title="Лицензия" icon={KeyRound} persistKey="settings-license" className="mt-6" defaultOpen>
        <p className="text-sm text-gray-600 mb-4">
          Лицензирование работает офлайн: файл лицензии подписан ключом вендора и проверяется
          локально. Здесь виден статус; файл кладётся средствами развёртывания, после чего —
          «Перечитать». При недействительной или истёкшей лицензии управление блокируется
          (доступны просмотр и сброс устройств к заводским настройкам).
        </p>
        <LicenseStatusCard canManage={isAdmin} />
      </Collapsible>
    </div>
  );
}
