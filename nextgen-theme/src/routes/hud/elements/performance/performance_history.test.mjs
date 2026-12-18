import assert from "node:assert/strict";
import {test} from "node:test";
import {formatReading, HISTORY_SECONDS, plotHistory, recordSample, STALE_AFTER_MS} from "./performance_history.ts";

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
