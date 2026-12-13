import { useSearchParams, Link } from 'react-router';
import { ArrowLeft } from 'lucide-react';
import LocationMap from '../components/map/LocationMap';
import { useMapConfig } from '../api/settings';

/**
 * Отдельная страница «точка на карте» (маршрут `/map-point`).
 *
 * <p><b>Зачем отдельная страница.</b> Кнопки «Открыть на карте» / «Открыть последнюю
 * точку на карте» раньше открывали внешний просмотрщик TileServer GL, который по хэшу
 * только центрирует карту и **метку не рисует** (см. `config/map.ts`). Здесь точка
 * показывается на **собственной** карте панели (`LocationMap`) — с гарантированным
 * маркером и тем же источником тайлов, что и трек устройства.
 *
 * <p>Параметры запроса: `lat`, `lon` (числа, обязательны), `label` (подпись, опционально),
 * `back` (внутренний путь возврата по «← Назад»). Открывается в текущей вкладке; маршрут
 * защищён `ProtectedRoute` (сессия — JWT в `localStorage`).
 */
export default function PointMap() {
  const [params] = useSearchParams();
  const config = useMapConfig();

  // Куда вернуться по «← Назад». Принимаем только **внутренний** путь (защита от
  // open-redirect: `//evil.com`, `https://…`); иначе — список устройств.
  const backRaw = params.get('back');
  const back =
    backRaw && backRaw.startsWith('/') && !backRaw.startsWith('//') ? backRaw : '/devices';

  const latRaw = params.get('lat');
  const lonRaw = params.get('lon');
  const label = params.get('label')?.trim() || undefined;
  const lat = latRaw != null ? Number(latRaw) : Number.NaN;
  const lon = lonRaw != null ? Number(lonRaw) : Number.NaN;
  const valid =
    Number.isFinite(lat) &&
    Number.isFinite(lon) &&
    Math.abs(lat) <= 90 &&
    Math.abs(lon) <= 180;

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      {/* Шапка страницы — единый стиль панели (как в `DeviceDetail`): кнопка-иконка
          «назад», заголовок и подзаголовок (координаты + подпись). */}
      <div className="mb-8">
        <div className="flex flex-wrap items-center gap-3">
          <Link
            to={back}
            aria-label="Назад"
            className="touch-target p-2 hover:bg-gray-100 rounded-lg transition-colors text-gray-500 hover:text-gray-700 flex-shrink-0"
          >
            <ArrowLeft className="h-5 w-5" />
          </Link>
          <div className="flex-1 min-w-[12rem]">
            <h1 className="text-2xl font-bold text-gray-900 break-words sm:text-3xl">
              Точка на карте
            </h1>
            <p className="mt-1 text-sm text-gray-500 break-all">
              {valid ? (
                <>
                  <span className="font-mono">
                    {lat.toFixed(5)}, {lon.toFixed(5)}
                  </span>
                  {label ? <> · {label}</> : null}
                </>
              ) : (
                'Некорректные координаты в ссылке'
              )}
            </p>
          </div>
        </div>
      </div>

      {valid ? (
        <div className="bg-surface rounded-xl shadow-sm border border-border overflow-hidden">
          {/* Высота — динамические единицы вьюпорта (`dvh`): адресная строка мобильного
              браузера не «съедает» карту (Modern Web Guidance: `responsive-design`). */}
          <LocationMap
            points={[]}
            config={config}
            pin={{ lat, lon, label }}
            className="h-[70dvh] min-h-80 w-full"
          />
        </div>
      ) : (
        <p className="text-sm text-gray-600">
          Вернитесь{' '}
          <Link to={back} className="text-indigo-600 dark:text-indigo-300 hover:underline">
            назад
          </Link>
          .
        </p>
      )}
    </div>
  );
}
