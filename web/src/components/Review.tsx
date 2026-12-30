import { useState } from 'react';
import { personOf, questionsOf, readableFor, type QueueItem } from '../access';
import { docById, passageById, passages, retrieve } from '../engine';
import type { ManageProps } from './Manage';
import { useBands } from './useBands';

const reason: Record<QueueItem['why'], string> = {
  refused: 'The answer was a refusal.',
  'rated wrong': 'The asker marked the answer as wrong.',
  'source replaced': 'Its test pointed at a page that was replaced or deleted.',
};

/** One question on the desk: draw the stroke to the passage that answers it. */
function Case({ item, state, actorId, act }: ManageProps & { item: QueueItem }) {
  const mine = readableFor(state, actorId);
  const [answer, setAnswer] = useState<string | null>(null);
  const [other, setOther] = useState('');
  const close = retrieve(item.question, mine).reranked.slice(0, 3).map((r) => r.id);
  const slips = [...close, ...(other && !close.includes(other) ? [other] : [])];
  const rest = passages.filter((p) => mine.has(p.docId) && !close.includes(p.id));
  const { box, paths } = useBands(answer === null ? [] : [['question', `s-${answer || 'none'}`]]);
  const passage = passageById.get(answer ?? '');
  const withheld = passage && !item.readable.includes(passage.docId);
  const asker = personOf(state, item.personId).name;

  return (
    <div className="case" ref={box}>
      <svg aria-hidden="true">{paths.map((p) => <path key={p.key} d={p.d} />)}</svg>
      <div className={`case-question${answer === null ? '' : ' is-joined'}`} data-band="question">
        <p>{asker} asked</p>
        <h2>{item.question}</h2>
        <p>{reason[item.why]}</p>
      </div>
      <div className="slips" role="radiogroup" aria-label="Which passage answers it?">
        {slips.map((id) => {
          const p = passageById.get(id)!;
          return (
            <button key={id} className="slip" role="radio" aria-checked={answer === id} data-band={`s-${id}`} onClick={() => setAnswer(id)}>
              <b>{p.heading}</b><span>{p.text}</span><small>{docById.get(p.docId)!.short}, page {p.page}</small>
            </button>
          );
        })}
        <button className="slip is-none" role="radio" aria-checked={answer === ''} data-band="s-none" onClick={() => setAnswer('')}><b>No document answers it</b><span>Refusing was right.</span></button>
        <label className="sr" htmlFor="other">Another passage</label>
        <select id="other" value={other} onChange={(e) => { setOther(e.target.value); setAnswer(e.target.value || null); }}>
          <option value="">Another passage</option>
          {rest.map((p) => <option key={p.id} value={p.id}>{p.heading} ({docById.get(p.docId)!.short}, page {p.page})</option>)}
        </select>
      </div>
      <div className="case-end">
        <p aria-live="polite">{answer === null ? 'Which passage answers it?' : withheld ? `${asker} may not open this page, so refusing was right. The test will expect a refusal.` : passage ? 'From now on this passage must be found for this question.' : 'From now on this question must be refused.'}</p>
        <div className="row">
          <button className="run" disabled={answer === null} onClick={() => act({ do: 'settle', itemId: item.id, expected: answer || null })}>Make it a test</button>
          <button className="plain" onClick={() => act({ do: 'dismiss', itemId: item.id })}>Dismiss</button>
        </div>
      </div>
    </div>
  );
}

export function Review(props: ManageProps) {
  const { state, actorId } = props;
  const org = personOf(state, actorId).org;
  const items = state.queue.filter((q) => personOf(state, q.personId).org === org);
  const [picked, setPicked] = useState(0);
  const item = items.find((q) => q.id === picked) ?? items[0];
  const tests = questionsOf(state, org);
  const [before] = useState(tests.length);
  return (
    <main className="cloth">
      <h1>{items.length ? `${items.length} ${items.length === 1 ? 'question needs' : 'questions need'} a look` : 'Nothing to review'}</h1>
      {items.length > 1 && <div className="queue" role="group" aria-label="Questions">{items.map((q) => <button key={q.id} aria-pressed={q === item} onClick={() => setPicked(q.id)}>{q.question}</button>)}</div>}
      {item ? <Case key={item.id} item={item} {...props} /> : <p className="lead">Refused questions and answers marked wrong arrive here.</p>}
      <section className="tests">
        <h2>{tests.length} test questions</h2>
        <div aria-hidden="true">{tests.map((t, i) => <i key={`${t.question}${t.reader}`} className={`${t.expected ? '' : 'is-none'}${i >= before ? ' is-new' : ''}`} />)}</div>
        <p>A filled square must be answered, an open one must be refused. They run whenever someone changes the search settings.</p>
      </section>
    </main>
  );
}
