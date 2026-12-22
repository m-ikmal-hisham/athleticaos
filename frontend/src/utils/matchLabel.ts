export type MatchLabelTranslateFn = (key: string, options?: Record<string, unknown>) => string;

export interface MatchLabelInput {
    stage?: string | { name?: string | null; stageType?: string | null } | null;
    stageType?: string | null;
    phase?: string | null;
    round?: string | null;
    matchNumber?: number | null;
    fixtureRef?: string | null;
    code?: string | null;
    matchCode?: string | null;
}

export interface FormatMatchLabelOptions {
    t?: MatchLabelTranslateFn;
    includeStage?: boolean;
}

const TIER_MAP: ReadonlyArray<{ pattern: RegExp; type: string; label: string }> = [
    { pattern: /\bwooden[\s_-]+spoon\b/i, type: 'WOODEN_SPOON', label: 'W. SPOON' },
    { pattern: /\bwooden[\s_-]+fork\b/i, type: 'WOODEN_FORK', label: 'W. FORK' },
    { pattern: /\bcup\b/i, type: 'CUP', label: 'CUP' },
    { pattern: /\bplate\b/i, type: 'PLATE', label: 'PLATE' },
    { pattern: /\bbowl\b/i, type: 'BOWL', label: 'BOWL' },
    { pattern: /\bshield\b/i, type: 'SHIELD', label: 'SHIELD' },
    { pattern: /\bspoon\b/i, type: 'SPOON', label: 'SPOON' },
    { pattern: /\bfork\b/i, type: 'FORK', label: 'FORK' },
    { pattern: /\bsaucer\b/i, type: 'SAUCER', label: 'SAUCER' },
    { pattern: /\bchopstick\b/i, type: 'CHOPSTICK', label: 'CHOPSTICK' },
    { pattern: /\bclassification\b/i, type: 'CLASSIFICATION', label: 'CLASS' },
];

function stripParentheticals(value: string): string {
    return value.replace(/\([^)]*\)/g, ' ').replace(/\s+/g, ' ').trim();
}

function detectTier(name: string, stageTypeUpper: string): string {
    for (const entry of TIER_MAP) {
        if (entry.pattern.test(name)) return entry.label;
    }
    for (const entry of TIER_MAP) {
        if (stageTypeUpper === entry.type) return entry.label;
    }
    return '';
}

function detectRound(name: string, stageTypeUpper: string): string {
    const lower = name.toLowerCase();

    const roundOfMatch = lower.match(/\bround\s+of\s+(64|32|16)\b/);
    if (roundOfMatch) return `R${roundOfMatch[1]}`;
    if (stageTypeUpper === 'ROUND_OF_16') return 'R16';

    if (/\bquarter[\s-]*finals?\b|\bqf\b/i.test(lower) || stageTypeUpper === 'QUARTER_FINAL') {
        return 'QF';
    }
    if (/\bsemi[\s-]*finals?\b|\bsf\b/i.test(lower) || stageTypeUpper === 'SEMI_FINAL') {
        return 'SF';
    }
    if (/\b(3rd|third)[\s/-]*(4th)?\s*(place)?\b|\bbronze\b/i.test(lower) || stageTypeUpper === 'THIRD_PLACE') {
        return '3RD PO';
    }
    const ordinalPlayoff = lower.match(/\b(\d+(?:st|nd|rd|th))\s+place\b/);
    if (ordinalPlayoff) {
        return `${ordinalPlayoff[1].toUpperCase()} PO`;
    }
    if (/\bplay[\s-]*offs?\b/i.test(lower)) {
        return 'PO';
    }
    if (/\bfinals?\b/i.test(lower) || stageTypeUpper === 'FINAL') {
        return 'F';
    }
    return '';
}

/**
 * Derives a compact uppercase stage label from stage name, stageType, phase, and round.
 * Examples: "Cup Semi Final" -> "CUP SF", "Plate Final (5th Place)" -> "PLATE F", "Pool A" -> "POOL A".
 */
