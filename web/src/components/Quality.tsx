import { useCallback, useEffect, useMemo, useRef, useState, type CSSProperties } from 'react';
import { configOf, personOf, questionsOf, readableFor } from '../access';
import { countLeaks, evaluateOne, GATE, methods, runGate, summarise, type Row } from '../engine/evaluate';
import { docById, passageById } from '../engine';
import { still } from '../motion';
import type { ManageProps } from './Manage';

export function Quality(props: ManageProps) {
  const { state, actorId } = props;
  const some = questionsOf(state, personOf(state, actorId).org).some((q) => q.expected);
  return some ? <Results {...props} /> : (
    <main className="quality"><header><h1>No test questions yet</h1><p>Refused questions and wrong answers appear under Review. Settle a few and they are measured here.</p></header></main>
  );
}

function Results({ state, actorId }: ManageProps) {
  const org = personOf(state, actorId).org;
  const config = configOf(state, org);
  const questions = useMemo(() => questionsOf(state, org), [state, org]);
  const answerable = useMemo(() => questions.filter((g) => g.expected), [questions]);
  const mine = readableFor(state, actorId);
  const [rows, setRows] = useState<Row[]>(() => answerable.map((g) => evaluateOne(g, config)));
  const [picked, setPicked] = useState(3);
  const timer = useRef(0);
  const refusals = useMemo(() => questions.filter((g) => !g.expected).map((g) => evaluateOne(g, config)), [questions, config]);
  const leaks = useMemo(() => countLeaks(questions, state.people.filter((p) => p.org === org).map((p) => readableFor(state, p.id))), [questions, state, org]);
  const running = rows.length < answerable.length;

  const run = useCallback(() => {
    clearInterval(timer.current);
    if (still()) return setRows(answerable.map((g) => evaluateOne(g, config)));
    setRows([]);
    let i = 0;
    timer.current = window.setInterval(() => {
      const row = evaluateOne(answerable[i++], config);
      setRows((r) => [...r, row]);
      if (i === answerable.length) clearInterval(timer.current);
    }, 140);
  }, [answerable, config]);
  useEffect(() => () => clearInterval(timer.current), []);

  const final = summarise(rows, 'reranked');
  const words = summarise(rows, 'words');
  const meaning = summarise(rows, 'meaning');
  const gate = runGate(questions, config);
  const pass = !running && gate.pass && leaks.leaks === 0;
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
              <div className="cells" style={{ '--n': answerable.length } as CSSProperties}>{answerable.map((g, i) => {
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
        <div><h2>{item.question}</h2><p>Asked as {personOf(state, item.reader).name}</p></div>
        <div><h3>Right passage{mine.has(expected.docId) ? `: ${expected.heading}` : ''}</h3><p>{mine.has(expected.docId) ? expected.text : 'You may not open this document, so its text is not shown.'}</p><p className="where">{docById.get(expected.docId)!.title}, page {expected.page}</p></div>
      </section>

      <section className="checks">
        <div><b>{final.total ? Math.round((final.found / final.total) * 100) : 0}%</b><p>of right passages reach the top four. A build fails below {GATE * 100}%.</p></div>
        <div><b>{refusals.filter((r) => !r.answered).length} of {refusals.length}</b><p>questions with no answer in the documents were refused.</p></div>
        <div><b>{leaks.leaks}</b><p>withheld pages appeared in {leaks.searches} searches, every question asked as every person.</p></div>
        <div className={pass ? 'is-pass' : ''}><b>{running ? 'Running' : pass ? 'Pass' : 'Fail'}</b><p>{gate.wronglyRefused > 0 && `${gate.wronglyRefused} good ${gate.wronglyRefused === 1 ? 'question was' : 'questions were'} refused. `}This is the result a pull request would get.</p></div>
      </section>
      <p className="caveat">Measured in your browser just now, on the prototype’s small stand-in search engine and {questions.length} questions it was tuned on. The numbers show how the test works. They say nothing yet about the real system.</p>
    </main>
  );
}
