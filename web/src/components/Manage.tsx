import type { ReactNode } from 'react';
import type { Command, State } from '../access';
import { refuse } from '../access';

export interface ManageProps {
  state: State;
  actorId: string;
  act: (command: Command) => void;
  /** Demo only: opens the page an invited person would get by e-mail. */
  openInvitation?: (personId: string) => void;
}

/** An on/off control that says why when it cannot be used. */
export function Toggle({ on, label, blocked, onChange, id, band }: { on: boolean; label: ReactNode; blocked: string | null; onChange: (on: boolean) => void; id?: string; band?: string }) {
  return (
    <button id={id} data-band={band} type="button" role="switch" aria-checked={on} className="toggle" disabled={!!blocked} title={blocked ?? undefined} onClick={() => onChange(!on)}>
      <i aria-hidden="true" />{label}
    </button>
  );
}

export const blockedBy = ({ state, actorId }: ManageProps) => (command: Command) => refuse(state, actorId, command);

export const when = (at: number) => new Date(at).toLocaleString('en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
