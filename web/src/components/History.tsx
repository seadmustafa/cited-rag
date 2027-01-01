import { historyOf, readableFor } from '../access';
import { docById, oldVersions } from '../engine';
import { Compare } from './Compare';
import type { ManageProps } from './Manage';
import { PastQuestions, type PastPage } from './PastQuestions';

/** The history of the demo. */
export function History({ state, actorId, act, onAsk }: ManageProps & { onAsk: (question: string) => void }) {
  const mine = readableFor(state, actorId);
  const items = historyOf(state, actorId).map((e) => ({
    id: String(e.id), text: e.text, at: e.at, result: e.result === 'Refused' ? 'refused' as const : 'answered' as const,
    pages: (e.pages ?? []).map((p): PastPage => {
      const doc = docById.get(p.docId);
      const state = !doc ? 'deleted' : !mine.has(p.docId) ? 'closed' : doc.version > p.version && oldVersions.has(p.docId) ? 'replaced' : 'current';
      return { ...p, state, visible: state === 'current' && p.page <= doc!.pages.length };
    }),
  }));
  return <PastQuestions items={items} onAsk={onAsk} onForget={(id) => act({ do: 'forget', logId: Number(id) })} compare={(p, close) => <Compare docId={p.docId!} version={p.version} onClose={close} />} />;
}
