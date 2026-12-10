/**
 * Заставка загрузки ленивого маршрута (`React.lazy` + `<Suspense>`).
 *
 * <p>Показывается, пока браузер догружает код страницы. Вид согласован со
 * заставкой `ProtectedRoute` (спиннер по центру), чтобы переходы между
 * страницами не «моргали» разными стилями.
 */
export function PageLoader() {
  return (
    <div className="min-h-[60vh] flex items-center justify-center">
      <div className="text-center">
        <div className="w-12 h-12 border-4 border-primary-500 border-t-transparent rounded-full animate-spin mx-auto mb-3" />
        <p className="text-sm text-gray-500">Загрузка…</p>
      </div>
    </div>
  );
}
