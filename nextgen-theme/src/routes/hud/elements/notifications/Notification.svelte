<script lang="ts">
    import type {NotificationEvent} from "../../../../integration/events";

    export let title: string;
    export let message: string;
    export let severity: NotificationEvent["severity"];
    export let count = 1;
</script>

<div class="notification">
    <div class="icon {severity.toLowerCase()}">
        {#if severity === "WARNING"}
            <svg role="img" aria-label="Warning" width="24" height="24" viewBox="0 0 24 24" fill="none">
                <path d="M10.4 4.5a1.85 1.85 0 0 1 3.2 0l8 13.8a1.85 1.85 0 0 1-1.6 2.75H4a1.85 1.85 0 0 1-1.6-2.75z"
                      stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/>
                <path d="M12 9v4.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
                <circle cx="12" cy="17.15" r="1" fill="currentColor"/>
            </svg>
        {/if}
    </div>
    <div class="title">
        <span>{title}</span>
        {#if count > 1}
            <span class="count" aria-label={`Repeated ${count} times`}>×{count}</span>
        {/if}
    </div>
    <div class="message">{message}</div>
</div>

<style lang="scss">
  .notification {
    display: grid;
    grid-template-areas:
            "a b"
            "a c";
    grid-template-columns: max-content minmax(0, 1fr);
    column-gap: 10px;
    background: var(--notification-background-color);
    border-radius: 5px;
    width: 300px;
    overflow: hidden;
    padding: 10px;
    margin-bottom: 10px;
  }

  .icon {
    height: 40px;
    width: 40px;
    background-position: center;
    background-repeat: no-repeat;
    border-radius: 4px;
    grid-area: a;
    transition: background-color 0.2s;
    position: relative;
    background-image: url("/img/hud/notification/icon-toggle.svg");

    &.success {
      background-color: var(--notification-success-color);
      background-image: url("/img/hud/notification/icon-success.svg");
    }

    &.error {
      background-color: var(--notification-error-color);
      background-image: url("/img/hud/notification/icon-error.svg");
    }

    &.info {
      background-color: var(--notification-info-color);
      background-image: url("/img/hud/notification/icon-info.svg");
    }

    &.warning {
      display: flex;
      align-items: center;
      justify-content: center;
      background-color: var(--warning-color);
      background-image: none;
      color: #201900;
    }

    &.disabled,
    &.enabled {
      &::after {
        content: "";
        position: absolute;
        height: 10px;
        width: 10px;
        border-radius: 5px;
        top: 50%;
        transform: translate(-50%, -50%);
        background: var(--notification-toggle-knob-color);
        transition: all 0.2s ease-out;
      }
    }

    &.enabled {
      background-color: var(--notification-success-color);

      &::after {
        left: 62%;
      }
    }

    &.disabled {
      background-color: var(--notification-error-color);

      &::after {
        left: 38%;
      }
    }
  }

  .title {
    grid-area: b;
    font-size: 14px;
    color: var(--notification-title-color);
    font-weight: 600;
    display: flex;
    justify-content: space-between;
    align-items: baseline;
    gap: 6px;
  }

  .title > span:first-child {
    min-width: 0;
    overflow-wrap: anywhere;
  }

  .count {
    flex: 0 0 auto;
    font-size: 11px;
    color: var(--notification-title-color);
    border: 1px solid var(--notification-message-color);
    border-radius: 8px;
    padding: 0 4px;
    font-variant-numeric: tabular-nums;
  }

  .message {
    grid-area: c;
    font-size: 12px;
    color: var(--notification-message-color);
  }
</style>
