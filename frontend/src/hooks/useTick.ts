import { useEffect, useState } from 'react';

/** Форсирует ре-рендер каждые `intervalMs` мс. Нужен для «живых» timestamp'ов. */
export function useTick(intervalMs: number = 30_000) {
  const [, setTick] = useState(0);
  useEffect(() => {
    const id = setInterval(() => setTick((t) => t + 1), intervalMs);
    return () => clearInterval(id);
  }, [intervalMs]);
}
