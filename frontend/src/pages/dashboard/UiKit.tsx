import { useState } from 'react';
import { CalendarBlank, Trophy, UsersThree } from '@phosphor-icons/react';
import { PageHeader } from '@/components/PageHeader';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/Card';
import { Button } from '@/components/Button';
import { StepItem, Stepper, StepperFooter } from '@/components/common/Stepper';
import { AdminNavBadge } from '@/components/admin/AdminSidebar';

const DEMO_STEPS: StepItem[] = [
    { id: 'start', label: 'Start', description: 'Tournament basics' },
    { id: 'teams', label: 'Teams', description: 'Register squads' },
    { id: 'fixtures', label: 'Fixtures', description: 'Schedule rounds' },
    { id: 'finish', label: 'Finish', description: 'Review & publish' },
];

export default function UiKit() {
    const [horizontalStep, setHorizontalStep] = useState(1);
    const [verticalStep, setVerticalStep] = useState(2);

    const horizontalFinished = horizontalStep >= DEMO_STEPS.length;
    const verticalFinished = verticalStep >= DEMO_STEPS.length;

    return (
        <div className="space-y-8">
            <PageHeader
                title="UI Kit"
                description="Non-production preview of shared admin shell components."
            />

            {/* Horizontal Stepper */}
            <Card>
                <CardHeader className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2">
                    <div>
                        <CardTitle>Stepper — Horizontal</CardTitle>
                        <CardDescription>
                            Interactive 4-step progress bar. Click any completed step to jump back.
                        </CardDescription>
                    </div>
                    {horizontalFinished && (
                        <Button
                            type="button"
                            variant="secondary"
                            size="sm"
                            onClick={() => setHorizontalStep(0)}
                        >
                            Reset
                        </Button>
                    )}
                </CardHeader>
                <CardContent className="space-y-6">
                    <Stepper
                        steps={DEMO_STEPS}
                        currentIndex={horizontalStep}
                        orientation="horizontal"
                        onStepClick={(idx) => setHorizontalStep(idx)}
                        footer={
                            <StepperFooter
                                onBack={() => setHorizontalStep((prev) => Math.max(0, prev - 1))}
                                onNext={() =>
                                    setHorizontalStep((prev) =>
                                        Math.min(DEMO_STEPS.length, prev + 1)
                                    )
                                }
                                canGoBack={horizontalStep > 0}
                                canGoNext={!horizontalFinished}
                                isLastStep={horizontalStep === DEMO_STEPS.length - 1}
                            />
                        }
                    />
                </CardContent>
            </Card>

            {/* Vertical Stepper */}
            <Card>
                <CardHeader className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2">
                    <div>
                        <CardTitle>Stepper — Vertical</CardTitle>
                        <CardDescription>
                            Vertical layout (also used automatically below sm when orientation is auto).
                        </CardDescription>
                    </div>
                    {verticalFinished && (
                        <Button
                            type="button"
                            variant="secondary"
                            size="sm"
                            onClick={() => setVerticalStep(0)}
                        >
                            Reset
                        </Button>
                    )}
                </CardHeader>
                <CardContent>
                    <Stepper
                        steps={DEMO_STEPS}
                        currentIndex={verticalStep}
                        orientation="vertical"
                        onStepClick={(idx) => setVerticalStep(idx)}
                        footer={
                            <StepperFooter
                                onBack={() => setVerticalStep((prev) => Math.max(0, prev - 1))}
                                onNext={() =>
                                    setVerticalStep((prev) =>
                                        Math.min(DEMO_STEPS.length, prev + 1)
                                    )
                                }
                                canGoBack={verticalStep > 0}
                                canGoNext={!verticalFinished}
                                isLastStep={verticalStep === DEMO_STEPS.length - 1}
                            />
                        }
                    />
                </CardContent>
            </Card>

            {/* Completed State */}
            <Card>
                <CardHeader>
                    <CardTitle>Stepper — Completed state</CardTitle>
                    <CardDescription>
                        All steps completed with drawn checkmarks and solid connectors.
                    </CardDescription>
                </CardHeader>
                <CardContent>
                    <Stepper
                        steps={DEMO_STEPS}
                        currentIndex={DEMO_STEPS.length}
                        orientation="auto"
                    />
                </CardContent>
            </Card>

            {/* Sidebar Badge Examples */}
            <Card>
                <CardHeader>
                    <CardTitle>Sidebar badges</CardTitle>
                    <CardDescription>
                        Count pills and live crimson indicator in expanded and collapsed rail states.
                    </CardDescription>
                </CardHeader>
                <CardContent>
                    <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                        {/* Expanded preview */}
                        <div className="space-y-2">
                            <h4 className="text-xs font-semibold uppercase tracking-wider text-content-tertiary">
                                Expanded sidebar
                            </h4>
                            <div className="admin-sidebar-glass rounded-2xl p-3 space-y-1 max-w-[240px]">
                                <div className="admin-nav-active flex items-center gap-3 rounded-xl px-3 py-2 text-sm font-semibold">
                                    <CalendarBlank className="w-5 h-5 shrink-0" weight="fill" aria-hidden="true" />
                                    <span className="truncate">Matches</span>
                                    <AdminNavBadge badge="live" isCollapsed={false} />
                                </div>
                                <div className="flex items-center gap-3 rounded-xl px-3 py-2 text-sm font-medium text-content-secondary">
                                    <Trophy className="w-5 h-5 shrink-0" aria-hidden="true" />
                                    <span className="truncate">Tournaments</span>
                                    <AdminNavBadge badge={3} isCollapsed={false} />
                                </div>
                                <div className="flex items-center gap-3 rounded-xl px-3 py-2 text-sm font-medium text-content-secondary">
                                    <UsersThree className="w-5 h-5 shrink-0" aria-hidden="true" />
                                    <span className="truncate">Teams</span>
                                    <AdminNavBadge badge={12} isCollapsed={false} />
                                </div>
                            </div>
                        </div>

                        {/* Rail preview */}
                        <div className="space-y-2">
                            <h4 className="text-xs font-semibold uppercase tracking-wider text-content-tertiary">
                                Collapsed rail
                            </h4>
                            <div className="admin-sidebar-glass rounded-2xl p-2 space-y-1 w-20 flex flex-col items-center">
                                <div className="admin-nav-active w-full flex items-center justify-center rounded-xl py-2.5 px-2">
                                    <span className="relative">
                                        <CalendarBlank className="w-5 h-5" weight="fill" aria-hidden="true" />
                                        <AdminNavBadge badge="live" isCollapsed={true} />
                                    </span>
                                </div>
                                <div className="w-full flex items-center justify-center rounded-xl py-2.5 px-2 text-content-secondary">
                                    <span className="relative">
                                        <Trophy className="w-5 h-5" aria-hidden="true" />
                                        <AdminNavBadge badge={3} isCollapsed={true} />
                                    </span>
                                </div>
                                <div className="w-full flex items-center justify-center rounded-xl py-2.5 px-2 text-content-secondary">
                                    <span className="relative">
                                        <UsersThree className="w-5 h-5" aria-hidden="true" />
                                        <AdminNavBadge badge={12} isCollapsed={true} />
                                    </span>
                                </div>
                            </div>
                        </div>
                    </div>
                </CardContent>
            </Card>
        </div>
    );
}