export function formatStageShortName(input: MatchLabelInput): string {
    const stageObj = typeof input.stage === 'object' && input.stage !== null ? input.stage : null;
    const rawStageName = (typeof input.stage === 'string' ? input.stage : stageObj?.name) || input.phase || '';
    const rawRound = input.round || '';
    const combinedRaw = rawStageName && rawRound && !rawStageName.toLowerCase().includes(rawRound.toLowerCase())
        ? `${rawStageName} ${rawRound}`
        : (rawStageName || rawRound);

    const cleanName = stripParentheticals(combinedRaw.replace(/_/g, ' '));
    const stageTypeUpper = (stageObj?.stageType || input.stageType || '').trim().toUpperCase();

    if (!cleanName && !stageTypeUpper) return '';

    // Pool / Group stages
    if (/^(pool|group)\b/i.test(cleanName)) {
        if (/^(pool|group)\s+stage$/i.test(cleanName)) {
            return cleanName.split(/\s+/)[0].toUpperCase();
        }
        return cleanName.toUpperCase();
    }
    if (stageTypeUpper === 'POOL') {
        return cleanName ? cleanName.toUpperCase().slice(0, 14).trim() : 'POOL';
    }

    // Round robin
    if (/\bround[\s-]*robin\b/i.test(cleanName) || stageTypeUpper === 'ROUND_ROBIN') {
        return 'RR';
    }

    const round = detectRound(cleanName, stageTypeUpper);
    const tier = detectTier(cleanName, stageTypeUpper);

    // Ordinal placement playoffs (e.g. "3rd Place Playoff", "7th Place Playoff") are self-descriptive
    if (/^\d+(?:ST|ND|RD|TH) PO$/.test(round)) {
        return round;
    }

    if (tier && round) {
        return `${tier} ${round}`;
    }
    if (round) {
        return round;
    }
    if (tier) {
        return tier;
    }

    return cleanName.toUpperCase().slice(0, 14).trim();
}

function resolveFixtureRef(input: MatchLabelInput): string | null {
    const ref = input.fixtureRef?.trim();
    return ref && ref.length > 0 ? ref : null;
}

function resolveMatchNumber(input: MatchLabelInput): number | null {
    if (typeof input.matchNumber === 'number' && Number.isFinite(input.matchNumber) && input.matchNumber > 0) {
        return Math.trunc(input.matchNumber);
    }
    const rawCode = input.code ?? input.matchCode;
    if (rawCode) {
        const trailing = rawCode.trim().match(/-M(\d+)$/i);
        if (trailing) {
            const parsed = Number.parseInt(trailing[1], 10);
            if (Number.isFinite(parsed) && parsed > 0) return parsed;
        }
    }
    return null;
}

export interface MatchLabelParts {
    ref: string | null;
    stage: string | null;
}

/**
 * Splits a match label into its fixture reference (or match number) and short stage name,
 * without a dot separator. Never returns the raw matchCode/code.
 */
export function getMatchLabelParts(
    input: MatchLabelInput,
    options: FormatMatchLabelOptions = {}
): MatchLabelParts {
    const { t, includeStage = true } = options;
    const stageShort = includeStage ? formatStageShortName(input) : '';
    const ref = resolveFixtureRef(input);

    if (ref) {
        return { ref, stage: stageShort || null };
    }

    const num = resolveMatchNumber(input);
    if (num !== null) {
        const numLabel = stageShort
            ? `M${num}`
            : t
                ? t('match:hero.match', { number: num, defaultValue: `Match ${num}` })
                : `M${num}`;
        return { ref: numLabel, stage: stageShort || null };
    }

    return { ref: null, stage: stageShort || null };
}

/**
 * Formats a short, human-readable match label for UI display.
 * Never returns the raw matchCode/code.
 *
 * Examples:
 * - Stage + number: "CUP SF · M1", "PLATE F · M12", "POOL A · M3"
 * - Stage only: "CUP SF"
 * - Number only: "Match 1" / "Perlawanan 1" (with t), or "M1" (without t)
 * - Fallback: "Match" / "Perlawanan"
 */
export function formatMatchLabel(
    input: MatchLabelInput,
    options: FormatMatchLabelOptions = {}
): string {
    const { t, includeStage = true } = options;
    const stageShort = includeStage ? formatStageShortName(input) : '';
    const ref = resolveFixtureRef(input);

    if (ref) {
        return stageShort ? `${stageShort} · ${ref}` : ref;
    }

    const num = resolveMatchNumber(input);

    if (stageShort && num !== null) {
        return `${stageShort} · M${num}`;
    }
    if (stageShort) {
        return stageShort;
    }
    if (num !== null) {
        if (t) {
            return t('match:hero.match', { number: num, defaultValue: `Match ${num}` });
        }
        return `M${num}`;
    }
    if (t) {
        return t('match:card.match', { defaultValue: 'Match' });
    }
    return 'Match';
}
