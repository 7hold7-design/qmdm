import { useState } from 'react';
import { Save, Loader2, ShieldAlert, Mail, Webhook, Info, Plus, Trash2 } from 'lucide-react';
import type { AlertSettings } from '../../types';
import { FIELD_CLS, LABEL_CLS, HINT_CLS } from '../geofence/formStyles';
import { onEnterSubmit } from '../../utils/keyboard';

/**
 * Форма настроек оповещений (B2).
 *
 * Здесь меняются только **несекретные** параметры: флаги каналов, получатели e-mail
 * и срок хранения. Адрес webhook и SMTP-доступы задаются переменными окружения
 * (`QMDM_ALERT_WEBHOOK_URL`, `QMDM_ALERT_SMTP_*`) и наружу не отдаются — сервер
 * сообщает лишь признаки их наличия (`webhookConfigured`/`emailConfigured`).
 */
export interface AlertSettingsFormProps {
  value: AlertSettings;
  saving: boolean;
  /** Пользователь — администратор (иначе форма только для чтения). */
  canEdit: boolean;
  onSubmit: (next: AlertSettings) => void;
}

export default function AlertSettingsForm({ value, saving, canEdit, onSubmit }: AlertSettingsFormProps) {
  const [enabled, setEnabled] = useState(value.geofenceEnabled);
  const [appSettingsEnabled, setAppSettingsEnabled] = useState(value.appSettingsEnabled);
  const [webhookEnabled, setWebhookEnabled] = useState(value.webhookEnabled);
  const [emailEnabled, setEmailEnabled] = useState(value.emailEnabled);
  const [recipients, setRecipients] = useState<string[]>(value.emailRecipients ?? []);
  const [recipientDraft, setRecipientDraft] = useState('');
  const [retentionDays, setRetentionDays] = useState(String(value.retentionDays));

  const addRecipient = () => {
    const email = recipientDraft.trim();
    if (!email || recipients.includes(email)) {
      setRecipientDraft('');
      return;
    }
    setRecipients([...recipients, email]);
    setRecipientDraft('');
  };

  const removeRecipient = (email: string) => setRecipients(recipients.filter((r) => r !== email));

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const days = Number.parseInt(retentionDays, 10);
    onSubmit({
      geofenceEnabled: enabled,
      appSettingsEnabled,
      webhookEnabled,
      emailEnabled,
      emailRecipients: recipients,
      retentionDays: Number.isFinite(days) ? days : value.retentionDays,
    });
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <label className="flex items-start space-x-2 text-sm text-gray-700 cursor-pointer">
        <input
          type="checkbox"
          checked={enabled}
          disabled={!canEdit}
          onChange={(e) => setEnabled(e.target.checked)}
          className="mt-0.5 rounded border-border-strong text-primary-600 focus:ring-indigo-500"
        />
        <span>
          <span className="font-medium">Контроль геозон включён</span>
          <span className={HINT_CLS + ' block'}>
            При выключении сервер перестаёт сравнивать координаты с зонами — оповещения не
            создаются (журнал и зоны сохраняются).
          </span>
        </span>
      </label>

      <label className="flex items-start space-x-2 text-sm text-gray-700 cursor-pointer">
        <input
          type="checkbox"
          checked={appSettingsEnabled}
          disabled={!canEdit}
          onChange={(e) => setAppSettingsEnabled(e.target.checked)}
          className="mt-0.5 rounded border-border-strong text-primary-600 focus:ring-indigo-500"
        />
        <span>
          <span className="font-medium">Оповещать об изменениях настроек приложений</span>
          <span className={HINT_CLS + ' block'}>
            Изменение значения «Настройки приложения» на устройстве создаёт оповещение
            (журнал «Оповещения», webhook, e-mail). Значения настройки в оповещение не включаются —
            их видно в истории устройства.
          </span>
        </span>
      </label>

      <div className="border border-border rounded-lg p-4">
        <ChannelRow
          icon={<Webhook className="h-4 w-4 text-indigo-600 dark:text-indigo-300 mt-0.5" />}
          title="Webhook"
          description="POST с телом оповещения на внешний адрес (чат, интеграция)."
          enabled={webhookEnabled}
          configured={value.webhookConfigured}
          canEdit={canEdit}
          onToggle={setWebhookEnabled}
        />
      </div>

      <div className="border border-border rounded-lg p-4 space-y-3">
        <ChannelRow
          icon={<Mail className="h-4 w-4 text-teal-600 dark:text-teal-300 mt-0.5" />}
          title="E-mail"
          description="Отправка оповещений на список получателей."
          enabled={emailEnabled}
          configured={value.emailConfigured}
          canEdit={canEdit}
          onToggle={setEmailEnabled}
        />
        <RecipientsEditor
          recipients={recipients}
          draft={recipientDraft}
          disabled={!canEdit || !emailEnabled}
          onDraftChange={setRecipientDraft}
          onAdd={addRecipient}
          onRemove={removeRecipient}
        />
      </div>

      <div className="max-w-xs">
        <label className={LABEL_CLS}>Срок хранения оповещений, дней</label>
        <input
          type="number"
          min={0}
          max={3650}
          value={retentionDays}
          disabled={!canEdit}
          onChange={(e) => setRetentionDays(e.target.value)}
          className={FIELD_CLS}
        />
        <p className={HINT_CLS}>0 — не удалять автоматически.</p>
      </div>

      {canEdit ? (
        <div className="flex items-center gap-2 pt-1">
          <button
            type="submit"
            disabled={saving}
            className="inline-flex items-center px-4 py-2 gradient-primary text-white rounded-lg
                       hover:opacity-90 text-sm font-medium disabled:opacity-50"
          >
            {saving ? (
              <Loader2 className="w-4 h-4 mr-2 animate-spin" />
            ) : (
              <Save className="w-4 h-4 mr-2" />
            )}
            Сохранить
          </button>
          <span className="inline-flex items-center text-xs text-gray-400">
            <Info className="h-3.5 w-3.5 mr-1" />
            Адрес webhook и SMTP задаются переменными окружения
          </span>
        </div>
      ) : (
        <p className="inline-flex items-center text-xs text-gray-400">
          <Info className="h-3.5 w-3.5 mr-1" />
          Изменение настроек доступно только администратору.
        </p>
      )}
    </form>
  );
}

