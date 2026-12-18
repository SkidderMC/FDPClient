<script lang="ts">
    import type {ConfigurableSetting, Module} from "../../integration/types";
    import {getModuleSettings, setModuleEnabled, setTyping} from "../../integration/rest";
    import {listen} from "../../integration/ws";
    import type {ClickGuiValueChangeEvent, ModuleToggleEvent} from "../../integration/events";
    import {highlightModuleName} from "./clickgui_store";
    import {onMount, tick} from "svelte";
    import {convertToSpacedString, spaceSeperatedNames} from "../../theme/theme_config";

    export let modules: Module[];

    let resultElements: HTMLElement[] = [];
    let searchContainerElement: HTMLElement;
    let autoFocus: boolean = true
    let searchInputElement: HTMLInputElement;
    let query: string;
    let filteredModules: Module[] = [];
    let selectedIndex = 0;
    let hasFocus = false;

    type SearchableModule = {
        raw: Module;
        lowerName: string;
        lowerAliases: string[];
    };

    // Normalize once when the module list changes instead of on every keystroke.
    let searchableModules: SearchableModule[] = [];
    $: searchableModules = modules.map(module => ({
        raw: module,
        lowerName: module.name.toLowerCase(),
        lowerAliases: module.aliases.map(alias => alias.toLowerCase())
    }));

    function reset() {
        filteredModules = [];
        query = "";
        $highlightModuleName = null;
    }

    function filterModules(resetIndex: boolean) {
        if (!query) {
            reset();
            return;
        }

        if (resetIndex) {
            selectedIndex = 0;
        }

        const pureQuery = query.toLowerCase().replaceAll(" ", "");

        filteredModules = searchableModules
            .filter(({lowerName, lowerAliases}) => lowerName.includes(pureQuery)
                || lowerAliases.some(alias => alias.includes(pureQuery)))
            .map(({raw}) => raw);
    }

    async function locateModule(name: string) {
        $highlightModuleName = name;
        await tick();
        document.getElementById(`clickgui-module-${encodeURIComponent(name)}`)?.focus();
    }

    function handleBrowserKeyDown(e: KeyboardEvent) {
        if (e.isComposing || e.altKey || e.ctrlKey || e.metaKey || filteredModules.length === 0) return;
        if (e.key === "ArrowDown" || e.key === "ArrowUp") {
            e.preventDefault();
            const step = e.key === "ArrowDown" ? 1 : -1;
            selectedIndex = (selectedIndex + step + filteredModules.length) % filteredModules.length;
            resultElements[selectedIndex]?.scrollIntoView({block: "nearest"});
        } else if (e.key === "Enter" && !e.repeat) {
            e.preventDefault();
            const selected = filteredModules[selectedIndex];
            if (!selected) return;
            if (e.shiftKey) void locateModule(selected.name);
            else void toggleModule(selected.name, !selected.enabled);
        }
    }

    async function toggleModule(name: string, enabled: boolean) {
        await setModuleEnabled(name, enabled);
        const mod = modules.find((m) => m.name === name);
        if (!mod) {
            return;
        }
        mod.enabled = enabled;
        filterModules(false);
    }

    function handleWindowClick(e: MouseEvent) {
        if (!searchContainerElement.contains(e.target as Node) && !hasFocus) {
            reset();
        }
    }

    function handleMouseOut() {
        hasFocus = false;
        if (!searchContainerElement.contains(document.activeElement)) reset();
    }

    function handleWindowKeyDown(e: KeyboardEvent) {
        if (e.defaultPrevented || e.isComposing || e.ctrlKey || e.metaKey || e.altKey
            || e.key.length !== 1 || document.activeElement !== document.body) {
            return;
        }

        if (autoFocus) {
            searchInputElement.focus();
        }
    }

    function applyValues(configurable: ConfigurableSetting) {
        autoFocus = configurable.value.find(v => v.name === "SearchBarAutoFocus")?.value as boolean ?? true;
    }

    onMount(async () => {
        const clickGuiSettings = await getModuleSettings("ClickGUI");
        applyValues(clickGuiSettings);

        if (autoFocus && document.activeElement === document.body) {
            searchInputElement.focus();
        }
    });

    listen("moduleToggle", (e: ModuleToggleEvent) => {
        const mod = modules.find((m) => m.name === e.moduleName);
        if (!mod) {
            return;
        }
        mod.enabled = e.enabled;

        // Refilter modules to update enabled state
        filterModules(false);
    });

    listen("clickGuiValueChange", (e: ClickGuiValueChangeEvent) => {
        applyValues(e.configurable);
    });
