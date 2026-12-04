import { Modal } from '../common/Modal';
import { FileIcon } from '../common/FileIcon';
import { ScanBadge } from '../common/Badges';
import type { FileItem } from '../../types';
import { formatBytes, formatDate } from '../../utils/format';

export function DetailsDialog({ file, onClose }: { file: FileItem; onClose: () => void }) {
  const rows: [string, React.ReactNode][] = [
    ['Type', file.mimeType],
    ['Size', formatBytes(file.sizeBytes)],
    ['Owner', file.ownerName],
    ['Created', formatDate(file.createdAt, true)],
    ['Modified', formatDate(file.updatedAt, true)],
    ['Last opened', formatDate(file.lastAccessedAt, true)],
    ['Sharing', file.shared ? 'Shared via link or with people' : 'Private'],
    ['Security scan', file.scanStatus === 'CLEAN' ? 'Passed' : <ScanBadge status={file.scanStatus} />],
    ['Your access', file.access === 'MEMBER' ? 'Workspace member' : file.access === 'EDIT' ? 'Can edit' : 'Can view'],
  ];
  return (
    <Modal open onClose={onClose} title="Details" size="sm">
      <div className="mb-4 flex items-center gap-3">
        <FileIcon mime={file.mimeType} name={file.name} className="h-8 w-8" />
        <p className="break-all font-medium">{file.name}</p>
      </div>
      <dl className="space-y-2 text-sm">
        {rows.map(([k, v]) => (
          <div key={k} className="flex gap-3">
            <dt className="w-28 shrink-0 text-slate-500">{k}</dt>
            <dd className="text-slate-800">{v}</dd>
          </div>
        ))}
      </dl>
    </Modal>
  );
}
