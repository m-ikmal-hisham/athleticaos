import type { TFunction } from 'i18next';

/**
 * Formatting utilities for displaying enum values and other data types user-friendly.
 */

import type { TournamentLevel } from "@/types";

/**
 * Formats a competition type enum string into a user-friendly label.
 * Example: 'GROUP_KNOCKOUT' -> 'Group + Knockout'
 */
export const formatCompetitionType = (type: string | undefined | null, t?: TFunction): string => {
    if (!type) return '';
    // A missing key comes back without its namespace, so ask for an empty default instead of
    // comparing prefixes (that let "competitionType.TENS" through).
    if (t) {
        const translated = t(`common:competitionType.${type}`, { defaultValue: '' }) as string;
        if (translated) return translated;
    }
    switch (type) {
        case 'GROUP_KNOCKOUT':
            return 'Group + Knockout';
        case 'KNOCKOUT':
            return 'Knockout';
        case 'LEAGUE':
            return 'League';
        default:
            return type
                .replace(/_/g, ' ')
                .toLowerCase()
                .replace(/\b\w/g, c => c.toUpperCase());
    }
};

/**
 * Formats a tournament level enum string into Title Case.
 * Example: 'NATIONAL' -> 'National', 'STATE' -> 'State'
 */
export const formatTournamentLevel = (level: string | TournamentLevel | undefined | null, t?: TFunction): string => {
    if (!level) return '';
    const key = level.toString();
    if (t) {
        const translated = t(`common:level.${key}`, { defaultValue: '' }) as string;
        if (translated) return translated;
    }
    return key
        .replace(/_/g, ' ')
        .toLowerCase()
        .replace(/\b\w/g, c => c.toUpperCase());
};

/**
 * Formats an event type enum string into Sentence Case.
 * Example: 'YELLOW_CARD' -> 'Yellow Card'
 */
export const formatEventType = (type: string | undefined | null, t?: (key: string, opts?: Record<string, unknown>) => string): string => {
    if (!type) return '';
    if (t) {
        const translated = t(`common:eventType.${type}`, { defaultValue: '' });
        if (translated) return translated;
    }
    return type
        .replace(/_/g, ' ')
        .toLowerCase()
        .replace(/\b\w/g, c => c.toUpperCase());
};

/**
 * Formats a generic enum string into Title Case.
 */
export const formatEnum = (value: string | undefined | null): string => {
    if (!value) return '';
    return value
        .replace(/_/g, ' ')
        .toLowerCase()
        .replace(/\b\w/g, c => c.toUpperCase());
};

/**
 * Formats a gender enum string.
 * Example: 'MALE' -> 'Male', 'FEMALE' -> 'Female', 'MIXED' -> 'Mixed'
 */
export const formatGender = (gender: string | undefined | null): string => {
    if (!gender) return '';
    return gender.charAt(0).toUpperCase() + gender.slice(1).toLowerCase();
};

/**
 * Formats a tournament status enum string.
 * Example: 'ONGOING' -> 'Live', 'UPCOMING' -> 'Upcoming'
 */
export const formatTournamentStatus = (status: string | undefined | null): string => {
    if (!status) return '';
    if (status === 'ONGOING') return 'Live';
    return status.charAt(0).toUpperCase() + status.slice(1).toLowerCase();
};

/**
 * Formats an organisation type enum string.
 * Example: 'NATIONAL_ASSOCIATION' -> 'National Association'
 */
export const formatOrgType = (type: string | undefined | null): string => {
    if (!type) return '';
    return type
        .split('_')
        .map(word => word.charAt(0).toUpperCase() + word.slice(1).toLowerCase())
        .join(' ');
};

/**
 * Formats a team category enum string.
 * Example: 'CLUB' -> 'Club'
 */
export const formatTeamCategory = (category: string | undefined | null): string => {
    if (!category) return '';
    return category
        .replace(/_/g, ' ')
        .toLowerCase()
        .replace(/\b\w/g, c => c.toUpperCase());
};

/**
 * Formats a team type enum string using common:teamType.* when t is provided.
 * Example: 'INVITATIONAL' -> 'Invitational' / 'Jemputan'
 */
export const formatTeamType = (teamType: string | undefined | null, t?: TFunction): string => {
    if (!teamType) return '';
    const key = teamType.toString().toUpperCase();
    if (t) {
        const translated = t(`common:teamType.${key}`, { defaultValue: '' }) as string;
        if (translated) return translated;
    }
    return key
        .replace(/_/g, ' ')
        .toLowerCase()
        .replace(/\b\w/g, c => c.toUpperCase());
};

/**
 * Formats an age group string.
 * Example: 'UNDER_18' -> 'Under 18', 'OPEN' -> 'Open'
 */
export const formatAgeGroup = (ageGroup: string | undefined | null): string => {
    if (!ageGroup) return '';
    if (ageGroup === 'OPEN') return 'Open';
    return ageGroup
        .replace(/_/g, ' ')
        .toLowerCase()
        .replace(/\b\w/g, c => c.toUpperCase());
};

/**
 * Formats a match status enum string.
 * Example: 'ONGOING' -> 'Live', 'SCHEDULED' -> 'Scheduled'
 */
export const formatMatchStatus = (status: string | undefined | null): string => {
    if (!status) return '';
    if (status === 'ONGOING' || status === 'LIVE') return 'Live';
    return status
        .replace(/_/g, ' ')
        .toLowerCase()
        .replace(/\b\w/g, c => c.toUpperCase());
};

