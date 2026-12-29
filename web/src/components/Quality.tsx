import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { readers } from '../data/corpus';
import { countLeaks, evaluateOne, GATE, golden, methods, summarise, type Row } from '../engine/evaluate';
import { docById, passageById } from '../engine';
import { still } from '../motion';

const answerable = golden.filter((g) => g.expected);
const unanswerable = golden.filter((g) => !g.expected);

export function Quality({ onAsk }: { onAsk: (question: string, reader: (typeof golden)[number]['reader']) => void }) {
  const [rows, setRows] = useState<Row[]>(() => answerable.map(evaluateOne));
  const [picked, setPicked] = useState(3);
  const timer = useRef(0);
  const refusals = useMemo(() => unanswerable.map(evaluateOne), []);
  const leaks = useMemo(countLeaks, []);
  const running = rows.length < answerable.length;

  const run = useCallback(() => {
    clearInterval(timer.current);
    if (still()) return setRows(answerable.map(evaluateOne));
    setRows([]);
    let i = 0;
    timer.current = window.setInterval(() => {
      const row = evaluateOne(answerable[i++]);
      setRows((r) => [...r, row]);
      if (i === answerable.length) clearInterval(timer.current);
    }, 140);
  }, []);
  useEffect(() => () => clearInterval(timer.current), []);

  const final = summarise(rows, 'reranked');
  const words = summarise(rows, 'words');
  const meaning = summarise(rows, 'meaning');
  const pass = !running && final.found / final.total >= GATE && leaks.leaks === 0;
  const item = answerable[picked];
  const expected = passageById.get(item.expected!)!;

  return (
    <main className="quality">
      <header>
        <h1>The right passage comes first in {final.first} of {final.total || 0} test questions</h1>
        <p>With word search alone it was {words.first}, with meaning alone {meaning.first}. Each square is one question, and its number is where the right passage landed. Empty means it missed the top four.</p>
        <button className="run" onClick={run} disabled={running}>{running ? `Testing ${rows.length + 1} of ${answerable.length}` : 'Run the test again'}</button>
      </header>

      <div className="grid" role="group" aria-label="Rank of the right passage by method and question">
        {methods.map((m) => {
          const s = summarise(rows, m.id);
          return (
            <div className="line" key={m.id}>
              <span className="method">{m.label}</span>
              <div className="cells">{answerable.map((g, i) => {
                const rank = rows[i]?.ranks[m.id];
                return (
                  <button key={g.question} aria-label={`${m.label}. ${g.question} ${rank === undefined ? 'not run' : rank ? `position ${rank}` : 'missed'}`}
                    className={`cell r${rank ?? 'x'}${i === picked ? ' is-picked' : ''}`} onClick={() => setPicked(i)}>{rank || ''}</button>
                );
              })}</div>
              <span className="score"><b>{s.first}</b> first, <b>{s.found}</b> in top four</span>
            </div>
          );
        })}
      </div>

      <section className="picked" aria-live="polite">
        <div><h2>{item.question}</h2><p>Asked as {readers.find((r) => r.id === item.reader)!.name}</p></div>
        <div><h3>Right passage: {expected.heading}</h3><p>{expected.text}</p><p className="where">{docById.get(expected.docId)!.title}, page {expected.page}</p></div>
        <button className="run" onClick={() => onAsk(item.question, item.reader)}>Ask it</button>
      </section>

      <section className="checks">
        <div><b>{final.total ? Math.round((final.found / final.total) * 100) : 0}%</b><p>of right passages reach the top four. A build fails below {GATE * 100}%.</p></div>
        <div><b>{refusals.filter((r) => !r.answered).length} of {refusals.length}</b><p>questions with no answer in the documents were refused.</p></div>
        <div><b>{leaks.leaks}</b><p>withheld pages appeared in {leaks.searches} searches, every question asked as every reader.</p></div>
        <div className={pass ? 'is-pass' : ''}><b>{running ? 'Running' : pass ? 'Pass' : 'Fail'}</b><p>This is the result a pull request would get.</p></div>
      </section>
      <p className="caveat">Measured in your browser just now, on the prototype’s small stand-in search engine and {golden.length} hand-written questions it was tuned on. The numbers show how the test works. They say nothing yet about the real system.</p>
    </main>
  );
}
