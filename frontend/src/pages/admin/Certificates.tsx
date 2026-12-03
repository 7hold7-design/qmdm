import { useState } from 'react';
import { Plus, ShieldAlert, Trash2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { useCertificates, useUploadCertificate, useDeleteCertificate } from '../../api/certificates';
import type { ManagedCertificate } from '../../types';
import { getApiErrorMessage } from '../../utils/apiError';
import { formatDate } from '../../utils/format';
import { useModalDialog } from '../../hooks/useModalDialog';

/**
 * Управление доверенными CA-сертификатами (G9).
 *
 * Раздел доступен только администратору (правило задано и на сервере). Загрузка принимает
 * публичный сертификат (PEM); приватный ключ через панель не передаётся — сервер отвергнет
 * такое содержимое. Перед сохранением сервер разбирает X.509 и вычисляет метаданные.
 */
export default function CertificatesPage() {
  const [showModal, setShowModal] = useState(false);
  const [name, setName] = useState('');
  const [pem, setPem] = useState('');
  const [deleteTarget, setDeleteTarget] = useState<ManagedCertificate | null>(null);

  const { data: certificates, isLoading } = useCertificates();
  const uploadMut = useUploadCertificate();
  const deleteMut = useDeleteCertificate();

  const handleUpload = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!pem.trim()) return toast.error('Вставьте содержимое сертификата (PEM)');
    try {
      await uploadMut.mutateAsync({ name: name.trim() || undefined, pem });
      toast.success('Сертификат загружен');
      setShowModal(false);
      setName('');
      setPem('');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось загрузить сертификат'));
    }
  };

  const handleDelete = async () => {
    if (!deleteTarget) return;
    try {
      await deleteMut.mutateAsync(deleteTarget.id);
      toast.success('Сертификат удалён');
      setDeleteTarget(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка удаления'));
    }
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <CertificatesHeader onUpload={() => setShowModal(true)} />
      <CertificatesTable certificates={certificates} isLoading={isLoading} onDelete={setDeleteTarget} />
      <CertificatesNotice />
      {showModal && (
        <UploadCertificateDialog
          name={name}
          pem={pem}
          saving={uploadMut.isPending}
          onNameChange={setName}
          onPemChange={setPem}
          onClose={() => setShowModal(false)}
          onSubmit={handleUpload}
        />
      )}
      {deleteTarget && (
        <ConfirmDeleteCertificateDialog
          name={deleteTarget.name}
          deleting={deleteMut.isPending}
          onClose={() => setDeleteTarget(null)}
          onConfirm={handleDelete}
        />
      )}
    </div>
  );
}

interface CertificatesHeaderProps {
  onUpload: () => void;
}

const CertificatesHeader = ({ onUpload }: CertificatesHeaderProps) => (
  <div className="flex items-center justify-between mb-8 gap-4">
    <div>
      <h1 className="text-3xl font-bold text-gray-900">Сертификаты</h1>
      <p className="mt-2 text-sm text-gray-600">
        Доверенные CA-сертификаты для устройств. Раздел доступен только администратору.
        Приватные ключи через панель не передаются.
      </p>
    </div>
    <button
      onClick={onUpload}
      className="inline-flex items-center px-4 py-2.5 gradient-primary text-white rounded-lg hover:opacity-90 text-sm font-medium shrink-0"
    >
      <Plus className="w-4 h-4 mr-2" /> Загрузить
    </button>
  </div>
);

interface CertificatesTableProps {
  certificates: ManagedCertificate[] | undefined;
  isLoading: boolean;
  onDelete: (cert: ManagedCertificate) => void;
}

