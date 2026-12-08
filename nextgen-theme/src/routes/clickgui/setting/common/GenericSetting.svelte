<script lang="ts">
    import type {ModuleSetting} from "../../../../integration/types";
    import BooleanSetting from "../BooleanSetting.svelte";
    import ChoiceSetting from "../ChoiceSetting.svelte";
    import ChooseSetting from "../ChooseSetting.svelte";
    import ConfigurableSetting from "../ConfigurableSetting.svelte";
    import FloatRangeSetting from "../FloatRangeSetting.svelte";
    import FloatSetting from "../FloatSetting.svelte";
    import IntRangeSetting from "../IntRangeSetting.svelte";
    import IntSetting from "../IntSetting.svelte";
    import TogglableSetting from "../TogglableSetting.svelte";
    import ColorSetting from "../ColorSetting.svelte";
    import TextSetting from "../TextSetting.svelte";
    import {slide} from "svelte/transition";
    import BindSetting from "../bind/BindSetting.svelte";
    import VectorSetting from "../VectorSetting.svelte";
    import KeySetting from "../KeySetting.svelte";
    import MultiChooseSetting from "../MultiChooseSetting.svelte";
    import FileSetting from "../FileSetting.svelte";
    import MutableListSetting from "../list/MutableListSetting.svelte";
    import ItemListSetting from "../list/ItemListSetting.svelte";
    import RegistryListSetting from "../list/RegistryListSetting.svelte";
    import CurveSetting from "../CurveSetting.svelte";
    import RegistryMutableListSetting from "../list/RegistryMutableListSetting.svelte";
    import ButtonSetting from "../ButtonSetting.svelte";
    import {description as descriptionStore, scaleFactor} from "../../clickgui_store";
    import {createEventDispatcher} from "svelte";

    const dispatch = createEventDispatcher();

    export let setting: ModuleSetting;
    export let path: string;
    let element: HTMLElement;
    let isUnsupported = false;
    let isUnsupportedLeaf = false;

    $: isUnsupported = setting.supported === false;
    $: isUnsupportedLeaf = isUnsupported && setting.valueType !== "CONFIGURABLE";

    function showDescription() {
        const description = [setting.description, setting.unsupportedReason].filter(Boolean).join("\n\n");
        if (!element || !description) return;
        const bounds = element.getBoundingClientRect();
        const multiplier = 2 / $scaleFactor;
        const showOnRight = window.innerWidth - bounds.right > 300;
        descriptionStore.set({
            description,
            anchor: showOnRight ? "right" : "left",
            x: (showOnRight ? bounds.right : bounds.left) * multiplier,
            y: (bounds.top + bounds.height / 2) * multiplier,
        });
    }

    function showDescriptionOnFocus(event: FocusEvent) {
        if (event.target !== event.currentTarget && !setting.unsupportedReason) return;
        showDescription();
    }

    function hideDescription(event: FocusEvent | MouseEvent) {
        const relatedTarget = event.relatedTarget;
        if (relatedTarget instanceof Node && element?.contains(relatedTarget)) return;
        if (event.type === "mouseleave" && element?.contains(document.activeElement)) return;
        descriptionStore.set(null);
    }

    function blockUnsupportedInteraction(event: Event) {
        if (!isUnsupportedLeaf) return;
        if (event.type === "keydown" && (event as KeyboardEvent).key === "Tab") return;
        event.preventDefault();
        event.stopPropagation();
    }

    function forwardChange() {
        if (!isUnsupportedLeaf) dispatch("change");
    }
</script>