</script>

<svelte:window on:click={handleWindowClick} on:keydown={handleWindowKeyDown} on:contextmenu={handleWindowClick}/>

<!-- svelte-ignore a11y-no-static-element-interactions -->
<div
        class="search"
        class:has-results={query}
        class:has-focus={hasFocus}
        bind:this={searchContainerElement}
        on:mouseenter={() => hasFocus = true}
        on:mouseleave={handleMouseOut}
>
    <input
            type="text"
            class="search-input"
            placeholder="Search"
            aria-label="Search modules"
            aria-describedby="clickgui-search-help"
            spellcheck="false"
            bind:value={query}
            bind:this={searchInputElement}
            on:input={() => filterModules(true)}
            on:keydown={handleBrowserKeyDown}
            on:focusin={async () => await setTyping(true)}
            on:focusout={async () => await setTyping(false)}
    />

    <span class="a11y-description" id="clickgui-search-help">
        Use the arrow keys to select a result, Enter to toggle it, or Shift+Enter to locate it.
        Tab moves to the next control.
    </span>
    <span class="a11y-description" role="status" aria-live="polite">
        {#if query && filteredModules[selectedIndex]}
            {filteredModules[selectedIndex].name}, {selectedIndex + 1} of {filteredModules.length}
        {:else if query}
            No modules found
        {/if}
    </span>

    {#if query}
        <div class="results">
            {#if filteredModules.length > 0}
                {#each filteredModules as {name, enabled, aliases}, index (name)}
                    <button
                            type="button"
                            class="result"
                            aria-pressed={enabled}
                            class:enabled
                            on:click={() => toggleModule(name, !enabled)}
                            on:contextmenu|preventDefault={() => $highlightModuleName = name}
                            class:selected={selectedIndex === index}
                            bind:this={resultElements[index]}
                    >
                        <span class="module-name">
                            {$spaceSeperatedNames ? convertToSpacedString(name) : name}
                        </span>
                        <span class="aliases">
                            {#if aliases.length > 0}
                                (aka {aliases.map(name => $spaceSeperatedNames ? convertToSpacedString(name) : name).join(", ")})
                            {/if}
                        </span>
                    </button>
                {/each}
            {:else}
                <div class="placeholder">No modules found</div>
            {/if}
        </div>
    {/if}
</div>

<style lang="scss">

  .search {
    position: fixed;
    left: 50%;
    top: 70px;
    transform: translateX(-50%);
    background-color: var(--clickgui-search-background-color);
    width: min(600px, calc(100vw - 24px));
    border-radius: 30px;
    overflow: hidden;
    transition: ease border-radius 0.2s;
    box-shadow: 0 0 10px var(--clickgui-search-shadow-color);

    &.has-results {
      border-radius: 10px;
    }

    &:focus-within,
    &.has-focus {
      z-index: 9999999999;
    }
  }

  .results {
    border-top: solid 2px var(--clickgui-search-border-color);
    padding: 5px 25px;
    max-height: 250px;
    overflow: auto;

    .result {
      font: inherit;
      font-size: 16px;
      text-align: left;
      width: 100%;
      color: var(--clickgui-text-color);
      border: 0;
      background: transparent;
      padding: 10px 0;
      transition: ease padding-left 0.2s;
      cursor: pointer;
      display: grid;
      grid-template-columns: max-content 1fr max-content;

      .module-name {
        color: var(--clickgui-text-dimmed-color);
        transition: ease color 0.2s;
      }

      &.enabled {
        .module-name {
          color: var(--clickgui-search-enabled-color);
        }
      }

      .aliases {
        color: var(--clickgui-search-alias-color);
        margin-left: 10px;
      }

      &.selected {
        padding-left: 10px;
      }

      &:hover {
        color: var(--clickgui-text-color);

        &::after {
          content: "Right-click to locate";
          color: var(--clickgui-search-hint-color);
          font-size: 12px;
        }
      }
    }

    .placeholder {
      color: var(--clickgui-text-dimmed-color);
      font: inherit;
      font-size: 16px;
      text-align: left;
      width: 100%;
      color: var(--clickgui-text-color);
      border: 0;
      background: transparent;
      padding: 10px 0;
    }

    &::-webkit-scrollbar {
      width: 0;
    }
  }

  .search-input {
    padding: 15px 25px;
    background-color: transparent;
    border: none;
    font-family: "Inter", sans-serif;
    font-size: 16px;
    color: var(--clickgui-text-color);
    width: 100%;
  }
</style>
