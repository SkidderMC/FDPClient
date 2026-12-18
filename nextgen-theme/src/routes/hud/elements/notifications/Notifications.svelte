<script lang="ts">
    import {flip} from "svelte/animate";
    import {onDestroy} from "svelte";
    import {listen} from "../../../../integration/ws";
    import {fly} from "svelte/transition";
    import Notification from "./Notification.svelte";
    import {addNotification, liveNotifications, type ActiveNotification} from "./notification_queue";

    export let settings: { [name: string]: any } = {};

    const canAnimate = typeof Element !== "undefined" && typeof Element.prototype.animate === "function";
    // Svelte's FLIP reconciler calls getAnimations even when a custom animate function returns duration 0.
    // Old MCEF must use a keyed list without the animate directive.
    const canFlip = canAnimate && typeof Element.prototype.getAnimations === "function";
    const flyOptions = {x: 30, duration: canAnimate ? 200 : 0};

    let notifications: ActiveNotification[] = [];
    let nextKey = 0;
    let expiryTimer: ReturnType<typeof setTimeout> | undefined;

    function scheduleExpiry() {
        clearTimeout(expiryTimer);
        if (notifications.length === 0) return;

        const expiresAt = Math.min(...notifications.map((notification) => notification.expiresAt));
        expiryTimer = setTimeout(() => {
            notifications = liveNotifications(notifications, performance.now());
            scheduleExpiry();
        }, Math.max(0, Math.ceil(expiresAt - performance.now())));
    }

    onDestroy(() => clearTimeout(expiryTimer));

    listen("notification", (event) => {
        notifications = addNotification(notifications, event, ++nextKey, performance.now(), settings.duration ?? 3000);
        scheduleExpiry();
    });
</script>

<div class="notifications" class:align-left={settings.position === "Left"} style="--notification-background-color: {settings.background === 'None' ? 'transparent' : 'var(--effects-background-color)'}">
    {#if canFlip}
        {#each notifications as {title, message, severity, animationKey, count} (animationKey)}
            <div animate:flip={{ duration: 200 }} in:fly={flyOptions} out:fly={flyOptions}>
                <Notification {title} {message} {severity} {count}/>
            </div>
        {/each}
    {:else}
        {#each notifications as {title, message, severity, animationKey, count} (animationKey)}
            <div in:fly={flyOptions} out:fly={flyOptions}>
                <Notification {title} {message} {severity} {count}/>
            </div>
        {/each}
    {/if}
</div>

<style>
  .notifications { display: flex; flex-direction: column; align-items: flex-end; }
  .align-left { align-items: flex-start; }
</style>
