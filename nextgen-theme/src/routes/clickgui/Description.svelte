<script lang="ts">
    import {onDestroy, tick} from "svelte";
    import {portal} from "../../integration/util";
    import {description, dismissDescription, holdDescription} from "./description_help";
    import {scaleFactor} from "./clickgui_store";

    const gap = 10;
    const inset = 8;
    let element: HTMLElement | undefined;
    let frame = 0;
    let left = 0;
    let top = 0;
    let visible = false;

    const clamp = (value: number, min: number, max: number) => Math.max(min, Math.min(value, max));

    function position() {
        if (!$description || !element) return;
        const {anchor} = $description;
        if (!anchor.isConnected || anchor.closest("[inert]")) {
            dismissDescription();
            return;
        }

        const bounds = anchor.getBoundingClientRect();
        const viewportWidth = document.documentElement.clientWidth;
        const viewportHeight = document.documentElement.clientHeight;
        // Clipping by a scrolling panel should not leave its old tooltip floating on the screen.
        let clipTop = 0;
        let clipBottom = viewportHeight;
        let clipLeft = 0;
        let clipRight = viewportWidth;
        for (let parent = anchor.parentElement; parent; parent = parent.parentElement) {
            const {overflowX, overflowY} = window.getComputedStyle(parent);
            if (overflowX === "visible" && overflowY === "visible") continue;
            const clip = parent.getBoundingClientRect();
            if (overflowX !== "visible") {
                clipLeft = Math.max(clipLeft, clip.left);
                clipRight = Math.min(clipRight, clip.right);
            }
            if (overflowY !== "visible") {
                clipTop = Math.max(clipTop, clip.top);
                clipBottom = Math.min(clipBottom, clip.bottom);
            }
        }
        visible = bounds.width > 0 && bounds.height > 0 && bounds.right > clipLeft
            && bounds.left < clipRight && bounds.bottom > clipTop && bounds.top < clipBottom;
        if (!visible) return;

        const {offsetWidth: width, offsetHeight: height} = element;
        const xRight = bounds.right + gap;
        const xLeft = bounds.left - gap - width;
        const centerY = (Math.max(bounds.top, clipTop) + Math.min(bounds.bottom, clipBottom)) / 2;

        if (xRight + width <= viewportWidth - inset || xLeft >= inset) {
            left = xRight + width <= viewportWidth - inset ? xRight : xLeft;
            top = clamp(centerY - height / 2, inset, viewportHeight - height - inset);
        } else {
            left = clamp(bounds.left + (bounds.width - width) / 2, inset, viewportWidth - width - inset);
            const yBelow = bounds.bottom + gap;
            const yAbove = bounds.top - gap - height;
            top = clamp(yBelow + height <= viewportHeight - inset || yAbove < inset ? yBelow : yAbove,
                inset, viewportHeight - height - inset);
        }
    }

    function schedulePosition() {
        cancelAnimationFrame(frame);
        frame = requestAnimationFrame(position);
    }

    async function refreshPosition() {
        await tick();
        schedulePosition();
    }

    function onEscape(event: KeyboardEvent) {
        if (event.key === "Escape" && !event.defaultPrevented && dismissDescription()) event.preventDefault();
    }

    $: if ($description && $scaleFactor) void refreshPosition();
    $: if (!$description) visible = false;

    onDestroy(() => {
        cancelAnimationFrame(frame);
        holdDescription(false);
        dismissDescription();
    });
</script>

<svelte:window on:resize={schedulePosition} on:scroll|capture={schedulePosition} on:keydown={onEscape}/>

{#if $description}
    <!-- The trigger owns the persistent screen-reader description; this is the visual copy. -->
    <!-- svelte-ignore a11y-no-static-element-interactions -->
    <div class="description" class:visible aria-hidden="true" bind:this={element} use:portal
         style:left={`${left}px`} style:top={`${top}px`}
         on:mouseenter={() => holdDescription(true)}
         on:mouseleave={() => holdDescription(false)}>
        {$description.text}
    </div>
{/if}

<style lang="scss">
  .description {
    position: fixed;
    z-index: 100000000000;
    visibility: hidden;
    max-width: min(320px, calc(100vw - 16px));
    max-height: calc(100vh - 16px);
    overflow: auto;
    overflow-wrap: break-word;
    white-space: pre-wrap;
    padding: 10px;
    border-radius: 5px;
    background-color: var(--clickgui-description-background-color);
    box-shadow: 0 0 10px var(--clickgui-description-shadow-color);
    color: var(--clickgui-text-color);
    font-size: 12px;
    line-height: 1.45;

    &.visible {
      visibility: visible;
    }
  }
</style>
