import { api } from '../../services/api';
import type { DownloadUrl } from '../../types';

export async function downloadFile(fileId: string) {
  const r = await api<DownloadUrl>(`/files/${fileId}/download-url`, { method: 'POST', body: { disposition: 'attachment' } });
  // The URL is a short-lived bearer secret: use it immediately and never store or log it.
  const a = document.createElement('a');
  a.href = r.url;
  a.rel = 'noopener';
  document.body.appendChild(a);
  a.click();
  a.remove();
}

export async function previewUrl(fileId: string) {
  return api<DownloadUrl>(`/files/${fileId}/download-url`, { method: 'POST', body: { disposition: 'inline' } });
}
