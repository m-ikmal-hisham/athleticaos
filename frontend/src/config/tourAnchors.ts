export const TOUR_ANCHORS = {
    sidebar: 'sidebar',
    search: 'sidebar-search',
    switcher: 'tournament-switcher',
    collapse: 'sidebar-collapse',
    theme: 'theme-toggle',
    userCard: 'user-card',
    nav: (key: string) => `nav-${key}`,
    tab: (key: string) => `tab-${key}`,
    createTournament: 'create-tournament',
} as const;
