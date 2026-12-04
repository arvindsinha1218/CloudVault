import { File, FileArchive, FileAudio, FileCode, FileImage, FileSpreadsheet, FileText, FileVideo, Folder, Presentation } from 'lucide-react';
import { fileKind, cx } from '../../utils/format';

const styles: Record<string, string> = {
  image: 'text-fuchsia-500', video: 'text-rose-500', audio: 'text-amber-500', pdf: 'text-red-500', doc: 'text-blue-600',
  sheet: 'text-emerald-600', slide: 'text-orange-500', archive: 'text-yellow-600', text: 'text-slate-500', code: 'text-indigo-500', other: 'text-slate-400',
};

export function FileIcon({ mime, name, className }: { mime?: string | null; name?: string; className?: string }) {
  const kind = fileKind(mime, name);
  const cls = cx(styles[kind], className ?? 'h-5 w-5');
  switch (kind) {
    case 'image': return <FileImage className={cls} />;
    case 'video': return <FileVideo className={cls} />;
    case 'audio': return <FileAudio className={cls} />;
    case 'pdf': case 'doc': case 'text': return <FileText className={cls} />;
    case 'sheet': return <FileSpreadsheet className={cls} />;
    case 'slide': return <Presentation className={cls} />;
    case 'archive': return <FileArchive className={cls} />;
    case 'code': return <FileCode className={cls} />;
    default: return <File className={cls} />;
  }
}

export function FolderIcon({ className }: { className?: string }) {
  return <Folder className={cx('fill-amber-300/60 text-amber-500', className ?? 'h-5 w-5')} />;
}
