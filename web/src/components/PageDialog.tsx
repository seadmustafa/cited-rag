import { useLayoutEffect, useRef } from 'react';
import { useLibrary } from '../library';
import { flyFrom } from '../motion';

interface Props {
  docId: string;
  page: number;
  from: DOMRect | null;
  onTurn: (page: number) => void;
  onClose: () => void;
}

export function PageDialog({ docId, page, from, onTurn, onClose }: Props) {
  const { papers, Sheet } = useLibrary();
  const dialog = useRef<HTMLDialogElement>(null);
  const sheet = useRef<HTMLDivElement>(null);
  const doc = papers.find((p) => p.id === docId);
  const total = doc?.pages ?? 0;

  useLayoutEffect(() => {
    if (!dialog.current?.open) dialog.current?.showModal();
    if (from && sheet.current) flyFrom(sheet.current, from);
  }, [from]);
  if (!doc) return null;

  return (
    <dialog
      ref={dialog}
      className="viewer"
      aria-label={`${doc.title}, page ${page}`}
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
      <div ref={sheet} className="sheet" key={page}><Sheet docId={docId} page={page} version={doc.version} /></div>
    </dialog>
  );
}
