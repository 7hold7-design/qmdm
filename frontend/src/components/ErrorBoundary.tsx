import { Component, type ErrorInfo, type ReactNode } from 'react';

interface ErrorBoundaryProps {
  children: ReactNode;
}

interface ErrorBoundaryState {
  hasError: boolean;
}

/**
 * Защита от «белого экрана» при ошибке загрузки страницы.
 *
 * <p><b>Зачем.</b> Страницы панели загружаются лениво (`React.lazy`). Если файл-чанк не
 * загрузился (например, браузер держал в кэше старый `index.html` со ссылками на уже удалённые
 * после выкатки файлы), React выбрасывает ошибку и — без обработчика — оставляет пустой экран,
 * что выглядит как «страница не открывается». Здесь пользователь видит понятную причину и кнопку
 * обновления, которая подтягивает актуальную версию.
 *
 * <p>Кэш самого `index.html` при этом отключён на уровне nginx (`qmdm_routes.conf`), поэтому
 * ситуация относится к уже открытым ранее вкладкам.
 */
export default class ErrorBoundary extends Component<ErrorBoundaryProps, ErrorBoundaryState> {
  state: ErrorBoundaryState = { hasError: false };

  static getDerivedStateFromError(): ErrorBoundaryState {
    return { hasError: true };
  }

  componentDidCatch(error: Error, info: ErrorInfo): void {
    // Без секретов: только факт и место (пользователь может передать это администратору).
    console.error('Panel page failed to render:', error, info.componentStack);
  }

  render(): ReactNode {
    if (!this.state.hasError) {
      return this.props.children;
    }
    return (
      <div className="mx-auto max-w-2xl px-4 py-16">
        <div className="rounded-xl border border-border bg-surface p-6 shadow-sm">
          <h1 className="text-lg font-semibold text-gray-900">Страница не загрузилась</h1>
          <p className="mt-2 text-sm text-gray-600">
            Обычно это значит, что панель обновилась, а вкладка открыта со старой версией файлов.
            Нажмите «Обновить» — загрузится актуальная версия.
          </p>
          <button
            type="button"
            className="mt-4 rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white hover:bg-indigo-700"
            onClick={() => window.location.reload()}
          >
            Обновить
          </button>
        </div>
      </div>
    );
  }
}
