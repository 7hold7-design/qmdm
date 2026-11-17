import { ShieldAlert } from 'lucide-react';
import toast from 'react-hot-toast';
import { useMapSettings, useUpdateMapSettings } from '../api/settings';
import { useAlertSettings, useUpdateAlertSettings } from '../api/alertSettings';
import { useArtifactSettings, useUpdateArtifactSettings } from '../api/artifacts';
import { getApiErrorMessage } from '../utils/apiError';
import { useAuth } from '../contexts/auth';
import MapSettingsForm from '../components/settings/MapSettingsForm';
import AlertSettingsForm from '../components/settings/AlertSettingsForm';
import ArtifactSettingsForm from '../components/settings/ArtifactSettingsForm';
import type { AlertSettings, ArtifactSettings, MapSettings } from '../types';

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

      <section className="bg-white rounded-2xl shadow-sm border border-gray-100 p-6">
        <header className="mb-4">
          <h2 className="text-lg font-semibold text-gray-900">Карта геолокации</h2>
          <p className="mt-1 text-sm text-gray-600">
            Источник растровых тайлов для карты трека устройства. Значение хранится в базе
            и применяется ко всем картам панели сразу.
          </p>
        </header>

        {isLoading ? (
          <div className="py-8 text-center text-gray-500">Загрузка...</div>
        ) : isError || !data ? (
          <div className="flex items-start space-x-2 bg-amber-50 border border-amber-200 rounded-lg p-3">
            <ShieldAlert className="h-4 w-4 text-amber-600 mt-0.5 flex-shrink-0" />
            <p className="text-xs text-amber-800">
              Не удалось загрузить настройки. Используется внешний тайлсервер OpenStreetMap
              по умолчанию.
            </p>
          </div>
        ) : (
          <MapSettingsForm
            key={`${data.tilesUrl}|${data.maxNativeZoom}|${data.attribution}`}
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
      </section>

      <section className="bg-white rounded-2xl shadow-sm border border-gray-100 p-6 mt-6">
        <header className="mb-4">
          <h2 className="text-lg font-semibold text-gray-900">Оповещения и геозоны</h2>
          <p className="mt-1 text-sm text-gray-600">
            Каналы доставки оповещений о пересечении границ геозон и срок их хранения.
            Сами зоны задаются в разделе «Геозоны».
          </p>
        </header>

        {alertLoading ? (
          <div className="py-8 text-center text-gray-500">Загрузка...</div>
        ) : alertError || !alertData ? (
          <div className="flex items-start space-x-2 bg-amber-50 border border-amber-200 rounded-lg p-3">
            <ShieldAlert className="h-4 w-4 text-amber-600 mt-0.5 flex-shrink-0" />
            <p className="text-xs text-amber-800">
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
      </section>

      <section className="bg-white rounded-2xl shadow-sm border border-gray-100 p-6 mt-6">
        <header className="mb-4">
          <h2 className="text-lg font-semibold text-gray-900">Удалённая поддержка</h2>
          <p className="mt-1 text-sm text-gray-600">
            Хранение артефактов (снимков экрана и выгруженных файлов) и предел размера одного
            файла. Запросы отправляются из карточки устройства.
          </p>
        </header>

        {artifactLoading ? (
          <div className="py-8 text-center text-gray-500">Загрузка...</div>
        ) : artifactError || !artifactData ? (
          <div className="flex items-start space-x-2 bg-amber-50 border border-amber-200 rounded-lg p-3">
            <ShieldAlert className="h-4 w-4 text-amber-600 mt-0.5 flex-shrink-0" />
            <p className="text-xs text-amber-800">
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
      </section>
    </div>
  );
}
