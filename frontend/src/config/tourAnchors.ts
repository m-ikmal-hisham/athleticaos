export const TOUR_ANCHORS = {
    sidebar: 'sidebar',
    search: 'sidebar-search',
    switcher: 'tournament-switcher',
    collapse: 'sidebar-collapse',
    theme: 'theme-toggle',
    themeYou: 'theme-toggle-you',
    userCard: 'user-card',
    youTours: 'you-tours',
    nav: (key: string) => `nav-${key}`,
    tab: (key: string) => `tab-${key}`,
    tournamentTab: (id: string) => `tournament-tab-${id}`,
    createTournament: 'create-tournament',
} as const;
