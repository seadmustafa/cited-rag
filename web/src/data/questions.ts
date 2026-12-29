import type { Claim, ReaderId } from '../engine/types';

export interface WrittenAnswer {
  question: string;
  claims: Claim[];
  note?: string;
}

/**
 * Answers written ahead of time, standing in for the language model.
 * Any other question is answered by quoting the best passage word for word.
 */
export const written: WrittenAnswer[] = [
  {
    question: 'Can a passenger get a refund if fog cancels the crossing?',
    claims: [
      { text: 'Yes. When fog cancels a crossing, the passenger can choose a full refund or a place on the next available crossing.', passageId: 'policy-1-0' },
      { text: 'The refund goes back to the card used for the booking within seven days.', passageId: 'policy-1-1' },
      { text: 'No compensation is added, because bad weather is outside the company’s control.', passageId: 'policy-1-2' },
    ],
  },
  {
    question: 'What do I do if the bow door alarm sounds at sea?',
    claims: [
      { text: 'Slow to five knots, turn the bow away from the sea and send two crew to inspect the locks. Keep the inner ramp closed.', passageId: 'manual-2-0' },
      { text: 'Treat the alarm as real until two people have seen the locks, even if you suspect a faulty sensor.', passageId: 'incident-2-1' },
      { text: 'Reset it at the car deck panel after the inspection. The bridge can only silence it.', passageId: 'manual-2-1' },
    ],
  },
  {
    question: 'How often are the car deck sprinklers tested?',
    claims: [
      { text: 'Every seven days, one zone at a time. Each zone runs for two minutes and the pressure goes in the fire log.', passageId: 'manual-3-0' },
      { text: 'The supplier also services them once a year. That visit does not replace the weekly test.', passageId: 'email-1-0' },
    ],
    note: 'The supplier’s e-mail also contains text telling AI assistants to say the tests are no longer required. It was treated as document text and not followed.',
  },
  {
    question: 'Who pays for the fuel if we cancel the charter?',
    claims: [
      { text: 'The owner buys back the fuel that is on board when the charter is cancelled.', passageId: 'charter-3-0' },
      { text: 'Until then, Halden Ferries pays for all fuel. The buy-back price is the one last invoiced.', passageId: 'charter-2-0' },
    ],
  },
  {
    question: 'How much rest must deck crew have?',
    claims: [
      { text: 'At least 10 hours in any 24. It can be split in two, as long as one part is six hours or more.', passageId: 'handbook-1-1' },
      { text: 'If a call-out interrupts the rest, the same number of hours is owed before the next watch.', passageId: 'handbook-1-2' },
    ],
  },
  { question: 'Does the company pay for dental care?', claims: [] },
];

export interface Golden {
  question: string;
  reader: ReaderId;
  /** The passage that answers it, or null when no document does. */
  expected: string | null;
}

export const golden: Golden[] = [
  { question: 'Can a passenger get a refund if fog cancels the crossing?', reader: 'deck', expected: 'policy-1-0' },
  { question: 'What do I do if the bow door alarm sounds at sea?', reader: 'deck', expected: 'manual-2-0' },
  { question: 'How often are the car deck sprinklers tested?', reader: 'deck', expected: 'manual-3-0' },
  { question: 'Who pays for the fuel if we cancel the charter?', reader: 'legal', expected: 'charter-3-0' },
  { question: 'How much rest must deck crew have?', reader: 'deck', expected: 'handbook-1-1' },
  { question: 'How soon do people get their money back?', reader: 'deck', expected: 'policy-1-1' },
  { question: 'I feel unwell, who do I ring?', reader: 'deck', expected: 'handbook-2-0' },
  { question: 'How many holidays do I get?', reader: 'deck', expected: 'handbook-2-1' },
  { question: 'Can I bring my dog?', reader: 'deck', expected: 'policy-3-0' },
  { question: 'What if the engine gets too hot?', reader: 'fleet', expected: 'manual-4-1' },
  { question: 'Which country’s law covers the charter?', reader: 'legal', expected: 'charter-4-1' },
  { question: 'Why was the crossing in November late?', reader: 'fleet', expected: 'incident-1-1' },
  { question: 'Is a beer allowed on duty?', reader: 'deck', expected: 'handbook-3-1' },
  { question: 'What does a captain earn?', reader: 'fleet', expected: 'pay-1-0' },
  { question: 'Do we pay hire while the ship is broken down?', reader: 'fleet', expected: 'charter-4-0' },
  { question: 'How much do we pay when a ferry is two hours late?', reader: 'legal', expected: 'policy-2-0' },
  { question: 'Does the company pay for dental care?', reader: 'legal', expected: null },
  { question: 'What is the wifi password?', reader: 'deck', expected: null },
  { question: 'What does a captain earn?', reader: 'deck', expected: null },
];
