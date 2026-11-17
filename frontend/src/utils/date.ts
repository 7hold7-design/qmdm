export function parseServerDate(s?: string | null): Date | null {
  if (!s) return null;
  const hasZone = /Z|[+-]\d{2}:?\d{2}$/.test(s);
  return new Date(hasZone ? s : s + 'Z');
}