const CertificatesTable = ({ certificates, isLoading, onDelete }: CertificatesTableProps) => {
  if (isLoading) {
    return <div className="text-center py-12 text-gray-500">Загрузка...</div>;
  }
  if (!certificates || certificates.length === 0) {
    return (
      <div className="text-center py-12 text-gray-500 bg-surface rounded-xl border border-gray-100">
        Сертификаты ещё не загружены.
      </div>
    );
  }
  return (
    <div
      className="table-scroll bg-surface rounded-xl shadow-sm border border-gray-100"
      tabIndex={0}
      role="region"
      aria-label="Список сертификатов"
    >
      <table className="min-w-full divide-y divide-gray-200">
        <thead className="bg-gray-50">
          <tr>
            <th className="px-4 py-3 text-left text-xs font-medium text-gray-500 uppercase">Имя</th>
            <th className="px-4 py-3 text-left text-xs font-medium text-gray-500 uppercase">Subject</th>
            <th className="px-4 py-3 text-left text-xs font-medium text-gray-500 uppercase">Действует до</th>
            <th className="px-4 py-3 text-left text-xs font-medium text-gray-500 uppercase">Использований</th>
            <th className="px-4 py-3" />
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-200">
          {certificates.map((c) => (
            <tr key={c.id} className="hover:bg-gray-50">
              <td className="px-4 py-3 text-sm font-medium text-gray-900">
                {c.name}
                {c.expired && <span className="ml-2 text-xs text-red-600 dark:text-red-300">(истёк)</span>}
              </td>
              <td className="px-4 py-3 text-sm text-gray-600 break-all max-w-xs">{c.subject}</td>
              <td className="px-4 py-3 text-sm text-gray-600">
                {c.notAfter ? formatDate(c.notAfter) : '—'}
              </td>
              <td className="px-4 py-3 text-sm text-gray-600">{c.usedByConfigurations ?? 0}</td>
              <td className="px-4 py-3 text-right">
                <button
                  onClick={() => onDelete(c)}
                  className="text-red-600 dark:text-red-300 hover:text-red-700 dark:text-red-300 p-2 touch-target"
                  aria-label={`Удалить сертификат ${c.name}`}
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
};

interface UploadCertificateDialogProps {
  name: string;
  pem: string;
  saving: boolean;
  onNameChange: (v: string) => void;
  onPemChange: (v: string) => void;
  onClose: () => void;
  onSubmit: (e: React.FormEvent) => void;
}

const UploadCertificateDialog = ({ name, pem, saving, onNameChange, onPemChange, onClose, onSubmit }: UploadCertificateDialogProps) => {
  const dialogRef = useModalDialog(onClose);
  return (
    <dialog ref={dialogRef} className="modal-dialog is-card max-w-lg w-full" aria-labelledby="cert-upload-title">
      <form onSubmit={onSubmit} className="p-5">
        <h2 id="cert-upload-title" className="text-lg font-semibold text-gray-900 mb-4">
          Загрузить CA-сертификат
        </h2>
        <label className="block text-sm font-medium text-gray-700 mb-1">Имя (необязательно)</label>
        <input
          type="text"
          value={name}
          onChange={(e) => onNameChange(e.target.value)}
          placeholder="например, Corporate Root CA"
          className="w-full px-3 py-2 border border-gray-200 rounded-lg mb-4 focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-500"
        />
        <label className="block text-sm font-medium text-gray-700 mb-1">Сертификат (PEM)</label>
        <textarea
          value={pem}
          onChange={(e) => onPemChange(e.target.value)}
          rows={8}
          className="w-full px-3 py-2 border border-gray-200 rounded-lg font-mono text-xs focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-500"
        />
        <p className="text-xs text-gray-500 mt-1">
          Только публичный сертификат. Приватный ключ (PRIVATE KEY) будет отвергнут.
        </p>
        <div className="flex justify-end gap-2 mt-4">
          <button type="button" onClick={onClose} className="px-4 py-2 text-sm rounded-lg border border-gray-200 hover:bg-gray-50">
            Отмена
          </button>
          <button type="submit" disabled={saving} className="px-4 py-2 text-sm rounded-lg gradient-primary text-white disabled:opacity-50">
            {saving ? 'Загрузка...' : 'Загрузить'}
          </button>
        </div>
      </form>
    </dialog>
  );
};

interface ConfirmDeleteCertificateDialogProps {
  name: string;
  deleting: boolean;
  onClose: () => void;
  onConfirm: () => void;
}

const ConfirmDeleteCertificateDialog = ({ name, deleting, onClose, onConfirm }: ConfirmDeleteCertificateDialogProps) => {
  const dialogRef = useModalDialog(onClose);
  return (
    <dialog ref={dialogRef} className="modal-dialog is-card max-w-md w-full" aria-labelledby="cert-del-title">
      <div className="p-5">
        <h2 id="cert-del-title" className="text-lg font-semibold text-gray-900 mb-2">
          Удалить сертификат?
        </h2>
        <p className="text-sm text-gray-600 mb-4">
          Сертификат <b>{name}</b> перестанет раздаваться устройствам и будет снят со всех
          конфигураций. Действие фиксируется в журнале аудита.
        </p>
        <div className="flex justify-end gap-2">
          <button autoFocus onClick={onClose} className="px-4 py-2 text-sm rounded-lg border border-gray-200 hover:bg-gray-50">
            Отмена
          </button>
          <button onClick={onConfirm} disabled={deleting} className="px-4 py-2 text-sm rounded-lg bg-red-600 text-white hover:bg-red-700 disabled:opacity-50">
            {deleting ? 'Удаление...' : 'Удалить'}
          </button>
        </div>
      </div>
    </dialog>
  );
};


const CertificatesNotice = () => (
  <div className="mt-4 flex items-start space-x-2 text-xs text-gray-400">
    <ShieldAlert className="h-4 w-4 mt-0.5 shrink-0" />
    <span>
      Подмена корневого CA позволяет подменить трафик устройств парка — загрузка и удаление
      сертификатов фиксируются в журнале аудита.
    </span>
  </div>
);