interface ChannelRowProps {
  icon: React.ReactNode;
  title: string;
  description: string;
  enabled: boolean;
  configured?: boolean;
  canEdit: boolean;
  onToggle: (value: boolean) => void;
}

/** Строка канала доставки: флаг включения и признак настройки в окружении сервера. */
function ChannelRow({
  icon,
  title,
  description,
  enabled,
  configured,
  canEdit,
  onToggle,
}: ChannelRowProps) {
  return (
    <div className="flex flex-wrap items-start justify-between gap-3">
      <div className="flex items-start gap-2">
        {icon}
        <div>
          <p className="text-sm font-medium text-gray-800">{title}</p>
          <p className={HINT_CLS}>{description}</p>
          {configured === false ? (
            <p className="mt-1 inline-flex items-center text-xs text-amber-700 dark:text-amber-300">
              <ShieldAlert className="h-3.5 w-3.5 mr-1" />
              Канал не настроен в окружении сервера — отправка выполняться не будет.
            </p>
          ) : null}
        </div>
      </div>
      <label className="flex items-center space-x-2 text-sm text-gray-700 cursor-pointer whitespace-nowrap">
        <input
          type="checkbox"
          checked={enabled}
          disabled={!canEdit}
          onChange={(e) => onToggle(e.target.checked)}
          className="rounded border-border-strong text-primary-600 focus:ring-indigo-500"
        />
        <span>{enabled ? 'включён' : 'выключен'}</span>
      </label>
    </div>
  );
}

interface RecipientsEditorProps {
  recipients: string[];
  draft: string;
  disabled: boolean;
  onDraftChange: (value: string) => void;
  onAdd: () => void;
  onRemove: (email: string) => void;
}

/** Редактор списка получателей e-mail (адрес не секрет, но персональные данные). */
function RecipientsEditor({
  recipients,
  draft,
  disabled,
  onDraftChange,
  onAdd,
  onRemove,
}: RecipientsEditorProps) {
  return (
    <div>
      <label className={LABEL_CLS}>Получатели</label>
      <div className="flex gap-2">
        <input
          type="email"
          value={draft}
          disabled={disabled}
          onChange={(e) => onDraftChange(e.target.value)}
          onKeyDown={(e) => onEnterSubmit(e, onAdd)}
          placeholder="security@company.kz"
          className={FIELD_CLS}
        />
        <button
          type="button"
          onClick={onAdd}
          disabled={disabled}
          className="inline-flex items-center px-3 py-2 text-sm border border-border rounded-lg
                     hover:bg-gray-50 disabled:opacity-50 whitespace-nowrap"
        >
          <Plus className="h-4 w-4 mr-1" />
          Добавить
        </button>
      </div>

      {recipients.length === 0 ? (
        <p className={HINT_CLS}>Получатели не заданы — канал работать не будет.</p>
      ) : (
        <ul className="mt-2 flex flex-wrap gap-1.5">
          {recipients.map((email) => (
            <li
              key={email}
              className="inline-flex items-center px-2.5 py-1 text-xs bg-gray-50
                         border border-border rounded-lg text-gray-700"
            >
              {email}
              <button
                type="button"
                onClick={() => onRemove(email)}
                disabled={disabled}
                className="ml-1.5 text-gray-400 hover:text-red-600 dark:text-red-300 disabled:opacity-50"
                title="Убрать получателя"
              >
                <Trash2 className="h-3.5 w-3.5" />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