<!-- svelte-ignore a11y-no-noninteractive-tabindex a11y-no-static-element-interactions -->
<div
        bind:this={element}
        role="group"
        class="setting"
        class:unsupported={isUnsupported}
        class:unsupported-leaf={isUnsupportedLeaf}
        aria-disabled={isUnsupportedLeaf ? "true" : undefined}
        tabindex={isUnsupportedLeaf ? 0 : undefined}
        on:mouseenter={showDescription}
        on:mouseleave={hideDescription}
        on:focusin={showDescriptionOnFocus}
        on:focusout={hideDescription}
        on:click|capture={blockUnsupportedInteraction}
        on:dblclick|capture={blockUnsupportedInteraction}
        on:contextmenu|capture={blockUnsupportedInteraction}
        on:pointerdown|capture={blockUnsupportedInteraction}
        on:pointerup|capture={blockUnsupportedInteraction}
        on:mousedown|capture={blockUnsupportedInteraction}
        on:mouseup|capture={blockUnsupportedInteraction}
        on:touchstart|capture={blockUnsupportedInteraction}
        on:touchmove|capture={blockUnsupportedInteraction}
        on:touchend|capture={blockUnsupportedInteraction}
        on:wheel|capture={blockUnsupportedInteraction}
        on:keydown|capture={blockUnsupportedInteraction}
        on:keyup|capture={blockUnsupportedInteraction}
        on:beforeinput|capture={blockUnsupportedInteraction}
        on:input|capture={blockUnsupportedInteraction}
        on:change|capture={blockUnsupportedInteraction}
        on:dragstart|capture={blockUnsupportedInteraction}
        in:slide|global={{duration: 200, axis: "y"}}
        out:slide|global={{duration: 200, axis: "y"}}
>
    {#if isUnsupported}
        <svg class="unsupported-mark" aria-hidden="true" viewBox="0 0 16 16" focusable="false">
            <circle cx="8" cy="8" r="6" fill="none" stroke="currentColor" stroke-width="1.5"/>
            <path d="m4 12 8-8" fill="none" stroke="currentColor" stroke-linecap="round" stroke-width="1.5"/>
        </svg>
    {/if}
    <fieldset class="setting-controls" disabled={isUnsupportedLeaf}>
    {#key setting.supported}
    {#if setting.valueType === "BOOLEAN"}
        <BooleanSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "BUTTON"}
        <ButtonSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "CHOICE"}
        <ChoiceSetting {path} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "FILE"}
        <FileSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "CHOOSE"}
        <ChooseSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "MULTI_CHOOSE"}
        <MultiChooseSetting {path} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "TOGGLEABLE"}
        <TogglableSetting {path} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "INT"}
        <IntSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "INT_RANGE"}
        <IntRangeSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "FLOAT"}
        <FloatSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "FLOAT_RANGE"}
        <FloatRangeSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "CONFIGURABLE"}
        <ConfigurableSetting {path} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "COLOR"}
        <ColorSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "TEXT"}
        <TextSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "MUTABLE_LIST" }
        <MutableListSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "ITEM_LIST" }
        <ItemListSetting {path} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "REGISTRY_LIST" }
        <RegistryListSetting {path} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "REGISTRY_MUTABLE_LIST" }
        <RegistryMutableListSetting {path} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "BIND"}
        <BindSetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "VECTOR3_I" }
        <VectorSetting vecAxes={["x", "y", "z"]} step={1} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "VECTOR3_D" }
        <VectorSetting vecAxes={["x", "y", "z"]} step={0.01} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "VECTOR2_F" }
        <VectorSetting vecAxes={["x", "y"]} step={0.01} bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "KEY"}
        <KeySetting bind:setting={setting} on:change={forwardChange}/>
    {:else if setting.valueType === "CURVE"}
        <CurveSetting {path} bind:setting={setting} on:change={forwardChange}/>
    {:else}
        <div style="color: var(--clickgui-text-color)">Unsupported setting {setting.valueType}</div>
    {/if}
    {/key}
    </fieldset>
</div>

<style lang="scss">
  .setting {
    position: relative;
  }
  .setting-controls {
    width: 100%;
    min-width: 0;
    margin: 0;
    padding: 0;
    border: 0;
  }

  .setting.unsupported {
    opacity: 0.58;
    filter: grayscale(0.7);
  }

  .setting.unsupported-leaf {
    cursor: not-allowed;
  }

  .setting.unsupported-leaf :global(*) {
    pointer-events: none !important;
  }

  .unsupported-mark {
    position: absolute;
    top: 3px;
    right: 3px;
    z-index: 1;
    width: 12px;
    height: 12px;
    color: var(--clickgui-text-dimmed-color);
    pointer-events: none;
  }
</style>
