import { useLayoutEffect, useRef } from 'react';
import { docById } from '../engine';
import { flyFrom } from '../motion';
import { Page } from './Page';

interface Props {
  docId: string;
  page: number;
  from: DOMRect | null;
  onTurn: (page: number) => void;
  onClose: () => void;
}

export function PageDialog({ docId, page, from, onTurn, onClose }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const sheet = useRef<HTMLDivElement>(null);
  const total = docById.get(docId)!.pages.length;

  useLayoutEffect(() => {
    if (!dialog.current?.open) dialog.current?.showModal();
    if (from && sheet.current) flyFrom(sheet.current, from);
  }, [from]);

  return (
    <dialog
      ref={dialog}
      className="viewer"
      aria-label={`${docById.get(docId)!.title}, page ${page}`}
      onClose={onClose}
      onClick={(e) => e.target === dialog.current && dialog.current.close()}
      onKeyDown={(e) => {
        if (e.key === 'ArrowRight' && page < total) onTurn(page + 1);
        if (e.key === 'ArrowLeft' && page > 1) onTurn(page - 1);
      }}
    >
      <div className="viewer-bar">
        <button onClick={() => onTurn(page - 1)} disabled={page === 1}>Previous</button>
        <span>Page {page} of {total}</span>
        <button onClick={() => onTurn(page + 1)} disabled={page === total}>Next</button>
        <button onClick={() => dialog.current?.close()}>Close</button>
      </div>
      <div ref={sheet} className="sheet" key={page}><Page docId={docId} page={page} /></div>
    </dialog>
  );
}
