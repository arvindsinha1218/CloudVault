import { useEffect, useState } from 'react';
import { Download } from 'lucide-react';
import { Modal } from '../common/Modal';
import { Loading } from '../common/Spinner';
import { FileIcon } from '../common/FileIcon';
import { TextPreview } from '../common/TextPreview';
import { previewUrl, downloadFile } from './actions';
import { errorMessage } from '../../services/api';
import { toast } from '../../store/ui';
import type { FileItem } from '../../types';
import { fileKind, formatBytes } from '../../utils/format';

export function PreviewModal({ file, onClose }: { file: FileItem; onClose: () => void }) {
  const [url, setUrl] = useState<string | null>(null);
  const [inline, setInline] = useState(true);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    let alive = true;
    previewUrl(file.id)
      .then((r) => {
        if (!alive) return;
        setInline(r.disposition === 'inline');
        setUrl(r.url);
      })
      .catch((e) => alive && setError(errorMessage(e)));
    return () => {
      alive = false;
    };
  }, [file.id]);
  const kind = fileKind(file.mimeType, file.name);
  return (
    <Modal open onClose={onClose} title={file.name} size="xl"
      footer={<button className="btn-primary" onClick={() => downloadFile(file.id).catch((e) => toast.error(errorMessage(e)))}><Download className="h-4 w-4" /> Download</button>}>
      <div className="flex min-h-[50vh] items-center justify-center rounded-lg bg-slate-100">
        {error ? <p className="text-sm text-red-600">{error}</p>
          : !url ? <Loading />
          : !inline ? (
            <div className="text-center">
              <FileIcon mime={file.mimeType} name={file.name} className="mx-auto h-14 w-14" />
              <p className="mt-3 text-sm text-slate-600">No preview for this file type ({formatBytes(file.sizeBytes)}).</p>
            </div>
          ) : kind === 'image' ? <img src={url} alt={file.name} className="max-h-[70vh] max-w-full object-contain" />
          : kind === 'video' ? <video src={url} controls className="max-h-[70vh] max-w-full" />
          : kind === 'audio' ? <audio src={url} controls />
          : kind === 'pdf' ? <iframe src={url} title={file.name} className="h-[70vh] w-full rounded-lg bg-white" />
          : <TextPreview url={url} title={file.name} />}
      </div>
    </Modal>
  );
}
