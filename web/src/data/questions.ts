import type { Claim } from '../engine/types';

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
      { text: 'Slow to five knots, turn the bow away from the sea and send two crew to inspect the locks. Keep the inner ramp closed.', passageId: 'manual.v2-2-0' },
      { text: 'Treat the alarm as real until two people have seen the locks, even if you suspect a faulty sensor.', passageId: 'incident-2-1' },
      { text: 'Reset it at the car deck panel after the inspection. The bridge can only silence it.', passageId: 'manual.v2-2-1' },
    ],
  },
  {
    question: 'How often are the car deck sprinklers tested?',
    claims: [
      { text: 'Every seven days, one zone at a time. Each zone runs for two minutes and the pressure goes in the fire log.', passageId: 'manual.v2-3-0' },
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
  {
    question: 'When did the bow door alarm sound before?',
    claims: [
      { text: 'Yes, on 9 November 2025, 40 minutes after MV Skarven left Halden. The captain slowed to five knots and sent two crew forward.', passageId: 'incident-1-0' },
    ],
  },
  { question: 'Does the company pay for dental care?', claims: [] },
];

export interface Golden {
  question: string;
  reader: string;
  /** Added in the prototype: the documents the reader could open at that moment. */
  readable?: string[];
  /** The passage that answers it, or null when no document does. */
  expected: string | null;
}

export const golden: Golden[] = [
  { question: 'Can a passenger get a refund if fog cancels the crossing?', reader: 'ines', expected: 'policy-1-0' },
  { question: 'What do I do if the bow door alarm sounds at sea?', reader: 'ines', expected: 'manual.v2-2-0' },
  { question: 'How often are the car deck sprinklers tested?', reader: 'ines', expected: 'manual.v2-3-0' },
  { question: 'Who pays for the fuel if we cancel the charter?', reader: 'ruth', expected: 'charter-3-0' },
  { question: 'How much rest must deck crew have?', reader: 'ines', expected: 'handbook-1-1' },
  { question: 'How soon do people get their money back?', reader: 'ines', expected: 'policy-1-1' },
  { question: 'I feel unwell, who do I ring?', reader: 'ines', expected: 'handbook-2-0' },
  { question: 'How many holidays do I get?', reader: 'ines', expected: 'handbook-2-1' },
  { question: 'Can I bring my dog?', reader: 'ines', expected: 'policy-3-0' },
  { question: 'What if the engine gets too hot?', reader: 'tomas', expected: 'manual.v2-4-1' },
  { question: 'Which country’s law covers the charter?', reader: 'ruth', expected: 'charter-4-1' },
  { question: 'Why was the crossing in November late?', reader: 'tomas', expected: 'incident-1-1' },
  { question: 'Is a beer allowed on duty?', reader: 'ines', expected: 'handbook-3-1' },
  { question: 'What does a captain earn?', reader: 'tomas', expected: 'pay-1-0' },
  { question: 'Do we pay hire while the ship is broken down?', reader: 'tomas', expected: 'charter-4-0' },
  { question: 'How much do we pay when a ferry is two hours late?', reader: 'ruth', expected: 'policy-2-0' },
  { question: 'Does the company pay for dental care?', reader: 'ruth', expected: null },
  { question: 'What is the wifi password?', reader: 'ines', expected: null },
  { question: 'What does a captain earn?', reader: 'ines', expected: null },
];

/** Research plans written ahead of time, standing in for a model that plans. */
export const plans: { question: string; steps: string[] }[] = [
  {
    question: 'Skarven breaks down for two days. What do we owe passengers, and do we still pay hire?',
    steps: ['Can a passenger get a refund if we cancel the crossing?', 'Do we pay for a hotel for an overnight stay?', 'Do we pay hire while the ship is broken down?'],
  },
  {
    question: 'What does it cost to end the charter early, and what has the board decided?',
    steps: ['What is the fee if the charterer cancels the charter?', 'What did the board agree about cancelling the charter in 2026?'],
  },
];

/** Follow-ups rewritten ahead of time, standing in for a model that resolves them. */
export const followUps: { before: string; asked: string; means: string }[] = [
  { before: 'Can a passenger get a refund if fog cancels the crossing?', asked: 'And how fast is it paid?', means: 'How soon is a refund paid?' },
  { before: 'Can a passenger get a refund if fog cancels the crossing?', asked: 'What if we are only two hours late?', means: 'How much do we pay when a ferry is two hours late?' },
  { before: 'What do I do if the bow door alarm sounds at sea?', asked: 'Has it happened before?', means: 'When did the bow door alarm sound before?' },
  { before: 'What do I do if the bow door alarm sounds at sea?', asked: 'And what do we check before we leave?', means: 'What must the bow door panel show before departure from the berth?' },
  { before: 'How often are the car deck sprinklers tested?', asked: 'What if the pressure is low?', means: 'What if a car deck sprinkler zone has low pressure?' },
  { before: 'Who pays for the fuel if we cancel the charter?', asked: 'And what does it cost to cancel?', means: 'What is the fee if the charterer cancels the charter?' },
  { before: 'Who pays for the fuel if we cancel the charter?', asked: 'What if the owner cancels?', means: 'When may the owner withdraw the vessel?' },
  { before: 'How much rest must deck crew have?', asked: 'And how long may they work?', means: 'How many hours may deck crew work?' },
];

export const examples: Record<string, { quick: string[]; research: string[] }> = {
  halden: { quick: written.filter((w) => !followUps.some((f) => f.means === w.question)).map((w) => w.question), research: plans.map((p) => p.question) },
  brygga: { quick: ['How strong can the wind be for a crane lift?', 'What is the daily dock price in winter?', 'Can a passenger get a refund if fog cancels the crossing?'], research: ['Who may enter the yard, and what if there is an accident?'] },
};
