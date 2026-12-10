import { apiClient } from './client';
import type { AxiosProgressEvent } from 'axios';

export interface FileUploadResponse {
  url: string;
  checksum: string;
}

export interface ApkUploadInfoResponse extends FileUploadResponse {
  packageName?: string;
  name?: string;
  version?: string;
  versionCode?: number;
  fileSize?: number;
  /** Base64url-no-padding SHA-256 подписи APK (для QR-кода развертывания). */
  signatureChecksum?: string;
  /** `true` — загружен контейнер split-пакета (APKS / XAPK / APKM). */
  bundle?: boolean;
  /** Число APK-частей в контейнере (для одиночного APK — 1). */
  splitCount?: number;
  /** Архитип, определённый сервером по именам split-ов (`arm64`/`universal`/…), best-effort. */
  archType?: string;
}

export interface UploadProgress {
  loaded: number;
  total: number;
  /** 0..100 */
  percent: number;
}

export type UploadProgressCallback = (p: UploadProgress) => void;

const buildProgressHandler =
  (cb?: UploadProgressCallback) =>
  (e: AxiosProgressEvent) => {
    if (!cb || !e.total) return;
    cb({
      loaded: e.loaded,
      total: e.total,
      percent: Math.min(100, Math.round((e.loaded / e.total) * 100)),
    });
  };

/** Универсальная загрузка (uploads/): иконки, фоны, файлы конфигурации. */
export const uploadFile = async (
  file: File,
  onProgress?: UploadProgressCallback,
): Promise<FileUploadResponse> => {
  const formData = new FormData();
  formData.append('file', file);
  const { data } = await apiClient.post<FileUploadResponse>('/api/files/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 0,
    onUploadProgress: buildProgressHandler(onProgress),
  });
  return data;
};

/** Только загрузка APK без парсинга (apk/). */
export const uploadApk = async (
  file: File,
  onProgress?: UploadProgressCallback,
): Promise<FileUploadResponse> => {
  const formData = new FormData();
  formData.append('file', file);
  const { data } = await apiClient.post<FileUploadResponse>('/api/files/upload-apk', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 0,
    onUploadProgress: buildProgressHandler(onProgress),
  });
  return data;
};

/**
 * Загрузка APK + парсинг метаданных (packageName, name, version, versionCode, fileSize).
 * Прогресс отдаётся только во время передачи; после 100% сервер парсит APK
 * (uploading остаётся true до ответа).
 */
export const uploadApkInfo = async (
  file: File,
  onProgress?: UploadProgressCallback,
): Promise<ApkUploadInfoResponse> => {
  const formData = new FormData();
  formData.append('file', file);
  const { data } = await apiClient.post<ApkUploadInfoResponse>(
    '/api/files/upload-apk-info',
    formData,
    {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 0,
      onUploadProgress: buildProgressHandler(onProgress),
    },
  );
  return data;
};
