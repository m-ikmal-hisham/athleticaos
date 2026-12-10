import { TourDefinition, TourId } from '../tourTypes';
import { adminBasicsTour } from './adminBasics';
import { runTournamentTour } from './runTournament';

export const GUIDED_TOURS: TourDefinition[] = [
    adminBasicsTour,
    runTournamentTour,
];

export function getTourById(id: TourId): TourDefinition | undefined {
    return GUIDED_TOURS.find((tour) => tour.id === id);
}
