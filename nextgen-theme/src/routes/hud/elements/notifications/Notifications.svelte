<script lang="ts">
    import {flip} from "svelte/animate";
    import {onDestroy} from "svelte";
    import {listen} from "../../../../integration/ws";
    import {fly} from "svelte/transition";
    import Notification from "./Notification.svelte";
    import {addNotification, liveNotifications, type ActiveNotification} from "./notification_queue";

    export let settings: { [name: string]: any } = {};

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
    {#each notifications as {title, message, severity, animationKey, count} (animationKey)}
        <div
                animate:flip={{ duration: 200 }}
                in:fly={{ x: 30, duration: 200 }}
                out:fly={{ x: 30, duration: 200 }}
        >
            <Notification {title} {message} {severity} {count}/>
        </div>
    {/each}
</div>

<style>
  .notifications { display: flex; flex-direction: column; align-items: flex-end; }
  .align-left { align-items: flex-start; }
</style>
