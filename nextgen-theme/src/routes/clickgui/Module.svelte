<script lang="ts">
    import {onMount} from "svelte";
    import {
        getModuleSettings,
        setModuleSettings,
        setModuleEnabled,
    } from "../../integration/rest";
    import type {ConfigurableSetting} from "../../integration/types";
    import GenericSetting from "./setting/common/GenericSetting.svelte";
    import {slide} from "svelte/transition";
    import {quintOut} from "svelte/easing";
    import {highlightModuleName} from "./clickgui_store";
    import {describe, nextDescriptionId} from "./description_help";
    import {setItem} from "../../integration/persistent_storage";
    import {convertToSpacedString, spaceSeperatedNames} from "../../theme/theme_config";
    import {listen} from "../../integration/ws";

    export let name: string;
    export let enabled: boolean;
    export let description: string;
    export let aliases: string[];
    export let favorite = false;
    export let favoritesReady = false;
    export let favoritePending = false;
    export let onFavoriteChange: (name: string, favorite: boolean) => Promise<boolean>;

    let moduleNameElement: HTMLElement;
    let configurable: ConfigurableSetting;
    const path = `clickgui.${name}`;
    let expanded = false;
    let hasSettings = false;
    let toggling = false;
    const helpId = nextDescriptionId();
    const settingsId = `${helpId}-settings`;
    $: displayName = $spaceSeperatedNames ? convertToSpacedString(name) : name;
    $: moduleDescription = description + (aliases.length
        ? ` (aka ${aliases.map(alias => $spaceSeperatedNames ? convertToSpacedString(alias) : alias).join(", ")})`
        : "");

    listen("moduleToggle", event => {
        if (event.moduleName === name) enabled = event.enabled;
    });

    listen("clickGuiValueChange", event => {
        if (event.configurable.name !== name) return;
        configurable = event.configurable;
        hasSettings = configurable.value.some(v => v.name !== "Bind" && v.name !== "Hidden");
    });

    onMount(async () => {
        await fetchModuleSettings();

        setTimeout(() => {
            expanded = localStorage.getItem(path) === "true"
        }, 500);
    });

    $: scrollToHighlighted($highlightModuleName);
    function scrollToHighlighted(m: string | null) {
        if (name !== m) {
            return;
        }

        setTimeout(() => {
            if (!moduleNameElement) {
                return;
            }
            moduleNameElement.scrollIntoView({
                behavior: "smooth",
                block: "center",
            });
        }, 1000);
    }

    async function fetchModuleSettings() {
        configurable = await getModuleSettings(name);
        hasSettings = configurable.value.filter(v => v.name !== "Bind" && v.name !== "Hidden").length > 0;
    }

    async function updateModuleSettings() {
        await setModuleSettings(name, configurable);
        await fetchModuleSettings();
    }

    async function toggleModule() {
        if (toggling) return;
        toggling = true;
        const nextEnabled = !enabled;
        try {
            await setModuleEnabled(name, nextEnabled);
            enabled = nextEnabled;
        } finally {
            toggling = false;
        }
    }

    async function toggleExpanded() {
        if (!hasSettings) return;
        expanded = !expanded;
        await setItem(path, expanded.toString());
    }
</script>

<!-- svelte-ignore a11y-no-static-element-interactions -->
<div
        class="module"
        class:expanded
        in:slide={{ duration: 500, easing: quintOut }}
        out:slide={{ duration: 500, easing: quintOut }}
>
    <!-- svelte-ignore a11y-no-static-element-interactions -->
    <div class="name"
         use:describe={moduleDescription}
         on:contextmenu|preventDefault={toggleExpanded}
         class:enabled
         class:highlight={name === $highlightModuleName}>
        <button type="button" class="module-toggle" id={`clickgui-module-${encodeURIComponent(name)}`}
                bind:this={moduleNameElement}
                aria-pressed={enabled} aria-describedby={moduleDescription.trim() ? helpId : undefined}
                on:click={toggleModule}>
            {displayName}
        </button>
        <button type="button" class="favorite-star"
                aria-label={`Favorite ${displayName}`} aria-pressed={favorite} aria-disabled={favoritePending}
                disabled={!favoritesReady} on:click={() => onFavoriteChange(name, !favorite)}>
            <span aria-hidden="true">{favorite ? "★" : "☆"}</span>
        </button>
        {#if hasSettings}
            <button type="button" class="expand-arrow"
                    aria-label={`${expanded ? "Collapse" : "Expand"} settings for ${displayName}`}
                    aria-expanded={expanded} aria-controls={expanded ? settingsId : undefined}
                    aria-describedby={moduleDescription.trim() ? helpId : undefined}
                    on:click={toggleExpanded}>
                <span class="expand-arrow-icon" aria-hidden="true"></span>
            </button>
        {/if}
        {#if moduleDescription.trim()}
            <span class="a11y-description" id={helpId}>{moduleDescription}</span>
        {/if}
    </div>

    {#if expanded && configurable}
        <div class="settings" id={settingsId}>
            {#each configurable.value as setting (setting.name)}
                <GenericSetting {path} bind:setting on:change={updateModuleSettings}/>
            {/each}
        </div>
    {/if}
</div>

<style lang="scss">
  .module {
    position: relative;
    contain: layout;

    .name {
      cursor: pointer;
      transition: ease background-color 0.2s,
      ease color 0.2s;

      color: var(--clickgui-text-dimmed-color);
      text-align: center;
      font-size: 12px;
      font-weight: 500;
      position: relative;

      &.highlight::before {
        content: "";
        position: absolute;
        top: 0;
        left: 0;
        width: calc(100% - 4px);
        height: calc(100% - 4px);
        border: solid 2px var(--clickgui-module-highlight-color);
        pointer-events: none;
      }

      &:hover {
        background-color: var(--clickgui-module-hover-background-color);
        color: var(--clickgui-text-color);
      }

      &.enabled {
        color: var(--clickgui-module-enabled-color);
      }
    }

    .module-toggle {
      all: unset;
      box-sizing: border-box;
      display: block;
      width: 100%;
      padding: 10px 42px;
      text-align: center;
      cursor: pointer;
    }

    .favorite-star {
      all: unset;
      position: absolute;
      top: 0;
      left: 0;
      width: 38px;
      height: 100%;
      text-align: center;
      font-size: 16px;
      color: var(--clickgui-text-dimmed-color);
      cursor: pointer;
    }

    .favorite-star:hover { color: var(--clickgui-text-color); }
    .favorite-star[aria-pressed="true"] { color: var(--accent-color, #6abfff); }
    .favorite-star:disabled { opacity: 0.45; cursor: default; }
    .favorite-star:focus { outline: 2px solid var(--accent-color, #6abfff); outline-offset: -2px; }

    .settings {
      background-color: var(--clickgui-module-settings-background-color);
      border-left: solid 4px var(--clickgui-module-settings-border-color);
      padding: 0 11px 0 7px;
    }

    .expand-arrow {
      all: unset;
      position: absolute;
      top: 0;
      right: 0;
      width: 40px;
      height: 100%;
      display: flex;
      align-items: center;
      justify-content: center;
      cursor: pointer;
    }

    .expand-arrow-icon {
      width: 11px;
      height: 11px;
      display: block;
      background-image: url("/img/clickgui/icon-settings-expand.svg");
      background-position: center;
      background-repeat: no-repeat;
      opacity: 0.5;
      transform: rotate(-90deg);
      transition: ease opacity 0.2s, ease transform 0.4s;
    }

    &.expanded .expand-arrow-icon {
      transform: rotate(0);
      opacity: 1;
    }
  }
</style>
