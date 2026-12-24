export interface MatchMomentEventFields {
    eventType: string;
    playerInName?: string | null;
    secondYellow?: boolean;
    notes?: string;
}

const SUBSTITUTION_IN_SEPARATOR = ' | IN: ';
const AUTOMATIC_RED_CARD_MARKER = 'Automatic red card';

/**
 * Resolves the incoming player name for a substitution event.
 * Prefers the structured playerInName field and falls back to the legacy
 * "OUT: A | IN: B" notes format used by the admin tab and older backends.
 */
export function resolveSubstitutionInName(event: MatchMomentEventFields): string {
    if (event.eventType !== 'SUBSTITUTION') {
        return '';
    }
    const structured = event.playerInName?.trim();
    if (structured) {
        return structured;
    }
    if (event.notes) {
        const idx = event.notes.indexOf(SUBSTITUTION_IN_SEPARATOR);
        if (idx >= 0) {
            return event.notes.slice(idx + SUBSTITUTION_IN_SEPARATOR.length).trim();
        }
    }
    return '';
}

/**
 * Determines whether a RED_CARD event was issued automatically for a second yellow card.
 * Prefers the structured secondYellow boolean and falls back to notes for the admin tab
 * and older backends.
 */
export function isSecondYellowRedCard(event: MatchMomentEventFields): boolean {
    if (event.eventType !== 'RED_CARD') {
        return false;
    }
    if (typeof event.secondYellow === 'boolean') {
        return event.secondYellow;
    }
    return Boolean(event.notes?.includes(AUTOMATIC_RED_CARD_MARKER));
}
