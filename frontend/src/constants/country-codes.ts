import countries from '@/data/geo/countries.json';

/**
 * Concise display overrides for ISO 3166-1 alpha-2 country codes where
 * countries.json uses longer formal names (e.g. "Fiji Islands", "Hong Kong S.A.R.").
 */
export const COUNTRY_CODE_MAP: Record<string, string> = {
    'MY': 'Malaysia',
    'SG': 'Singapore',
    'ID': 'Indonesia',
    'TH': 'Thailand',
    'PH': 'Philippines',
    'VN': 'Vietnam',
    'BN': 'Brunei',
    'MM': 'Myanmar',
    'KH': 'Cambodia',
    'LA': 'Laos',
    'AU': 'Australia',
    'NZ': 'New Zealand',
    'JP': 'Japan',
    'KR': 'South Korea',
    'CN': 'China',
    'HK': 'Hong Kong',
    'TW': 'Taiwan',
    'IN': 'India',
    'LK': 'Sri Lanka',
    'PK': 'Pakistan',
    'GB': 'United Kingdom',
    'IE': 'Ireland',
    'FR': 'France',
    'DE': 'Germany',
    'IT': 'Italy',
    'ES': 'Spain',
    'PT': 'Portugal',
    'NL': 'Netherlands',
    'BE': 'Belgium',
    'US': 'United States',
    'CA': 'Canada',
    'ZA': 'South Africa',
    'FJ': 'Fiji',
    'WS': 'Samoa',
    'TO': 'Tonga',
};

const ALL_COUNTRY_NAMES: Record<string, string> = (() => {
    const map: Record<string, string> = {};
    for (const entry of countries) {
        const code = entry.isoCode.toUpperCase();
        map[code] = COUNTRY_CODE_MAP[code] || entry.name;
    }
    return { ...map, ...COUNTRY_CODE_MAP };
})();

export interface CountryOption {
    value: string;
    label: string;
    name: string;
}

/**
 * Sorted ISO 3166-1 alpha-2 country options for select inputs.
 * Label format: "Malaysia (MY)".
 */
export const COUNTRY_OPTIONS: CountryOption[] = Object.entries(ALL_COUNTRY_NAMES)
    .map(([code, name]) => ({
        value: code,
        name,
        label: `${name} (${code})`,
    }))
    .sort((a, b) => a.name.localeCompare(b.name));

/**
 * Get a human-readable country name from a country code.
 * Falls back to the code itself if not found.
 */
export const getCountryName = (code?: string | null): string => {
    if (!code) return '';
    const upper = code.trim().toUpperCase();
    return ALL_COUNTRY_NAMES[upper] || upper;
};

/**
 * Format country name with ISO alpha-2 code as plain text, e.g. "Malaysia (MY)".
 * Returns empty string if code is absent.
 */
export const formatCountryDisplay = (code?: string | null): string => {
    if (!code) return '';
    const upper = code.trim().toUpperCase();
    if (!upper) return '';
    const name = ALL_COUNTRY_NAMES[upper];
    return name ? `${name} (${upper})` : upper;
};
