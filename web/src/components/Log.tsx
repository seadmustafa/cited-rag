import { useState, type CSSProperties } from 'react';
import { personOf, visibleLog, type LogEntry, type LogKind } from '../access';
import { when, type ManageProps } from './Manage';

const kinds: [LogKind | 'all', string][] = [['all', 'Everything'], ['question', 'Questions'], ['access', 'Access'], ['document', 'Documents'], ['settings', 'Settings']];
const HOUR = 3_600_000;
const words = (e: LogEntry) => (e.forgotten ? 'A question its reader has deleted' : e.text || 'Asked a question');
const isNo = (e: LogEntry) => /Refused|wrong/.test(e.result);

export function Log({ state, actorId }: ManageProps) {
  const [kind, setKind] = useState<LogKind | 'all'>('all');
  const [find, setFind] = useState('');
  const [copied, setCopied] = useState('');
  const me = personOf(state, actorId);
  const operator = me.roles.includes('operator');
  const auditor = me.roles.includes('auditor');
  const all = visibleLog(state, actorId);
  const name = (e: LogEntry) => personOf(state, e.personId).name;
  const rows = all.filter((e) => (kind === 'all' || e.kind === kind) && `${name(e)} ${e.text} ${e.result} ${e.sources.join(' ')}`.toLowerCase().includes(find.toLowerCase()));
  const [picked, setPicked] = useState(all[0]?.id ?? 0);
  const entry = rows.find((e) => e.id === picked) ?? rows[0];

  // The day as lanes: one for each person, one mark for each entry.
  const [now] = useState(Date.now);
  const end = Math.max(now, all[0]?.at ?? 0);
  const start = Math.min(end - 24 * HOUR, all[all.length - 1]?.at ?? end) - HOUR / 2;
  const x = (at: number) => ((at - start) / (end - start)) * 100;
  const hours: number[] = [];
  const first = new Date(start);
  first.setHours(Math.ceil((first.getHours() + 1) / 6) * 6, 0, 0, 0);
  for (let t = first.getTime(); t < end; t += 6 * HOUR) hours.push(t);
  const lanes = [...new Set([...all].reverse().map((e) => e.personId))];

  const copy = async () => {
    // A leading =, + or @ would run as a formula in a spreadsheet.
    const cell = (v: string) => `"${v.replace(/^[=+\-@]/, "'$&").replace(/"/g, '""')}"`;
    const csv = [['Time', 'Person', 'Kind', 'What', 'Result', 'Sources'], ...rows.map((e) => [new Date(e.at).toISOString(), name(e), e.kind, words(e), e.result, e.sources.join('; ')])].map((r) => r.map(cell).join(',')).join('\n');
    try { await navigator.clipboard.writeText(csv); setCopied('Copied'); } catch { setCopied('Copy was blocked'); }
    setTimeout(() => setCopied(''), 1800);
  };
  const refused = rows.filter(isNo).length;

  return (
    <main className="cloth ledger">
      <h1>{all.length ? `${rows.length} ${rows.length === 1 ? 'entry' : 'entries'}${refused ? `, ${refused} refused or wrong` : ''}` : 'Nothing logged yet'}</h1>
      <p className="lead">{operator ? 'Changes to organisations. What happens inside one is not visible here.' : auditor ? 'Who asked what, which pages were used, and who changed access. Nobody can edit it.' : 'You see that questions were asked, not what they said. Only an auditor sees the text.'}</p>
      {all.length > 0 && <>
        <div className="lanes">
          {lanes.map((id) => (
            <div className="lane" key={id}>
              <span>{personOf(state, id).name}</span>
              <div>{all.filter((e) => e.personId === id).map((e) => (
                <button key={e.id} className={`mark k-${e.kind}${isNo(e) ? ' is-no' : ''}${rows.includes(e) ? '' : ' is-out'}`} aria-pressed={e === entry}
                  style={{ left: `${x(e.at)}%`, '--at': x(e.at) / 100 } as CSSProperties} aria-label={`${when(e.at)}, ${name(e)}, ${words(e)}. ${e.result}`} onClick={() => setPicked(e.id)} />
              ))}</div>
            </div>
          ))}
          <div className="lane hours" aria-hidden="true"><span /><div>{hours.map((t) => <time key={t} style={{ left: `${x(t)}%` }}>{new Date(t).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}</time>)}</div></div>
          <p className="key"><i className="mark k-question" />Answered<i className="mark k-question is-no" />Refused<i className="mark k-access" />Access<i className="mark k-document" />Document<i className="mark k-settings" />Settings</p>
        </div>
        {entry && (
          <section className="entry" key={entry.id} aria-live="polite">
            <div><p>{when(entry.at)}, {name(entry)}</p><h2>{words(entry)}</h2></div>
            <div>{entry.result && <b>{entry.result}</b>}{entry.sources.map((s) => <span key={s}>{s}</span>)}{!entry.sources.length && entry.kind === 'question' && <span>{entry.text || entry.forgotten ? 'No page was used.' : 'The pages used are visible to an auditor.'}</span>}</div>
          </section>
        )}
        <section className="book">
          <div className="filters">
            {!operator && <div className="row" role="group" aria-label="Show">{kinds.map(([id, label]) => <button key={id} className="plain" aria-pressed={kind === id} onClick={() => setKind(id)}>{label}</button>)}</div>}
            <label className="sr" htmlFor="log-find">Search the log</label>
            <input id="log-find" type="search" placeholder="Search the log" value={find} onChange={(e) => setFind(e.target.value)} />
            <button className="plain" onClick={copy}>{copied || 'Copy as CSV'}</button>
          </div>
          <ol className="log">{rows.map((e) => (
            <li key={e.id} className={e === entry ? 'is-picked' : ''}>
              <button onClick={() => { setPicked(e.id); document.querySelector('.lanes')?.scrollIntoView({ block: 'center', behavior: 'smooth' }); }}>
                <time dateTime={new Date(e.at).toISOString()}>{when(e.at)}</time><b>{name(e)}</b><span>{words(e)}</span><em>{e.result}</em>
              </button>
            </li>
          ))}</ol>
          {!rows.length && <p>No entries match.</p>}
        </section>
      </>}
    </main>
  );
}
