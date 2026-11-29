/**
 * Проверка доступности WebGL для карт MapLibre.
 *
 * Вынесено в отдельный модуль, потому что проверка нужна **до** создания карты
 * (в инициализаторе состояния компонента), а не внутри эффекта: вызов `setState`
 * синхронно из эффекта вызывает каскадный рендер (`react-hooks/set-state-in-effect`)
 * и не рекомендуется самим React.
 *
 * MapLibre GL JS v5 использует dual-stack контекста (`webgl2` → `webgl`), поэтому
 * проверяются оба варианта — на старых РМ без WebGL2 карта всё равно работает.
 * Если контекст получить не удалось (нет драйвера, отключено аппаратное ускорение),
 * панель показывает понятное сообщение вместо пустого прямоугольника.
 */
export function isWebGLAvailable(): boolean {
  try {
    const canvas = document.createElement('canvas');
    const context =
      canvas.getContext('webgl2') ??
      canvas.getContext('webgl') ??
      canvas.getContext('experimental-webgl');
    return Boolean(context);
  } catch {
    // Некоторые окружения бросают исключение вместо возврата null.
    return false;
  }
}
