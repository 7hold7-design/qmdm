import { useEffect, useRef, useState } from 'react';

interface Dimensions {
  width: number;
  height: number;
}

export const useDimensions = <T extends HTMLElement = HTMLDivElement>() => {
  const ref = useRef<T>(null);
  const [dimensions, setDimensions] = useState<Dimensions>({ width: 0, height: 0 });

  useEffect(() => {
    const updateDimensions = () => {
      if (ref.current) {
        const { width, height } = ref.current.getBoundingClientRect();
        // В development режиме StrictMode может вызывать дважды
        // Используем requestAnimationFrame для синхронизации с рендерингом
        requestAnimationFrame(() => {
          setDimensions({ width, height });
        });
      }
    };

    // Обновляем размеры сразу
    updateDimensions();

    // Создаем ResizeObserver для отслеживания изменений размеров
    const observer = new ResizeObserver(() => {
      updateDimensions();
    });

    if (ref.current) {
      observer.observe(ref.current);
    }

    // Также слушаем resize окна
    window.addEventListener('resize', updateDimensions);

    return () => {
      observer.disconnect();
      window.removeEventListener('resize', updateDimensions);
    };
  }, []);

  return { ref, dimensions };
};
