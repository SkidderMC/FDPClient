<script lang="ts">
    import {onMount} from "svelte";
    import {listen} from "../../../../integration/ws";
    import {
        formatReading,
        HISTORY_SECONDS,
        plotHistory,
        replayHistory,
        SAMPLE_INTERVAL_MS,
        type PerformanceMetric,
        type PerformanceSample,
    } from "./performance_history";

    export let settings: {mode?: string} = {};

    let samples: PerformanceSample[] = [];
    let now = 0;

    $: metric = (settings.mode === "Frame Time" ? "frameTimeMs" : "fps") as PerformanceMetric;
    $: title = metric === "frameTimeMs" ? "Measured frame time" : "Frame rate";
    $: graph = plotHistory(samples, metric, now);
    $: reading = graph.value === null ? null : formatReading(graph.value, metric);
    $: noData = graph.count > 0 ? "No recent data"
        : metric === "frameTimeMs" ? "Waiting for measured frame time" : "Waiting for data";

    listen("performanceHistory", (event) => {
        now = performance.now();
        samples = replayHistory(event?.samples, now);
    });

    onMount(() => {
        const timer = setInterval(() => now = performance.now(), SAMPLE_INTERVAL_MS);
        return () => clearInterval(timer);
    });
</script>

<figure class="performance-chart" aria-label={`Performance: ${title}`}>
    <figcaption class="reading">
        <span class="chart-title">{title}</span>
        {#if reading !== null}
            <strong>{reading}</strong>
        {/if}
    </figcaption>

    {#if reading === null}
        <div class="no-data">{noData}</div>
    {:else}
        <div class="plot">
            <div class="scale" aria-hidden="true">
                <span>{formatReading(graph.top, metric)}</span>
                <span>{metric === "fps" ? "0 FPS" : "0 ms"}</span>
            </div>
            <svg class="graph" viewBox="0 0 154 36" preserveAspectRatio="none" role="img"
                 aria-label={`${title} over the last ${HISTORY_SECONDS} seconds. Latest: ${reading}.`}>
                <path class="grid" d="M 2 2 H 152 M 2 18 H 152 M 2 34 H 152"/>
                <path class="line" d={graph.path}/>
                {#each graph.dots as point}
                    <circle class="point" cx={point.x} cy={point.y} r="0.85"/>
                {/each}
                {#if graph.lastPoint}
                    <circle class="point" cx={graph.lastPoint.x} cy={graph.lastPoint.y} r="1.6"/>
                {/if}
            </svg>
        </div>
        <div class="period" aria-hidden="true"><span>{HISTORY_SECONDS}s ago</span><span>Now</span></div>
    {/if}
</figure>

<style>
    .performance-chart {
        width: 174px;
        padding: 7px 9px;
        background: var(--effects-background-color, rgba(16, 21, 32, 0.78));
        border-radius: inherit;
        font-size: 10px;
        line-height: 1.3;
        font-variant-numeric: tabular-nums;
    }

    .reading,
    .period {
        display: flex;
        align-items: baseline;
        justify-content: space-between;
    }

    .chart-title {
        font-weight: 600;
        margin-right: 4px;
    }

    .reading strong {
        font-size: 11px;
        white-space: nowrap;
    }

    .plot {
        display: flex;
        margin-top: 4px;
    }

    .graph {
        display: block;
        flex: 1;
        min-width: 0;
        height: 36px;
    }

    .grid,
    .line {
        fill: none;
    }

    .grid {
        stroke: currentColor;
        stroke-opacity: 0.21;
        stroke-width: 0.55px;
    }

    .line {
        stroke: var(--accent-color, #6abfff);
        stroke-width: 1.7px;
        stroke-linecap: round;
        stroke-linejoin: round;
    }

    .point {
        fill: var(--accent-color, #6abfff);
    }

    .scale,
    .period,
    .no-data {
        opacity: 0.74;
    }

    .scale {
        display: flex;
        flex-direction: column;
        justify-content: space-between;
        width: 40px;
        padding-right: 3px;
        font-size: 8px;
        text-align: right;
        white-space: nowrap;
    }

    .period {
        margin-top: 2px;
        margin-left: 40px;
        font-size: 8px;
    }

    .no-data {
        height: 52px;
        display: flex;
        align-items: center;
        justify-content: center;
        text-align: center;
    }
</style>
