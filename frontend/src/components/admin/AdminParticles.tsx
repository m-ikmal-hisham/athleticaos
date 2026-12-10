import { useEffect, useRef, useState } from 'react';
import { clsx } from 'clsx';

export interface AdminParticlesProps {
    /** Pause animation loop while keeping the last rendered frame visible. */
    paused?: boolean;
    /** False when the layer is being switched off entirely (triggers fade-out). */
    active?: boolean;
}

interface Particle {
    x: number;
    y: number;
    vx: number;
    vy: number;
    baseVx: number;
    baseVy: number;
    radius: number;
    alphaScale: number;
    variant: 0 | 1;
}

interface ParticlePalette {
    dotPrimary: string;
    dotSecondary: string;
    line: string;
    dotAlpha: number;
    lineAlpha: number;
}

const MAX_DPR = 1.5;
const FRAME_INTERVAL_MS = 1000 / 30;
const MAX_DT_SECONDS = 0.05;
const MIN_PARTICLES = 40;
const MAX_PARTICLES = 80;
const AREA_PER_PARTICLE = 22000;
const LINK_DISTANCE = 130;
const LINK_DISTANCE_SQ = LINK_DISTANCE * LINK_DISTANCE;
const POINTER_RADIUS = 170;
const POINTER_RADIUS_SQ = POINTER_RADIUS * POINTER_RADIUS;
const EDGE_MARGIN = 12;
const RESIZE_DEBOUNCE_MS = 150;

function parseRgbTriplet(raw: string): string | null {
    const match = raw.match(/(\d+(?:\.\d+)?)\D+(\d+(?:\.\d+)?)\D+(\d+(?:\.\d+)?)/);
    if (!match) return null;
    return `${match[1]} ${match[2]} ${match[3]}`;
}

function readParticlePalette(): ParticlePalette | null {
    if (typeof document === 'undefined') return null;

    const root = document.documentElement;
    const isDark =
        root.getAttribute('data-theme') === 'dark' || root.classList.contains('dark');
    const style = getComputedStyle(root);

    if (isDark) {
        const dotPrimary = parseRgbTriplet(style.getPropertyValue('--brand-text'));
        if (!dotPrimary) return null;
        const dotSecondary =
            parseRgbTriplet(style.getPropertyValue('--content-primary')) ?? dotPrimary;
        return {
            dotPrimary,
            dotSecondary,
            line: dotPrimary,
            dotAlpha: 0.45,
            lineAlpha: 0.18,
        };
    }

    const dotPrimary = parseRgbTriplet(style.getPropertyValue('--brand'));
    if (!dotPrimary) return null;
    const dotSecondary =
        parseRgbTriplet(style.getPropertyValue('--brand-hover')) ?? dotPrimary;
    return {
        dotPrimary,
        dotSecondary,
        line: dotPrimary,
        dotAlpha: 0.36,
        lineAlpha: 0.135,
    };
}

function createParticle(width: number, height: number): Particle {
    const angle = Math.random() * Math.PI * 2;
    const speed = 7 + Math.random() * 9;
    const baseVx = Math.cos(angle) * speed;
    const baseVy = Math.sin(angle) * speed;
    return {
        x: Math.random() * width,
        y: Math.random() * height,
        vx: baseVx,
        vy: baseVy,
        baseVx,
        baseVy,
        radius: 1.8 + Math.random() * 1.65,
        alphaScale: 0.65 + Math.random() * 0.35,
        variant: Math.random() < 0.7 ? 0 : 1,
    };
}

function getTargetParticleCount(width: number, height: number): number {
    return Math.max(
        MIN_PARTICLES,
        Math.min(MAX_PARTICLES, Math.round((width * height) / AREA_PER_PARTICLE))
    );
}

