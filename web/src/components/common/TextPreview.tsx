import { useEffect, useState } from 'react';
import { Loading } from './Spinner';

const MAX = 1024 * 1024;

/** Renders text/code files as plain text (never as HTML). Falls back to a sandboxed frame if the fetch fails. */
export function TextPreview({ url, title, className = 'max-h-[70vh] min-h-40' }: { url: string; title: string; className?: string }) {
  const [text, setText] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    let alive = true;
    setText(null);
    setFailed(false);
    fetch(url)
      .then(async (r) => {
        if (!r.ok) throw new Error(String(r.status));
        const buf = await r.arrayBuffer();
        const body = new TextDecoder().decode(buf.slice(0, MAX));
        if (alive) setText(buf.byteLength > MAX ? `${body}\n\n… preview truncated at 1 MB. Download to see the full file.` : body);
      })
      .catch(() => alive && setFailed(true));
    return () => {
      alive = false;
    };
  }, [url]);
  if (failed) return <iframe src={url} title={title} className={`w-full rounded-lg bg-white ${className}`} sandbox="" />;
  if (text === null) return <Loading />;
  return <pre className={`w-full overflow-auto whitespace-pre-wrap break-words rounded-lg bg-white p-4 text-left font-mono text-xs text-slate-800 ${className}`}>{text}</pre>;
}
