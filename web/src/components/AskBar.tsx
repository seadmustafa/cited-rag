import { useEffect, useRef, useState } from 'react';

export function AskBar({ onAsk, label, compact, research, onMode }: { onAsk: (q: string) => void; research: boolean; onMode: (research: boolean) => void; label: string; compact?: boolean }) {
  const [text, setText] = useState('');
  const input = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const focus = (e: KeyboardEvent) => {
      if (e.key !== '/' || /INPUT|TEXTAREA|SELECT/.test((e.target as HTMLElement).tagName)) return;
      e.preventDefault();
      input.current?.focus();
    };
    addEventListener('keydown', focus);
    return () => removeEventListener('keydown', focus);
  }, []);

  return (
    <form
      className={`ask${compact ? ' is-compact' : ''}`}
      onSubmit={(e) => {
        e.preventDefault();
        if (text.trim()) { onAsk(text.trim()); setText(''); }
      }}
    >
      <label className="sr" htmlFor="question">{label}</label>
      <input id="question" ref={input} value={text} onChange={(e) => setText(e.target.value)} placeholder={label} autoComplete="off" maxLength={300} />
      <button type="button" className="mode" aria-pressed={research} title="Split the question and search several times" onClick={() => onMode(!research)}>Research</button>
      <button type="submit" disabled={!text.trim()}>Ask</button>
    </form>
  );
}
