import { TOUR_ANCHORS } from '@/config/tourAnchors';
import { TourDefinition } from '../tourTypes';

export const adminBasicsTour: TourDefinition = {
    id: 'admin-basics',
    titleKey: 'tours.adminBasics.title',
    steps: [
        {
            id: 'welcome',
            titleKey: 'tours.adminBasics.steps.welcome.title',
            bodyKey: 'tours.adminBasics.steps.welcome.body',
            placement: 'auto',
        },
        {
            id: 'sidebar',
            anchor: TOUR_ANCHORS.sidebar,
            anchorMobile: TOUR_ANCHORS.tab('home'),
            titleKey: 'tours.adminBasics.steps.sidebar.title',
            bodyKey: 'tours.adminBasics.steps.sidebar.body',
            placement: 'right',
        },
        {
            id: 'search',
            anchor: TOUR_ANCHORS.search,
            when: (ctx) => ctx.isDesktop,
            titleKey: 'tours.adminBasics.steps.search.title',
            bodyKey: 'tours.adminBasics.steps.search.body',
            placement: 'right',
        },
        {
            id: 'switcher',
            anchor: TOUR_ANCHORS.switcher,
            titleKey: 'tours.adminBasics.steps.switcher.title',
            bodyKey: 'tours.adminBasics.steps.switcher.body',
            placement: 'right',
        },
        {
            id: 'tournaments',
            anchor: TOUR_ANCHORS.nav('tournaments'),
            anchorMobile: (ctx) =>
                ctx.isSuperOrOrgAdmin ? TOUR_ANCHORS.tab('tournaments') : undefined,
            titleKey: 'tours.adminBasics.steps.tournaments.title',
            bodyKey: 'tours.adminBasics.steps.tournaments.body',
            placement: 'right',
        },
        {
            id: 'teams',
            anchor: TOUR_ANCHORS.nav('teams'),
            anchorMobile: (ctx) =>
                ctx.isSuperOrOrgAdmin
                    ? TOUR_ANCHORS.tab('squads')
                    : TOUR_ANCHORS.tab('teams'),
            titleKey: 'tours.adminBasics.steps.teams.title',
            bodyKey: 'tours.adminBasics.steps.teams.body',
            placement: 'right',
        },
        {
            id: 'matches',
            anchor: TOUR_ANCHORS.nav('matches'),
            anchorMobile: TOUR_ANCHORS.tab('matches'),
            titleKey: 'tours.adminBasics.steps.matches.title',
            bodyKey: 'tours.adminBasics.steps.matches.body',
            placement: 'right',
        },
        {
            id: 'theme',
            route: (ctx) => (ctx.isDesktop ? null : '/dashboard/you'),
            anchor: TOUR_ANCHORS.theme,
            anchorMobile: TOUR_ANCHORS.themeYou,
            titleKey: 'tours.adminBasics.steps.theme.title',
            bodyKey: 'tours.adminBasics.steps.theme.body',
            placement: 'right',
        },
        {
            id: 'user-card',
            route: (ctx) => (ctx.isDesktop ? null : '/dashboard/you'),
            anchor: TOUR_ANCHORS.userCard,
            anchorMobile: TOUR_ANCHORS.youTours,
            titleKey: 'tours.adminBasics.steps.userCard.title',
            bodyKey: 'tours.adminBasics.steps.userCard.body',
            placement: 'right',
        },
        {
            id: 'finish',
            titleKey: 'tours.adminBasics.steps.finish.title',
            bodyKey: 'tours.adminBasics.steps.finish.body',
            placement: 'auto',
        },
    ],
};
