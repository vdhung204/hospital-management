import { QRCodeSVG } from 'qrcode.react';
import PrintSheet from '@/components/PrintSheet';

export default function VisitSlip({ id, name, close }: { id: number; name: string; close: () => void }) {
  const code = 'HM-V1-' + id;
  return (
    <PrintSheet close={close}>
      <div className="text-center">
        <h2 className="text-xl font-bold">Phiếu khám ngoại trú</h2>
        <p className="my-2">{name}</p>
        <QRCodeSVG value={code} size={192} marginSize={4} className="mx-auto" />
        <p className="font-mono">{code}</p>
        <p className="mt-4 text-sm">
          Xuất trình phiếu tại quầy thu ngân sau khi bác sĩ hoàn thành lượt khám.
        </p>
      </div>
    </PrintSheet>
  );
}
