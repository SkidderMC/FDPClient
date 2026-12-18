import type {NotificationEvent} from "../../../../integration/events";

export interface ActiveNotification extends NotificationEvent {
    animationKey: number;
    count: number;
    expiresAt: number;
}

const isToggle = (severity: NotificationEvent["severity"]) =>
    severity === "ENABLED" || severity === "DISABLED";

const isIdentical = (left: NotificationEvent, right: NotificationEvent) =>
    left.severity === right.severity && left.title === right.title && left.message === right.message;

export function liveNotifications(queue: ActiveNotification[], now: number): ActiveNotification[] {
    return queue.filter((notification) => notification.expiresAt > now);
}

export function addNotification(
    queue: ActiveNotification[], event: NotificationEvent, nextKey: number, now: number, duration: number,
): ActiveNotification[] {
    const live = liveNotifications(queue, now);
    const previous = live.find((notification) => isToggle(event.severity)
        ? isToggle(notification.severity) && notification.message === event.message
        : isIdentical(notification, event));

    return [
        {
            ...event,
            // Updating the same row preserves its FLIP animation and the toggle icon's animation.
            animationKey: previous?.animationKey ?? nextKey,
            count: previous && isIdentical(previous, event) ? previous.count + 1 : 1,
            expiresAt: now + (Number.isFinite(duration) ? Math.max(0, duration) : 3000),
        },
        ...live.filter((notification) => notification !== previous),
    ];
}
