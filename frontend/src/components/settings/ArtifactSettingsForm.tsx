import { useState } from 'react';
import { Save, Loader2, Info, HardDrive, Timer } from 'lucide-react';
import type { ArtifactSettings } from '../../types';
import { FIELD_CLS, LABEL_CLS, HINT_CLS } from '../geofence/formStyles';

/**
 * Форма настроек удалённой поддержки (B3.4).
 *
 * Здесь только два **несекретных** параметра: срок хранения артефактов и предел размера
 * одного файла. Каталог хранения задаётся переменной окружения сервера (`QMDM_ARTIFACTS_DIR`)
 * и наружу не отдаётся — раскладка хранилища панели не нужна.
 *
 * Значение `retentionDays = 0` — «не удалять автоматически»: это осознанный режим для
 * контуров, где снимки экрана хранятся как доказательства (разбор инцидентов), поэтому
 * рядом стоит явное предупреждение о росте хранилища.
 */
export interface ArtifactSettingsFormProps {
  /** Текущие значения (с сервера). */
  value: ArtifactSettings;
  /** Идёт сохранение. */
  saving: boolean;
  /** Пользователь — администратор (иначе форма только для чтения). */
  canEdit: boolean;
  /** Вызывается кнопкой «Сохранить». */
  onSubmit: (next: ArtifactSettings) => void;
}

export default function ArtifactSettingsForm({
  value,
  saving,
  canEdit,
  onSubmit,
}: ArtifactSettingsFormProps) {
  const [retentionDays, setRetentionDays] = useState(String(value.retentionDays));
  const [maxFileMb, setMaxFileMb] = useState(String(value.maxFileMb));

  const parsedRetention = Number.parseInt(retentionDays, 10);
  const parsedLimit = Number.parseInt(maxFileMb, 10);
  const retentionValid = Number.isFinite(parsedRetention) && parsedRetention >= 0 && parsedRetention <= 365;
  const limitValid = Number.isFinite(parsedLimit) && parsedLimit >= 1 && parsedLimit <= 200;
  const valid = retentionValid && limitValid;

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!valid) return;
    onSubmit({ retentionDays: parsedRetention, maxFileMb: parsedLimit });
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <div>
          <label className={LABEL_CLS}>
            <Timer className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Срок хранения, дней
          </label>
          <input
            type="number"
            min={0}
            max={365}
            value={retentionDays}
            disabled={!canEdit}
            onChange={(e) => setRetentionDays(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            `0` — не удалять автоматически. Ночная задача убирает только готовые артефакты
            и старые снимки каталогов; запросы без ответа устройства не удаляются.
          </p>
          {Number.isFinite(parsedRetention) && parsedRetention === 0 ? (
            <p className="mt-1 inline-flex items-center text-xs text-amber-700 dark:text-amber-300">
              <Info className="h-3.5 w-3.5 mr-1" />
              Автоочистка выключена — хранилище будет расти, следите за размером.
            </p>
          ) : null}
        </div>

        <div>
          <label className={LABEL_CLS}>
            <HardDrive className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
            Предел размера файла, МБ
          </label>
          <input
            type="number"
            min={1}
            max={200}
            value={maxFileMb}
            disabled={!canEdit}
            onChange={(e) => setMaxFileMb(e.target.value)}
            className={FIELD_CLS}
          />
          <p className={HINT_CLS}>
            Устройство узнаёт предел до выгрузки: файл больше лимита оно не начнёт передавать,
            а сервер откажет ещё на этапе заявки (`400`).
          </p>
        </div>
      </div>

      {!valid ? (
        <p className="text-xs text-red-600 dark:text-red-300">
          Проверьте значения: срок хранения — 0..365, предел размера — 1..200 МБ.
        </p>
      ) : null}

      {canEdit ? (
        <div className="flex items-center gap-2 pt-1">
          <button
            type="submit"
            disabled={saving || !valid}
            className="inline-flex items-center px-4 py-2 gradient-primary text-white rounded-lg
                       hover:opacity-90 text-sm font-medium disabled:opacity-50"
          >
            {saving ? <Loader2 className="w-4 h-4 mr-2 animate-spin" /> : <Save className="w-4 h-4 mr-2" />}
            Сохранить
          </button>
          <span className={HINT_CLS}>Применяется к новым запросам и ночной очистке</span>
        </div>
      ) : (
        <p className={HINT_CLS}>Изменение доступно только администратору.</p>
      )}
    </form>
  );
}
