import { useId } from 'react';

/**
 * Ограничения экрана блокировки (V60): Android {@code DevicePolicyManager.setKeyguardDisabledFeatures}.
 *
 * <p>Значения сериализуются в CSV-поле конфигурации {@code keyguardDisabledFeatures}; клиент
 * превращает имена в битовую маску ({@code util/KeyguardFeaturePolicy}) с учётом уровня API
 * устройства. Список совпадает с серверным каталогом
 * {@code com.qmdm.service.security.KeyguardFeatureCatalog} (сервер — источник истины:
 * неизвестные имена отбрасываются при сохранении).
 *
 * <p>Зачем нужно киоску: у MDM есть свой экран блокировки, но системный (кнопка питания) остаётся
 * доступным — камера, содержимое уведомлений, виджеты, Smart Lock и биометрия на нём не подчинены
 * политике. Этот набор закрывает перечисленные функции.
 */

interface KeyguardFeatureEntry {
  value: string;
  label: string;
  /** Минимальный Android API: на более старых устройствах бит не действует (клиент его не отправляет). */
  minApi: number;
}

const FEATURES: KeyguardFeatureEntry[] = [
  { value: 'widgets_all', label: 'Запретить виджеты на экране блокировки', minApi: 17 },
  { value: 'secure_camera', label: 'Запретить камеру на экране блокировки', minApi: 17 },
  { value: 'secure_notifications', label: 'Запретить уведомления на экране блокировки', minApi: 21 },
  { value: 'unredacted_notifications', label: 'Скрывать содержимое уведомлений (показывать без текста)', minApi: 21 },
  { value: 'trust_agents', label: 'Запретить Smart Lock (доверенные агенты)', minApi: 21 },
  { value: 'fingerprint', label: 'Запретить разблокировку по отпечатку', minApi: 21 },
  { value: 'face', label: 'Запретить разблокировку по лицу', minApi: 28 },
  { value: 'iris', label: 'Запретить разблокировку по радужке', minApi: 28 },
  { value: 'biometrics', label: 'Запретить биометрию (отпечаток, лицо, радужка)', minApi: 28 },
  { value: 'shortcuts_all', label: 'Запретить сочетания клавиш на экране блокировки', minApi: 34 },
];

const ORDERED_VALUES = FEATURES.map((f) => f.value);

interface KeyguardFeatureSelectorProps {
  /** Текущее значение — CSV имён каталога (возможно пустое). */
  value: string;
  onChange: (value: string) => void;
}

export function KeyguardFeatureSelector({ value, onChange }: KeyguardFeatureSelectorProps) {
  const groupId = useId();
  const selected = new Set(
    value.split(',').map((v) => v.trim()).filter((v) => v.length > 0),
  );

  const handleToggle = (name: string, checked: boolean) => {
    const next = new Set(selected);
    if (checked) next.add(name);
    else next.delete(name);
    onChange(ORDERED_VALUES.filter((v) => next.has(v)).join(','));
  };

  return (
    <fieldset className="border border-border rounded-lg p-4">
      <legend className="px-1 text-sm font-semibold text-gray-700">Экран блокировки (One UI)</legend>
      <p className="mb-3 text-xs text-gray-500">
        Ограничения системного экрана блокировки (кнопка питания). Применяются клиентом под Device Owner
        по своему уровню Android: пункты, недоступные устройству, не отправляются.
      </p>
      <div className="space-y-1">
        {FEATURES.map((feature) => {
          const id = `${groupId}-${feature.value}`;
          return (
            <div key={feature.value} className="flex items-start gap-2">
              <input
                type="checkbox"
                id={id}
                className="mt-1"
                checked={selected.has(feature.value)}
                onChange={(e) => handleToggle(feature.value, e.target.checked)}
              />
              <label htmlFor={id} className="text-sm text-gray-700 cursor-pointer">
                {feature.label}
                <span className="ml-1 text-xs text-gray-400">(Android {feature.minApi}+)</span>
              </label>
            </div>
          );
        })}
      </div>
      <p className="mt-3 text-xs text-gray-500">
        Часть функций производитель (One UI) может не поддерживать — итог проверяется на устройстве.
      </p>
    </fieldset>
  );
}

export default KeyguardFeatureSelector;
