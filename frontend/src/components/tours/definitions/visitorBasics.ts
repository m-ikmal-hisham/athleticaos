import { TOUR_ANCHORS } from '@/config/tourAnchors';
import { VisitorTourDefinition } from '../tourTypes';

/** Public visitor tour (story #233). Keys live in the lazily loaded 'visitorTour' namespace. */
export const visitorBasicsTour: VisitorTourDefinition = {
    id: 'visitor-basics',
    titleKey: 'tour.title',
    steps: [
        {
            id: 'view-switch',
            route: '/',
            anchor: TOUR_ANCHORS.publicViewSwitch,
            anchorMobile: TOUR_ANCHORS.publicViewSwitch,
            titleKey: 'steps.viewSwitch.title',
            bodyKey: 'steps.viewSwitch.body',
            placement: 'bottom',
        },
        {
            id: 'tournaments',
            anchor: TOUR_ANCHORS.publicNav('tournaments'),
            anchorMobile: TOUR_ANCHORS.publicTab('tournaments'),
            titleKey: 'steps.tournaments.title',
            bodyKey: 'steps.tournaments.body',
            placement: 'bottom',
        },
        {
            id: 'teams',
            anchor: TOUR_ANCHORS.publicNav('teams'),
            anchorMobile: TOUR_ANCHORS.publicTab('teams'),
            titleKey: 'steps.teams.title',
            bodyKey: 'steps.teams.body',
            placement: 'bottom',
        },
        {
            id: 'language',
            anchor: TOUR_ANCHORS.publicLanguage,
            anchorMobile: TOUR_ANCHORS.publicTab('more'),
            titleKey: 'steps.language.title',
            bodyKey: 'steps.language.body',
            bodyKeyMobile: 'steps.language.bodyMobile',
            placement: 'bottom',
        },
        {
            id: 'finish',
            titleKey: 'steps.finish.title',
            bodyKey: 'steps.finish.body',
            placement: 'auto',
        },
    ],
};
