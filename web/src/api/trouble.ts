/**
 * lost     the connection broke, or nothing answers
 * expired  nobody is signed in any more
 * refused  this person may not do this
 * missing  not there, or not open to this person. The API does not say which
 * failed   the server tried and could not
 */
export type Kind = 'lost' | 'expired' | 'refused' | 'missing' | 'failed';

const words: Record<Kind, string> = {
  lost: 'The connection was lost.',
  expired: 'You are signed out.',
  refused: 'You are not allowed to do this.',
  missing: 'This is no longer there, or no longer open to you.',
  failed: 'This did not work. Try again in a moment.',
};

/** Anything that went wrong between this page and the API, in words for a reader. */
export class Trouble extends Error {
  constructor(readonly kind: Kind, message = words[kind]) { super(message); }
}
