import assert from "node:assert/strict";
import {test} from "node:test";
import {addNotification, liveNotifications} from "./notification_queue.ts";

const info = {title: "Ready", message: "Example", severity: "INFO"};
const enabled = {title: "Enabled", message: "HUD", severity: "ENABLED"};
const disabled = {title: "Disabled", message: "HUD", severity: "DISABLED"};

test("live identical items merge and expire after the most recent repeat", () => {
    const first = addNotification([], info, 1, 100, 300);
    const repeated = addNotification(first, info, 2, 290, 300);
    assert.deepEqual(repeated, [{...info, animationKey: 1, count: 2, expiresAt: 590}]);
    assert.deepEqual(liveNotifications(repeated, 400), repeated);
    assert.deepEqual(liveNotifications(repeated, 590), []);
});

test("expired items are never revived even if their timeout has not run", () => {
    const first = addNotification([], info, 1, 100, 200);
    assert.deepEqual(addNotification(first, info, 2, 300, 200), [
        {...info, animationKey: 2, count: 1, expiresAt: 500},
    ]);
});

test("any difference in title, message, or severity stays distinct at the same timestamp", () => {
    const variants = [
        info,
        {...info, title: "Not Ready"},
        {...info, message: "Different"},
        {...info, severity: "ERROR"},
    ];
    const queue = variants.reduce((items, event, index) => addNotification(items, event, index + 1, 100, 200), []);
    assert.equal(queue.length, 4);
    assert.deepEqual(queue.map(({animationKey, count}) => [animationKey, count]), [[4,1],[3,1],[2,1],[1,1]]);
});

test("warning and info with the same title and message stay separate", () => {
    const warning = {...info, severity: "WARNING"};
    const first = addNotification([], info, 1, 100, 300);
    const second = addNotification(first, warning, 2, 120, 300);
    const repeated = addNotification(second, warning, 3, 140, 300);
    assert.deepEqual(repeated, [
        {...warning, animationKey: 2, count: 2, expiresAt: 440},
        {...info, animationKey: 1, count: 1, expiresAt: 400},
    ]);
});

test("latest toggle wins, reusing the row but resetting its count", () => {
    let queue = addNotification([], enabled, 1, 100, 300);
    queue = addNotification(queue, enabled, 2, 120, 300);
    queue = addNotification(queue, {...info, message: "HUD"}, 3, 130, 300);
    queue = addNotification(queue, disabled, 4, 140, 300);
    assert.equal(queue.length, 2);
    assert.deepEqual(queue[0], {...disabled, animationKey: 1, count: 1, expiresAt: 440});
    assert.equal(queue[1].severity, "INFO");
    queue = addNotification(queue, {...enabled, message: "Effects"}, 5, 150, 300);
    assert.equal(queue.length, 3);
});

test("a grouping update preserves other independently expiring rows", () => {
    const first = addNotification([], info, 1, 0, 100);
    const second = addNotification(first, enabled, 2, 40, 100);
    const updated = addNotification(second, info, 3, 90, 100);
    assert.deepEqual(liveNotifications(updated, 140), [{...info, animationKey: 1, count: 2, expiresAt: 190}]);
});
