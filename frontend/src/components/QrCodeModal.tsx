import { useEffect, useId, useState } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { apiClient } from '../api/client';
import { X, Printer } from 'lucide-react';
import toast from 'react-hot-toast';
import { useModalDialog } from '../hooks/useModalDialog';

interface QrCodeModalProps {
  deviceId: string;
  deviceName: string;
  onClose: () => void;
}

export function QrCodeModal({ deviceId, deviceName, onClose }: QrCodeModalProps) {
  const [payload, setPayload] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const titleId = useId();
  // QR-код — информационное окно: светлый откат (клик по фону) сохранён, как было
  // у прежнего оверлея (`onClick={onClose}`).
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose, true, true);

  useEffect(() => {
    const fetchPayload = async () => {
      try {
        const { data } = await apiClient.get<{ payload: string }>(`/api/devices/${deviceId}/qr-payload`);
        setPayload(data.payload);
      } catch {
        toast.error('Ошибка генерации QR-кода. Устройство не найдено в базе.');
        onClose();
      } finally {
        setLoading(false);
      }
    };
    fetchPayload();
  }, [deviceId, onClose]);

  const handlePrint = () => {
    const printWindow = window.open('', '', 'width=600,height=600');
    if (!printWindow) return;
    
    // Получаем SVG-код для печати
    const svgElement = document.getElementById('qr-svg');
    const svgHtml = svgElement ? svgElement.outerHTML : '';

    printWindow.document.write(`
      <html>
        <head>
          <title>Печать QR-кода</title>
          <style>
            body { display: flex; flex-direction: column; align-items: center; justify-content: center; height: 100vh; font-family: sans-serif; margin: 0; }
            .qr-container { text-align: center; }
            h2 { margin-bottom: 10px; }
            p { color: #666; margin-bottom: 20px; font-size: 14px; }
          </style>
        </head>
        <body>
          <div class="qr-container">
            <h2>${deviceName}</h2>
            <p>${deviceId}</p>
            ${svgHtml}
          </div>
        </body>
      </html>
    `);
    printWindow.document.close();
    printWindow.focus();
    setTimeout(() => {
      printWindow.print();
      printWindow.close();
    }, 250);
  };

  return (
    <dialog
      ref={dialogRef}
      className="modal-dialog is-card max-w-sm"
      aria-labelledby={titleId}
      closedby="any"
    >
      <div className="p-6 flex flex-col items-center">
        <div className="w-full flex justify-between items-center mb-6">
          <h2 id={titleId} className="text-xl font-bold text-gray-800">Развертывание</h2>
          <button onClick={() => dialogRef.current?.close()} className="text-gray-400 hover:text-gray-600">
            <X className="w-6 h-6" />
          </button>
        </div>

        {loading ? (
          <div className="py-20 text-gray-500 animate-pulse">Генерация QR-кода...</div>
        ) : payload ? (
          <>
            <div className="bg-white p-4 rounded-xl shadow-sm border border-gray-200 mb-6">
              <QRCodeSVG 
                id="qr-svg" 
                value={payload} 
                size={220} 
                level="M" 
                includeMargin={false} 
              />
            </div>
            <div className="text-center w-full mb-6">
              <p className="font-semibold text-gray-900">{deviceName}</p>
              <p className="text-sm text-gray-500 font-mono mt-1">{deviceId}</p>
            </div>
            <button
              onClick={handlePrint}
              className="w-full bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-4 py-2.5 font-medium flex items-center justify-center gap-2 transition-colors"
            >
              <Printer className="w-5 h-5" />
              Распечатать
            </button>
          </>
        ) : (
          <div className="py-20 text-red-500">Ошибка загрузки данных</div>
        )}
      </div>
    </dialog>
  );
}
