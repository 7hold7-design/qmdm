import { useMutation } from '@tanstack/react-query';
import { apiClient } from './client';
import type { ApkSignatureResult } from '../types';

/**
 * Подсчёт signature checksum по загруженному APK (`POST /api/qr/apk-signature`) —
 * «предзагрузка для подсчёта»: файл на сервере **не сохраняется**, возвращается только
 * значение для поля `PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM` и метаданные.
 *
 * Multipart отправляется через `FormData` — браузер сам ставит `Content-Type` с boundary.
 */
export const useComputeApkSignature = () =>
  useMutation({
    mutationFn: async (file: File) => {
      const formData = new FormData();
      formData.append('file', file);
      // Content-Type задаём явно, как в api/files.ts: у клиента дефолт `application/json`,
      // а для multipart boundary должен расставить браузер.
      const { data } = await apiClient.post<ApkSignatureResult>('/api/qr/apk-signature', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
        timeout: 0,
      });
      return data;
    },
  });
