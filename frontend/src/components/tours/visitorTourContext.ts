import { createContext, useContext } from 'react';

export interface VisitorTourContextValue {
    /** publicTour is on and the user is not signed in */
    canTakeTour: boolean;
    startVisitorTour: () => void;
}

const noop = () => {};

export const VisitorTourContext = createContext<VisitorTourContextValue>({
    canTakeTour: false,
    startVisitorTour: noop,
});

/** Safe outside the provider: returns canTakeTour false. */
export function useVisitorTour(): VisitorTourContextValue {
    return useContext(VisitorTourContext);
}
