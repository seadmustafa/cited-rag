import { useCallback, useEffect, useState } from 'react';
import type { Api } from '../api/http';
import type { components } from '../api/schema';
import { Comparison } from '../components/Compare';
import { PastQuestions, type PastPage, type PastQuestion } from '../components/PastQuestions';
import type { Change } from '../engine/diff';
import type { Library } from '../library';

type Run = components['schemas']['QuestionRun'];
const AT_ONCE = 20;

const past = (r: Run): PastQuestion => ({
  id: r.id, text: r.question, at: Date.parse(r.askedAt), wrong: r.markedWrong,
  result: r.outcome === 'refused' ? 'refused' : r.outcome === 'answered' || r.outcome === 'quoted' ? 'answered' : 'unfinished',
  pages: r.pages.map((p) => ({ docId: p.documentId, name: p.title, page: p.page, version: p.version, state: p.state, visible: !!p.documentId })),
});

interface Props { api: Api; library: Library; onAsk: (question: string) => void; onTrouble: (e: unknown) => void }

/** The server checks for every page whether this reader can still open it, each time the list is fetched. */
export function LiveHistory({ api, library, onAsk, onTrouble }: Props) {
  const [runs, setRuns] = useState<Run[] | null>(null);
  const [more, setMore] = useState(false);
  const fetchBefore = useCallback(async (before?: string) => {
    try {
      const found = await api.get('/api/questions', { limit: AT_ONCE, before });
      setRuns((r) => [...(before ? r ?? [] : []), ...found]);
      setMore(found.length === AT_ONCE);
    } catch (e) { onTrouble(e); }
  }, [api, onTrouble]);
  useEffect(() => void fetchBefore(), [fetchBefore]);

  const forget = async (id: string) => {
    try { await api.send('DELETE', '/api/questions/{id}', { id }); setRuns((r) => r!.filter((x) => x.id !== id)); } catch (e) { onTrouble(e); }
  };
  if (!runs) return <main className="cloth" aria-busy="true" />;
  return <PastQuestions items={runs.map(past)} onAsk={onAsk} onForget={forget} onMore={more ? () => fetchBefore(runs.at(-1)!.askedAt) : undefined}
    compare={(page, close) => <LiveCompare key={`${page.docId}/${page.version}`} api={api} page={page} title={library.papers.find((p) => p.id === page.docId)?.title ?? page.name} onClose={close} onTrouble={onTrouble} />} />;
}

function LiveCompare({ api, page, title, onClose, onTrouble }: { api: Api; page: PastPage; title: string; onClose: () => void; onTrouble: (e: unknown) => void }) {
  const [old, setOld] = useState(page.version);
  const [found, setFound] = useState<{ versions: number[]; old: number; rows: Change[] } | null>(null);
  useEffect(() => {
    let gone = false;
    const id = page.docId!;
    Promise.all([api.get('/api/documents/{id}/versions', { id }), api.get('/api/documents/{id}/changes', { id, from: old })])
      .then(([v, rows]) => { if (!gone) setFound({ versions: v.map((x) => x.number), old, rows }); }, (e) => { if (!gone) { onTrouble(e); onClose(); } });
    return () => { gone = true; };
  }, [api, page.docId, old]);
  if (!found) return <section className="access compare" aria-busy="true" />;
  const [now, ...olds] = found.versions;
  return <Comparison title={title} now={now} old={found.old} olds={olds.reverse()} rows={found.rows} onPick={setOld} onClose={onClose} />;
}
