import { useEffect, useState } from 'react';
import { Modal } from './Modal';

interface Props {
  open: boolean;
  title: string;
  label: string;
  initial?: string;
  confirmLabel?: string;
  busy?: boolean;
  onSubmit: (value: string) => void;
  onClose: () => void;
}

export function PromptDialog({ open, title, label, initial = '', confirmLabel = 'Save', busy, onSubmit, onClose }: Props) {
  const [value, setValue] = useState(initial);
  useEffect(() => {
    if (open) setValue(initial);
  }, [open, initial]);
  return (
    <Modal open={open} onClose={onClose} title={title} size="sm">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          if (value.trim()) onSubmit(value.trim());
        }}
      >
        <label className="label" htmlFor="prompt-input">{label}</label>
        <input
          id="prompt-input"
          className="input"
          value={value}
          maxLength={255}
          onChange={(e) => setValue(e.target.value)}
          onFocus={(e) => {
            const dot = e.target.value.lastIndexOf('.');
            e.target.setSelectionRange(0, dot > 0 ? dot : e.target.value.length);
          }}
        />
        <div className="mt-4 flex justify-end gap-2">
          <button type="button" className="btn-secondary" onClick={onClose}>Cancel</button>
          <button type="submit" className="btn-primary" disabled={busy || !value.trim()}>{confirmLabel}</button>
        </div>
      </form>
    </Modal>
  );
}
