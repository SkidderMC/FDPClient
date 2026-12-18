import type {FpsChangeEvent} from "../../../../integration/events";

export const SAMPLE_INTERVAL_MS = 1000;
export const HISTORY_SECONDS = 30;
export const STALE_AFTER_MS = 3500;

export type PerformanceMetric = "fps" | "frameTimeMs";

export interface PerformanceSample {
    second: number;
    receivedAt: number;
    fps: number | null;
    frameTimeMs: number | null;
}

interface GraphPoint {
    x: number;
    y: number;
}

const WIDTH = 154;
const HEIGHT = 36;
const INSET = 2;
const toSecond = (ms: number) => Math.floor(ms / SAMPLE_INTERVAL_MS);

function normalize(value: unknown, allowZero: boolean): number | null {
    return typeof value === "number" && Number.isFinite(value) && (allowZero ? value >= 0 : value > 0)
        ? value : null;
}

export function recordSample(
    history: readonly PerformanceSample[], event: FpsChangeEvent, now: number,
): PerformanceSample[] {
    const second = toSecond(now);
    const sample: PerformanceSample = {
        second,
        receivedAt: now,
        fps: normalize(event.fps, true),
        // FPS and measured frame duration are different. Missing frame time must never be inferred.
        frameTimeMs: normalize(event.frameTimeMs, false),
    };
    // Replace the sample in the same one-second bucket, then discard all data outside the 30 s window.
    return [...history.filter((previous) => previous.second > second - HISTORY_SECONDS && previous.second < second), sample];
}

function graphCeiling(max: number, metric: PerformanceMetric): number {
    const floor = metric === "fps" ? 30 : 20;
    const step = metric === "fps" ? 15 : 10;
    const rounded = Math.ceil(max / step) * step;
    return Number.isFinite(rounded) ? Math.max(floor, rounded) : max;
}

export function plotHistory(history: readonly PerformanceSample[], metric: PerformanceMetric, now: number) {
    const end = toSecond(now);
    const start = end - HISTORY_SECONDS + 1;
    const inWindow = history.filter((sample) => sample.second >= start && sample.second <= end);
    const latest = inWindow[inWindow.length - 1];
    const value = latest && now - latest.receivedAt < STALE_AFTER_MS ? latest[metric] : null;
    const count = inWindow.filter((sample) => sample[metric] !== null).length;
    const top = graphCeiling(
        inWindow.reduce((max, sample) => Math.max(max, sample[metric] ?? 0), 0), metric,
    );
    const parts: string[] = [];
    const dots: GraphPoint[] = [];
    let lastNumberedSecond = -2;
    let lastPoint: GraphPoint | undefined;

    for (const sample of inWindow) {
        const value = sample[metric];
        if (value === null) continue;

        const point = {
            x: INSET + (sample.second - start) * (WIDTH - INSET * 2) / (HISTORY_SECONDS - 1),
            y: HEIGHT - INSET - value / top * (HEIGHT - INSET * 2),
        };
        const join = lastPoint !== undefined && sample.second === lastNumberedSecond + 1;
        parts.push(`${join ? "L" : "M"} ${point.x.toFixed(1)} ${point.y.toFixed(1)}`);
        if (!join) dots.push(point);
        lastNumberedSecond = sample.second;
        lastPoint = point;
    }

    return {value, count, top, path: parts.join(" "), dots, lastPoint};
}

export function formatReading(value: number, metric: PerformanceMetric): string {
    return metric === "fps" ? `${Math.round(value)} FPS` : `${value.toFixed(1)} ms`;
}