export default function AdminParticles({
    paused = false,
    active = true,
}: AdminParticlesProps) {
    const canvasRef = useRef<HTMLCanvasElement>(null);
    const pausedRef = useRef(paused || !active);
    const syncRef = useRef<(() => void) | null>(null);
    const [ready, setReady] = useState(false);

    pausedRef.current = paused || !active;

    useEffect(() => {
        syncRef.current?.();
    }, [paused, active]);

    useEffect(() => {
        const canvas = canvasRef.current;
        if (!canvas || typeof window === 'undefined') return;

        const ctx = canvas.getContext('2d', { alpha: true });
        if (!ctx) return;

        let disposed = false;
        let rafId: number | null = null;
        let resizeTimer: ReturnType<typeof setTimeout> | null = null;
        let isIntersecting = true;
        let lastFrameTime = 0;
        let width = 0;
        let height = 0;
        let palette = readParticlePalette();
        const particles: Particle[] = [];

        const pointer = { x: 0, y: 0, active: false };

        const syncParticleCount = () => {
            if (width <= 0 || height <= 0) return;
            const target = getTargetParticleCount(width, height);
            while (particles.length < target) {
                particles.push(createParticle(width, height));
            }
            if (particles.length > target) {
                particles.length = target;
            }
            for (let i = 0; i < particles.length; i++) {
                const p = particles[i];
                if (p.x > width + EDGE_MARGIN) p.x = width;
                if (p.y > height + EDGE_MARGIN) p.y = height;
            }
        };

        const draw = () => {
            if (width <= 0 || height <= 0) return;
            ctx.clearRect(0, 0, width, height);
            if (!palette) return;

            const count = particles.length;

            // Faint connecting lines between nearby particles
            ctx.lineWidth = 1;
            for (let i = 0; i < count; i++) {
                const a = particles[i];
                for (let j = i + 1; j < count; j++) {
                    const b = particles[j];
                    const dx = a.x - b.x;
                    const dy = a.y - b.y;
                    const distSq = dx * dx + dy * dy;
                    if (distSq < LINK_DISTANCE_SQ) {
                        const alpha =
                            palette.lineAlpha * (1 - Math.sqrt(distSq) / LINK_DISTANCE);
                        if (alpha > 0.004) {
                            ctx.strokeStyle = `rgb(${palette.line} / ${alpha.toFixed(3)})`;
                            ctx.beginPath();
                            ctx.moveTo(a.x, a.y);
                            ctx.lineTo(b.x, b.y);
                            ctx.stroke();
                        }
                    }
                }
            }

            // Soft drifting dots
            for (let i = 0; i < count; i++) {
                const p = particles[i];
                const rgb = p.variant === 0 ? palette.dotPrimary : palette.dotSecondary;
                const alpha = (palette.dotAlpha * p.alphaScale).toFixed(3);
                ctx.fillStyle = `rgb(${rgb} / ${alpha})`;
                ctx.beginPath();
                ctx.arc(p.x, p.y, p.radius, 0, Math.PI * 2);
                ctx.fill();
            }
        };

        const step = (dt: number) => {
            const relax = Math.min(1, dt * 1.8);
            const minX = -EDGE_MARGIN;
            const maxX = width + EDGE_MARGIN;
            const minY = -EDGE_MARGIN;
            const maxY = height + EDGE_MARGIN;

            for (let i = 0; i < particles.length; i++) {
                const p = particles[i];

                if (pointer.active) {
                    const dx = pointer.x - p.x;
                    const dy = pointer.y - p.y;
                    const distSq = dx * dx + dy * dy;
                    if (distSq < POINTER_RADIUS_SQ && distSq > 4) {
                        const dist = Math.sqrt(distSq);
                        const pull = (1 - dist / POINTER_RADIUS) * 14 * dt;
                        p.vx += (dx / dist) * pull;
                        p.vy += (dy / dist) * pull;
                    }
                }

                p.vx += (p.baseVx - p.vx) * relax;
                p.vy += (p.baseVy - p.vy) * relax;

                p.x += p.vx * dt;
                p.y += p.vy * dt;

                if (p.x < minX) p.x = maxX;
                else if (p.x > maxX) p.x = minX;

                if (p.y < minY) p.y = maxY;
                else if (p.y > maxY) p.y = minY;
            }
        };

        const applySize = () => {
            const rect = canvas.getBoundingClientRect();
            const nextWidth = Math.round(rect.width || window.innerWidth);
            const nextHeight = Math.round(rect.height || window.innerHeight);
            if (nextWidth <= 0 || nextHeight <= 0) return;

            const dpr = Math.min(window.devicePixelRatio || 1, MAX_DPR);
            width = nextWidth;
            height = nextHeight;

            canvas.width = Math.round(width * dpr);
            canvas.height = Math.round(height * dpr);
            ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

            syncParticleCount();
            draw();
        };

        const tick = (now: number) => {
            if (disposed || pausedRef.current || document.hidden || !isIntersecting) {
                rafId = null;
                return;
            }

            if (lastFrameTime === 0) {
                lastFrameTime = now;
            } else {
                const elapsed = now - lastFrameTime;
                if (elapsed >= FRAME_INTERVAL_MS) {
                    lastFrameTime = now;
                    const dt = Math.min(elapsed / 1000, MAX_DT_SECONDS);
                    step(dt);
                    draw();
                }
            }

            rafId = window.requestAnimationFrame(tick);
        };

        const syncRunning = () => {
            const shouldRun =
                !disposed && !pausedRef.current && !document.hidden && isIntersecting;
            if (shouldRun && rafId === null) {
                lastFrameTime = 0;
                rafId = window.requestAnimationFrame(tick);
            } else if (!shouldRun && rafId !== null) {
                window.cancelAnimationFrame(rafId);
                rafId = null;
            }
        };

        syncRef.current = syncRunning;

        applySize();
        setReady(true);
        syncRunning();

        // Visibility pause
        const onVisibilityChange = () => {
            if (document.hidden) {
                pointer.active = false;
            }
            syncRunning();
        };
        document.addEventListener('visibilitychange', onVisibilityChange);

        // Off-screen pause
        let intersectionObserver: IntersectionObserver | null = null;
        if (typeof IntersectionObserver !== 'undefined') {
            intersectionObserver = new IntersectionObserver(
                (entries) => {
                    isIntersecting = entries[0]?.isIntersecting ?? true;
                    syncRunning();
                },
                { threshold: 0 }
            );
            intersectionObserver.observe(canvas);
        }

        // Debounced ResizeObserver
        let resizeObserver: ResizeObserver | null = null;
        if (typeof ResizeObserver !== 'undefined') {
            resizeObserver = new ResizeObserver(() => {
                if (resizeTimer !== null) clearTimeout(resizeTimer);
                resizeTimer = setTimeout(() => {
                    resizeTimer = null;
                    if (!disposed) applySize();
                }, RESIZE_DEBOUNCE_MS);
            });
            resizeObserver.observe(canvas);
        }

        // Theme token updates (light <-> dark)
        let themeObserver: MutationObserver | null = null;
        if (typeof MutationObserver !== 'undefined') {
            themeObserver = new MutationObserver(() => {
                palette = readParticlePalette();
                draw();
            });
            themeObserver.observe(document.documentElement, {
                attributes: true,
                attributeFilter: ['data-theme', 'class'],
            });
        }

        // Gentle pointer drift on desktop fine pointers only (nothing on touch)
        const hasFinePointer = window.matchMedia('(hover: hover) and (pointer: fine)').matches;
        const onPointerMove = (e: PointerEvent) => {
            if (e.pointerType !== 'mouse') return;
            pointer.x = e.clientX;
            pointer.y = e.clientY;
            pointer.active = true;
        };
        const onPointerClear = () => {
            pointer.active = false;
        };

        if (hasFinePointer) {
            window.addEventListener('pointermove', onPointerMove, { passive: true });
            window.addEventListener('pointerleave', onPointerClear);
            window.addEventListener('blur', onPointerClear);
        }

        return () => {
            disposed = true;
            syncRef.current = null;
            if (rafId !== null) {
                window.cancelAnimationFrame(rafId);
                rafId = null;
            }
            if (resizeTimer !== null) {
                clearTimeout(resizeTimer);
                resizeTimer = null;
            }
            document.removeEventListener('visibilitychange', onVisibilityChange);
            intersectionObserver?.disconnect();
            resizeObserver?.disconnect();
            themeObserver?.disconnect();
            if (hasFinePointer) {
                window.removeEventListener('pointermove', onPointerMove);
                window.removeEventListener('pointerleave', onPointerClear);
                window.removeEventListener('blur', onPointerClear);
            }
        };
    }, []);

    return (
        <canvas
            ref={canvasRef}
            aria-hidden="true"
            className={clsx(
                'fixed inset-0 -z-10 w-full h-full pointer-events-none select-none print:hidden contrast-more:hidden forced-colors:hidden [contain:strict]',
                'motion-safe:transition-opacity motion-safe:duration-300',
                ready && active ? 'opacity-100' : 'opacity-0'
            )}
        />
    );
}
