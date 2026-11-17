import React, { useRef, useState } from 'react';
import { Plus, Search, Edit2, Trash2, Users, X, Download, Upload } from 'lucide-react';
import toast from 'react-hot-toast';
import {
  useGroups,
  useCreateGroup,
  useUpdateGroup,
  useDeleteGroup,
  useExportGroups,
  useImportGroups,
} from '../../api/groups';
import type { Group, GroupRequest } from '../../types';
import { getApiErrorMessage } from '../../utils/apiError';

const COLOR_OPTIONS = ['#3b82f6', '#ef4444', '#10b981', '#f59e0b', '#8b5cf6', '#ec4899', '#06b6d4', '#64748b'];

export default function Groups() {
  const [search, setSearch] = useState('');
  const [showModal, setShowModal] = useState(false);
  const [editing, setEditing] = useState<Group | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<Group | null>(null);
  const [form, setForm] = useState<GroupRequest>({ name: '', description: '', color: COLOR_OPTIONS[0] });
  const fileRef = useRef<HTMLInputElement>(null);

  const { data: groups, isLoading } = useGroups(search);
  const createMut = useCreateGroup();
  const updateMut = useUpdateGroup();
  const deleteMut = useDeleteGroup();
  const exportMut = useExportGroups();
  const importMut = useImportGroups();

  const openCreate = () => {
    setEditing(null);
    setForm({ name: '', description: '', color: COLOR_OPTIONS[0] });
    setShowModal(true);
  };

  const openEdit = (g: Group) => {
    setEditing(g);
    setForm({ name: g.name, description: g.description ?? '', color: g.color ?? COLOR_OPTIONS[0] });
    setShowModal(true);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.name.trim()) return toast.error('Введите название группы');
    try {
      if (editing) {
        await updateMut.mutateAsync({ id: editing.id, data: form });
        toast.success('Группа обновлена');
      } else {
        await createMut.mutateAsync(form);
        toast.success('Группа создана');
      }
      setShowModal(false);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка сохранения'));
    }
  };

  const handleDelete = async () => {
    if (!deleteTarget) return;
    try {
      await deleteMut.mutateAsync(deleteTarget.id);
      toast.success('Группа удалена');
      setDeleteTarget(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка удаления'));
    }
  };

  const handleExport = async () => {
    try {
      const data = await exportMut.mutateAsync();
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `groups-${new Date().toISOString().slice(0, 10)}.json`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      toast.success(`Экспортировано групп: ${data.length}`);
    } catch {
      toast.error('Ошибка экспорта');
    }
  };

  const handleImportClick = () => fileRef.current?.click();

  const handleImportFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    e.target.value = '';
    try {
      const text = await file.text();
      const parsed = JSON.parse(text);
      if (!Array.isArray(parsed)) return toast.error('Ожидается JSON-массив групп');
      const res = await importMut.mutateAsync(parsed);
      toast.success(`Импорт: +${res.imported} новых, ${res.updated} обновлено, ${res.skipped} пропущено`);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка импорта (проверьте JSON)'));
    }
  };

  const saving = createMut.isPending || updateMut.isPending;

  return (
    <div className="p-6">
      <div className="flex flex-wrap items-center justify-between gap-3 mb-6">
        <div>
          <h1 className="text-2xl font-bold text-gray-900">Группы устройств</h1>
          <p className="text-gray-500 text-sm mt-1">Организация и управление группами</p>
        </div>
        <div className="flex items-center gap-2">
          <input ref={fileRef} type="file" accept=".json,application/json" className="hidden" onChange={handleImportFile} />
          <button
            onClick={handleImportClick}
            disabled={importMut.isPending}
            className="flex items-center px-3 py-2 border border-gray-200 text-gray-700 rounded-lg hover:bg-gray-50 disabled:opacity-50"
          >
            <Upload className="w-4 h-4 mr-2" />
            {importMut.isPending ? 'Импорт...' : 'Импорт'}
          </button>
          <button
            onClick={handleExport}
            disabled={exportMut.isPending || !groups?.length}
            className="flex items-center px-3 py-2 border border-gray-200 text-gray-700 rounded-lg hover:bg-gray-50 disabled:opacity-50"
          >
            <Download className="w-4 h-4 mr-2" />
            Экспорт
          </button>
          <button
            onClick={openCreate}
            className="flex items-center px-4 py-2 gradient-primary text-white rounded-lg hover:opacity-90 transition"
          >
            <Plus className="w-4 h-4 mr-2" /> Добавить
          </button>
        </div>
      </div>

      <div className="mb-6 relative max-w-md">
        <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
        <input
          type="text"
          placeholder="Поиск по названию или описанию..."
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          className="w-full pl-10 pr-4 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-500"
        />
      </div>

      {isLoading ? (
        <div className="text-center py-12 text-gray-500">Загрузка...</div>
      ) : !groups || groups.length === 0 ? (
        <div className="text-center py-12 bg-white rounded-xl border border-gray-100">
          <Users className="w-12 h-12 mx-auto mb-3 text-gray-300" />
          <p className="text-gray-500">Групп пока нет</p>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {groups.map((g) => (
            <div key={g.id} className="bg-white rounded-xl border border-gray-100 p-5 hover:shadow-md transition">
              <div className="flex items-start justify-between mb-3">
                <div className="flex items-center space-x-3 flex-1 min-w-0">
                  <div
                    className="w-10 h-10 rounded-lg flex items-center justify-center flex-shrink-0"
                    style={{ backgroundColor: (g.color ?? '#3b82f6') + '20', color: g.color ?? '#3b82f6' }}
                  >
                    <Users className="w-5 h-5" />
                  </div>
                  <div className="flex-1 min-w-0">
                    <h3 className="font-semibold text-gray-900 truncate">{g.name}</h3>
                    <p className="text-xs text-gray-500">{g.deviceCount ?? 0} устройств</p>
                  </div>
                </div>
                <div className="flex items-center space-x-1 ml-2">
                  <button onClick={() => openEdit(g)} className="p-1.5 text-gray-400 hover:text-primary-600 hover:bg-gray-50 rounded">
                    <Edit2 className="w-4 h-4" />
                  </button>
                  <button onClick={() => setDeleteTarget(g)} className="p-1.5 text-gray-400 hover:text-red-600 hover:bg-red-50 rounded">
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              </div>
              {g.description && <p className="text-sm text-gray-600 line-clamp-2">{g.description}</p>}
            </div>
          ))}
        </div>
      )}

      {showModal && (
        <div className="fixed inset-0 bg-black/50 z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl shadow-2xl w-full max-w-md">
            <div className="flex items-center justify-between p-5 border-b border-gray-100">
              <h2 className="text-lg font-semibold text-gray-900">
                {editing ? 'Редактировать группу' : 'Новая группа'}
              </h2>
              <button onClick={() => setShowModal(false)} className="p-1 hover:bg-gray-100 rounded">
                <X className="w-5 h-5 text-gray-500" />
              </button>
            </div>
            <form onSubmit={handleSubmit} className="p-5 space-y-4">
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">
                  Название <span className="text-red-500">*</span>
                </label>
                <input
                  type="text"
                  value={form.name}
                  onChange={(e) => setForm({ ...form, name: e.target.value })}
                  className="w-full px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-500"
                  autoFocus
                />
              </div>
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Описание</label>
                <textarea
                  value={form.description}
                  onChange={(e) => setForm({ ...form, description: e.target.value })}
                  rows={3}
                  className="w-full px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-500"
                />
              </div>
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-2">Цвет</label>
                <div className="flex flex-wrap gap-2">
                  {COLOR_OPTIONS.map((c) => (
                    <button
                      key={c}
                      type="button"
                      onClick={() => setForm({ ...form, color: c })}
                      className={`w-8 h-8 rounded-full transition ${form.color === c ? 'ring-2 ring-offset-2 ring-gray-400' : ''}`}
                      style={{ backgroundColor: c }}
                    />
                  ))}
                </div>
              </div>
              <div className="flex justify-end space-x-2 pt-2">
                <button type="button" onClick={() => setShowModal(false)} className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg">
                  Отмена
                </button>
                <button type="submit" disabled={saving} className="px-4 py-2 gradient-primary text-white rounded-lg hover:opacity-90 disabled:opacity-50">
                  {editing ? 'Сохранить' : 'Создать'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {deleteTarget && (
        <div className="fixed inset-0 bg-black/50 z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl shadow-2xl w-full max-w-sm p-6">
            <h2 className="text-lg font-semibold text-gray-900 mb-2">Удалить группу?</h2>
            <p className="text-sm text-gray-600 mb-4">
              Группа <strong>{deleteTarget.name}</strong> будет удалена.
              {(deleteTarget.deviceCount ?? 0) > 0 && (
                <> Устройства ({deleteTarget.deviceCount}) будут отвязаны от неё.</>
              )}
            </p>
            <div className="flex justify-end space-x-2">
              <button onClick={() => setDeleteTarget(null)} className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg">
                Отмена
              </button>
              <button
                onClick={handleDelete}
                disabled={deleteMut.isPending}
                className="px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 disabled:opacity-50"
              >
                Удалить
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
