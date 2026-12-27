import type { ReactNode } from 'react';
import { cn } from '@/lib/theme-utils';

export interface LogoPlateProps {
    children: ReactNode;
    className?: string;
    round?: boolean;
}

export function LogoPlate({ children, className, round = false }: LogoPlateProps) {
    return (
        <span
            className={cn(
                'logo-plate w-full h-full rounded-[inherit]',
                round && 'logo-plate-round',
                className
            )}
        >
            {children}
        </span>
    );
}
