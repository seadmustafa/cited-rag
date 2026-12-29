import { useMemo, useState, type CSSProperties } from 'react';
import { configOf, personOf, questionsOf } from '../access';
import { passageById, retrieve } from '../engine';
import { runGate } from '../engine/evaluate';
import type { Config } from '../engine/types';
import { blockedBy, Toggle, type ManageProps } from './Manage';

/** US dollars for a million tokens, from the Claude documentation on 29 December 2026. */
const models: { id: Config['model']; name: string; input: number; output: number; from?: boolean }[] = [
  { id: 'haiku', name: 'Claude Haiku 5.5', input: 0.1, output: 0.5, from: true },
  { id: 'sonnet', name: 'Claude Sonnet 5.6', input: 2, output: 10 },
  { id: 'opus', name: 'Claude Opus 5.6', input: 4, output: 20 },
];
const INSTRUCTIONS = 700;
const ANSWER = 200;
const RESEARCH = 6;
const money = (n: number) => `$${n < 10 ? n.toFixed(2) : Math.round(n).toLocaleString('en-US')}`;

export function Settings(props: ManageProps) {
  const { state, actorId, act } = props;
  const org = personOf(state, actorId).org!;
  const saved = configOf(state, org);
  const [c, setC] = useState<Config>(saved);
  const [perDay, setPerDay] = useState(120);
  const [share, setShare] = useState(20);
  const questions = questionsOf(state, org);
  const gate = useMemo(() => (questions.some((q) => q.expected) ? runGate(questions, c) : null), [c, questions.length]);
  const change = (part: Partial<Config>) => setC({ ...c, ...part });
  const same = JSON.stringify(c) === JSON.stringify(saved);
  const command = { do: 'saveConfig', config: c, gatePassed: gate?.pass ?? true } as const;
  const no = blockedBy(props)(command);

  // Measured on the test questions: about four letters to a token.
  const evidence = useMemo(() => {
    const all = new Set([...passageById.values()].map((p) => p.docId).filter((id) => state.owners[id] && personOf(state, state.owners[id]).org === org));
    const sample = questions.length ? questions : [{ question: 'price safety crane' }];
    return sample.reduce((n, q) => n + retrieve(q.question, all, c).reranked.slice(0, c.keep).reduce((m, r) => m + passageById.get(r.id)!.text.length / 4, 0), 0) / sample.length;
  }, [c, questions.length, org]);
  const model = models.find((m) => m.id === c.model)!;
  const one = ((INSTRUCTIONS + evidence) * model.input + ANSWER * model.output) / 1e6;
  const month = perDay * 30 * one * (1 + (share / 100) * (RESEARCH - 1));
  const limit = state.orgs.find((o) => o.id === org)!.limit;
  const day = Math.floor((limit / month) * 30);

  const lost = gate?.wronglyRefused ?? 0;
  const bluffed = gate ? gate.none - gate.refused : 0;
  const pct = Math.round(c.threshold * 100);
  const missed = gate ? gate.total - gate.found : 0;
  // Dots with the same evidence stack instead of hiding each other.
  const heights = new Map<string, number>();
  const dots = (gate?.rows ?? []).map((r) => {
    const at = Math.round(Math.min(1, r.evidence) * 40) / 40;
    const key = `${!!r.item.expected}${at}`;
    const level = heights.get(key) ?? 0;
    heights.set(key, level + 1);
    return { r, at, level, wrong: r.answered !== !!r.item.expected };
  });

  return (
    <main className="cloth tuning">
      <h1 aria-live="polite">{!gate ? 'No test questions yet' : bluffed ? `Would answer ${bluffed} ${bluffed === 1 ? 'question' : 'questions'} it should refuse` : lost ? `Would refuse ${lost} ${lost === 1 ? 'question' : 'questions'} it can answer` : missed ? `Would miss the right passage ${missed} ${missed === 1 ? 'time' : 'times'}` : `All ${gate.rows.length} test questions come out right`}</h1>
      <p className="lead">{gate ? 'Every change runs the test questions at once. Drag the line and watch them change sides.' : 'Settle questions under Review to build tests for this organisation.'}</p>

      <div className="balance" style={{ '--t': c.threshold } as CSSProperties}>
        <div className="sides" aria-hidden="true"><b>Refused</b><b>Answered</b></div>
        <div className="field">
          {dots.map(({ r, at, level, wrong }) => (
            <i key={`${r.item.question}${r.item.reader}`} className={`${r.item.expected ? 'has-answer' : 'has-none'}${wrong ? ' is-wrong' : ''}`} title={`${r.item.question} ${Math.round(r.evidence * 100)}%`} style={{ left: `calc(24px + (100% - 48px) * ${at})`, '--y': level } as CSSProperties} />
          ))}
          <span className="line"><b>{pct}%</b></span>
          <input aria-label="Evidence needed before answering" type="range" min="0" max="1" step="0.05" value={c.threshold} onChange={(e) => change({ threshold: Number(e.target.value) })} aria-valuetext={`${pct}%`} />
        </div>
        <p><i className="has-answer" /> A document answers it <i className="has-none" /> No document does <span>Evidence found, from 0% to 100% of the question</span></p>
      </div>

      <form className="pens" onSubmit={(e) => { e.preventDefault(); act(command); }}>
        <fieldset><legend>Search</legend>
          {([['both', 'Meaning and words'], ['meaning', 'Meaning'], ['words', 'Words']] as const).map(([id, label]) => (
            <label key={id} className={`pen pen-${id}`}><input type="radio" name="method" checked={c.method === id} onChange={() => change({ method: id })} /><span>{label}</span></label>
          ))}
          <Toggle on={c.rerank} label="Re-rank the results" blocked={null} onChange={(rerank) => change({ rerank })} />
        </fieldset>
        <fieldset><legend>Passages sent to the model</legend>
          <div className="sheets">{Array.from({ length: 8 }, (_, i) => (
            <label key={i} className={i < c.keep ? 'is-in' : ''}><input type="radio" name="keep" checked={c.keep === i + 1} onChange={() => change({ keep: i + 1 })} aria-label={String(i + 1)} /><span>{i + 1}</span></label>
          ))}</div>
        </fieldset>
        <fieldset><legend>Model</legend>
          {models.map((m) => <label key={m.id} className="pen"><input type="radio" name="model" checked={c.model === m.id} onChange={() => change({ model: m.id })} /><span>{m.name}</span></label>)}
        </fieldset>
        <div className={`seal${gate && !gate.pass ? ' is-fail' : ''}`}>
          <p key={String(gate?.pass)}>{gate ? (gate.pass ? 'Passes' : 'Fails') : 'No gate'}</p>
          <span aria-live="polite">{same ? 'These settings are in use.' : no ?? 'Save to use them from the next question.'}</span>
          <div className="row"><button className="run" disabled={same || !!no}>Save</button><button type="button" className="plain" disabled={same} onClick={() => setC(saved)}>Undo</button></div>
        </div>
      </form>

      <section className="month">
        <div>
          <h2>{model.from ? 'From ' : 'About '}{money(month)} a month</h2>
          <p>{month > limit ? `The limit of $${limit} would be reached on day ${Math.max(1, day)}. After that, readers get quotes instead of written answers.` : `Within the limit of $${limit} that the platform operator set.`}</p>
          <div className="row">
            <label htmlFor="per-day">Questions a day <input id="per-day" type="number" min="1" max="100000" value={perDay} onChange={(e) => setPerDay(Math.min(100000, Math.max(1, Number(e.target.value) || 1)))} /></label>
            <label htmlFor="share">Research, % <input id="share" type="number" min="0" max="100" value={share} onChange={(e) => setShare(Math.min(100, Math.max(0, Number(e.target.value) || 0)))} /></label>
          </div>
        </div>
        <div className="days" aria-hidden="true">{Array.from({ length: 30 }, (_, i) => <i key={i} className={i < day ? '' : 'is-over'} style={{ '--i': i } as CSSProperties}>{i + 1}</i>)}</div>
        <p className="caveat">An estimate, not a bill. It counts {INSTRUCTIONS} tokens of instructions, {Math.round(evidence)} of evidence and {ANSWER} of answer. Research counts as {RESEARCH} questions, its maximum. Price for a million tokens: {model.from && 'from '}${model.input} in, ${model.output} out.</p>
      </section>
    </main>
  );
}
