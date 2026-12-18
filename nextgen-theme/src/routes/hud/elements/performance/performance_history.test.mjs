import assert from "node:assert/strict";
import {test} from "node:test";
import {formatReading, HISTORY_SECONDS, plotHistory, recordSample, replayHistory, STALE_AFTER_MS} from "./performance_history.ts";

test("sample once per second and retain only the last 30 seconds", () => {
    let history = [];
    for (let index = 0; index < 50; index++) {
        history = recordSample(history, {fps: 60, frameTimeMs: 16.4}, index * 1000);
        history = recordSample(history, {fps: 61, frameTimeMs: 16.5}, index * 1000 + 500);
    }
    assert.equal(history.length, HISTORY_SECONDS);
    assert.equal(history[0].second, 20);
    assert.equal(history[history.length - 1].fps, 61);
    assert.equal(history[history.length - 1].frameTimeMs, 16.5);
});

test("frame time stays missing when only FPS was supplied", () => {
    const history = recordSample([], {fps: 120}, 1000);
    assert.equal(plotHistory(history, "fps", 1000).value, 120);
    assert.equal(plotHistory(history, "frameTimeMs", 1000).value, null);
    assert.equal(plotHistory(history, "frameTimeMs", 1000).path, "");
});

test("FPS and frame time use their respective measured values and labels", () => {
    const history = recordSample([], {fps: 120, frameTimeMs: 21.73}, 1000);
    const fps = plotHistory(history, "fps", 1000);
    const frameTime = plotHistory(history, "frameTimeMs", 1000);
    assert.equal(fps.dots.length, 1);
    assert.equal(fps.lastPoint.x, 152);
    assert.equal(formatReading(fps.value, "fps"), "120 FPS");
    assert.equal(formatReading(frameTime.value, "frameTimeMs"), "21.7 ms");
});

test("invalid or stale telemetry is not rendered as current data", () => {
    const invalid = recordSample([], {fps: -1, frameTimeMs: Number.NaN}, 1000);
    assert.equal(plotHistory(invalid, "fps", 1000).value, null);
    const valid = recordSample([], {fps: 0, frameTimeMs: 14.7}, 1000);
    assert.equal(plotHistory(valid, "fps", 1000).value, 0);
    assert.equal(plotHistory(valid, "frameTimeMs", 1000 + STALE_AFTER_MS).value, null);
    assert.equal(plotHistory(valid, "frameTimeMs", 32000).count, 0);
});

test("an authoritative replay replaces the series, preserving age across page clock origins", () => {
    const payload = [
        {ageMs: 2040, fps: 51, frameTimeMs: 19},
        {ageMs: 1035, fps: 55, frameTimeMs: 18},
        {ageMs: 40, fps: 61, frameTimeMs: 17},
    ];
    const editor = replayHistory(payload, 80);
    const liveHud = replayHistory(payload, 90540);
    assert.equal(editor[0].receivedAt, -1960);
    assert.equal(editor[2].receivedAt, 40);
    assert.equal(liveHud[0].receivedAt, 88500);
    assert.deepEqual(plotHistory(editor, "fps", 80), plotHistory(liveHud, "fps", 90540));
    assert.deepEqual(replayHistory([], 80), []);
    assert.deepEqual(replayHistory({samples: payload}, 80), []);
});

test("replay retains true gaps despite timer jitter and keeps the freshest duplicate", () => {
    const replay = replayHistory([
        {ageMs: 4012, fps: 55},
        {ageMs: 2992, fps: 59},
        {ageMs: 990, fps: 66},
        {ageMs: 1013, fps: 62},
        {ageMs: 1, fps: 69},
    ], 5030);
    assert.deepEqual(replay.map(sample => sample.second), [1, 2, 4, 5]);
    assert.deepEqual(replay.map(sample => sample.fps), [55, 59, 66, 69]);
    const chart = plotHistory(replay, "fps", 5030);
    assert.deepEqual(chart.path.match(/[ML]/g), ["M", "L", "M", "L"]);
    assert.equal(plotHistory(replay, "frameTimeMs", 5030).value, null);
});

test("replay validates input and does not make stale FPS or invalid frame time current", () => {
    const replay = replayHistory([
        {ageMs: 30000, fps: 20},
        undefined,
        {ageMs: Infinity, fps: 70},
        {ageMs: "15", fps: 80},
        {ageMs: -2, fps: 90},
        {ageMs: 100, fps: Number.NaN},
        {ageMs: 100, fps: -1, frameTimeMs: 14},
        {ageMs: STALE_AFTER_MS, fps: 0, frameTimeMs: -1},
        {ageMs: STALE_AFTER_MS + 900, fps: 55, frameTimeMs: 17},
    ], 300);
    assert.deepEqual(replay.map(sample => sample.fps), [55, 0]);
    assert.equal(replay[1].frameTimeMs, null);
    assert.equal(plotHistory(replay, "fps", 300).value, null);
    assert.equal(plotHistory(replay, "frameTimeMs", 300).value, null);
    assert.deepEqual(replayHistory([{ageMs: 0, fps: 60}], Number.NaN), []);
});

test("replay is capped to 30 display seconds and a live-only fallback can append a sample", () => {
    const payload = Array.from({length: 300}, (_, index) => ({
        ageMs: 29990 - index * 100,
        fps: index,
    }));
    const replay = replayHistory(payload, 90000);
    assert.equal(replay.length, HISTORY_SECONDS);
    assert.equal(replay[0].second, 61);
    assert.equal(replay[replay.length - 1].fps, 299);
    const live = recordSample(replay, {fps: 79, frameTimeMs: 16}, 91001);
    assert.equal(live.length, HISTORY_SECONDS);
    assert.equal(live[0].second, 62);
    assert.equal(plotHistory(live, "frameTimeMs", 91001).value, 16);
});

test("the line connects consecutive valid seconds but never spans missing metrics or seconds", () => {
    let history = recordSample([], {fps: 60, frameTimeMs: 13}, 1000);
    history = recordSample(history, {fps: 60, frameTimeMs: 15}, 2000);
    history = recordSample(history, {fps: 60}, 3000);
    history = recordSample(history, {fps: 60, frameTimeMs: 17}, 4000);
    history = recordSample(history, {fps: 60, frameTimeMs: 19}, 6000);
    const result = plotHistory(history, "frameTimeMs", 6000);
    assert.deepEqual(result.path.match(/[ML]/g), ["M", "L", "M", "M"]);
    assert.equal(result.count, 4);
    assert.equal(result.dots.length, 3);
});
