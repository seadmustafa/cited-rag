import { examples } from '../data/questions';

/** Questions to start with, for the invented organisations that every new installation has. A real one gets none. */
const known: Record<string, keyof typeof examples> = { 'Halden Ferries': 'halden', 'Brygga Boatyard': 'brygga' };
export const triesFor = (organisation?: string) => examples[known[organisation ?? '']];
