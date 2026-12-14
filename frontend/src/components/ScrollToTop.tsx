import { useEffect } from 'react';
import { useLocation } from 'react-router';

/**
 * Сброс прокрутки при смене маршрута.
 *
 * <p><b>Зачем.</b> У SPA прокрутка окна не сбрасывается при клиентском переходе: если список был
 * прокручен вниз, следующая (короткая) страница показывается с той же позицией — выглядит как
 * «страница не открылась» (лечилось только F5, который перезагружает окно). Проект не использует
 * `history.scrollRestoration` и не имеет своего сброса, поэтому переходы по панели нуждаются в этом
 * одном эффекте.
 *
 * <p>Ставится один раз внутри `BrowserRouter` (рядом с `<Routes>`), действует на все страницы.
 */
export default function ScrollToTop() {
  const { pathname } = useLocation();

  useEffect(() => {
    window.scrollTo({ top: 0, left: 0, behavior: 'instant' as ScrollBehavior });
  }, [pathname]);

  return null;
}
