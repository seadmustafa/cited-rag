import type { CSSProperties } from 'react';
import { docById } from '../engine';
import { Page } from './Page';

/** The pages of a document in small. Face down for someone who may not read them. */
export function Stack({ docId, shut, band }: { docId: string; shut: boolean; band?: string }) {
  const doc = docById.get(docId)!;
  return (
    <span className={`stack${shut ? ' is-closed' : ''}`} data-band={band} aria-hidden="true">
      {doc.pages.slice(0, 4).map((_, i) => (
        <span key={`${doc.version}-${i}`} className="leaf" style={{ '--i': i, '--d': 0, '--tilt': `${(i % 3) - 1}deg` } as CSSProperties}>
          <span className="leaf-turn">
            <span className="leaf-front">{!shut && <Page docId={docId} page={i + 1} />}</span>
            <span className="leaf-back" />
          </span>
        </span>
      ))}
    </span>
  );
}