/**
 * Generates a short name for a team (3 to 5 characters max).
 * Placeholder text (e.g. "Winner Pool A", "3rd Pool C", "TBD") is returned
 * un-abbreviated since abbreviating it to 3 chars makes it unreadable.
 */
export const formatTeamShortName = (shortName?: string | null, fullName?: string | null): string => {
    if (shortName && shortName.trim().length > 0) {
        return shortName.trim();
    }
    if (!fullName || fullName.trim().length === 0) {
        return 'TBD';
    }

    // Detect bracket placeholder text — return it in full, not abbreviated
    const lower = fullName.toLowerCase().trim();
    const isPlaceholder =
        lower === 'tbd' ||
        lower.includes('pool') ||
        lower.startsWith('winner') ||
        lower.startsWith('loser') ||
        lower.startsWith('runner-up') ||
        lower.startsWith('runner up') ||
        /^(1st|2nd|3rd|4th|5th|6th|7th|8th)\b/.test(lower);

    if (isPlaceholder) {
        return fullName.trim();
    }
    
    let clean = fullName.replace(/\b(Rugby|Club|FC|RC|Team|Men's|Women's|boys|girls|open)\b/gi, '').trim();
    if (clean.length === 0) clean = fullName;

    // Use common 3-letter abbreviation pattern if no short name is defined
    return clean.slice(0, 3).toUpperCase();
};

export const ordinal = (n: number): string => {
    if (n % 100 >= 11 && n % 100 <= 13) return `${n}th`;
    switch (n % 10) {
        case 1: return `${n}st`;
        case 2: return `${n}nd`;
        case 3: return `${n}rd`;
        default: return `${n}th`;
    }
};

/**
 * Formats a stored pool position placeholder (e.g. "Group A1", "Pool B2")
 * into human-readable display form ("Group A 1st", "Pool B 2nd").
 * Preserves stored values and passes through other placeholders unchanged.
 */
export const formatPoolPositionPlaceholder = (label?: string | null): string => {
    if (!label) return '';
    const trimmed = label.trim();
    if (!trimmed) return '';

    // If it's already ordinal formatted like "Group A 1st" or "1st Group A", keep it
    if (/\b\d+(?:st|nd|rd|th)\b/i.test(trimmed)) {
        return trimmed;
    }

    // Do not format "Seed 1", "Match 1", "Court 1", "Pitch 1", etc.
    if (/^(seed|match|court|pitch|table|m)\s*\d+$/i.test(trimmed)) {
        return trimmed;
    }

    // Do not format winner/loser feeders like "Win 1", "Lose 2", "Winner 3"
    if (/^(win|winner|lose|loser)\b/i.test(trimmed)) {
        return trimmed;
    }

    // Match "<pool><n>" or "<pool> <n>"
    const match = trimmed.match(/^(.*?)\s*(\d+)$/);
    if (match) {
        const pool = match[1].trim();
        const pos = parseInt(match[2], 10);
        if (pool && pos > 0 && pos <= 32) {
            return `${pool} ${ordinal(pos)}`;
        }
    }

    return trimmed;
};

/**
 * Formats a date per STYLE_GUIDE §7: 'Sat, 4 Oct 2026' (EEE, d MMM yyyy)
 * using locale 'en-MY' or 'ms-MY' and timezone 'Asia/Kuala_Lumpur'.
 */
export const formatDisplayDate = (date: string | Date | undefined | null, lang?: string): string => {
    if (!date) return '—';
    const d = typeof date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(date)
        ? new Date(`${date}T00:00:00+08:00`)
        : new Date(date);
    if (isNaN(d.getTime())) return '—';

    const locale = (lang && lang.toLowerCase().startsWith('ms')) ? 'ms-MY' : 'en-MY';

    return new Intl.DateTimeFormat(locale, {
        timeZone: 'Asia/Kuala_Lumpur',
        weekday: 'short',
        day: 'numeric',
        month: 'short',
        year: 'numeric',
    }).format(d);
};

/**
 * Formats a kick-off / match time in Malaysia time (Asia/Kuala_Lumpur).
 * Handles ISO strings ('2026-10-26T15:30:00Z'), Date objects, or time strings ('15:30:00', '15:30').
 * Output example: '3:30 PM' (or '3:30 ptg' in ms).
 */
export const formatKickOff = (timeOrDate: string | Date | undefined | null, lang?: string): string => {
    if (!timeOrDate) return '';
    const locale = (lang && lang.toLowerCase().startsWith('ms')) ? 'ms-MY' : 'en-MY';

    if (typeof timeOrDate === 'string') {
        const trimmed = timeOrDate.trim();
        // If it's already HH:mm or HH:mm:ss without date
        if (/^\d{1,2}:\d{2}(?::\d{2})?$/.test(trimmed)) {
            // matchTime is already Malaysia wall-clock time: format it as UTC so the viewer's zone never shifts it
            const [hours, minutes] = trimmed.split(':').map(Number);
            const d = new Date(Date.UTC(1970, 0, 1, hours, minutes));
            return new Intl.DateTimeFormat(locale, {
                timeZone: 'UTC',
                hour: 'numeric',
                minute: '2-digit',
                hour12: true,
            }).format(d);
        }
    }

    const d = typeof timeOrDate === 'string' ? new Date(timeOrDate) : timeOrDate;
    if (isNaN(d.getTime())) {
        return typeof timeOrDate === 'string' ? timeOrDate : '';
    }

    return new Intl.DateTimeFormat(locale, {
        timeZone: 'Asia/Kuala_Lumpur',
        hour: 'numeric',
        minute: '2-digit',
        hour12: true,
    }).format(d);
};


