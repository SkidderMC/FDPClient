<script lang="ts">
    import type {ConfigurableSetting, Module} from "../../integration/types";
    import {getModuleSettings, setModuleEnabled, setTyping} from "../../integration/rest";
    import {listen} from "../../integration/ws";
    import type {ClickGuiValueChangeEvent, ModuleToggleEvent} from "../../integration/events";
    import {highlightModuleName} from "./clickgui_store";
    import {onMount, tick} from "svelte";
    import {convertToSpacedString, spaceSeperatedNames} from "../../theme/theme_config";

    export let modules: Module[];
    export let favoriteNames: string[] = [];
    export let favoritesOnly = false;
    export let favoritesReady = false;
    export let favoritePending = false;
    export let favoriteError = "";
    export let onFavoritesOnlyChange: (enabled: boolean) => void;
    export let onFavoriteChange: (name: string, favorite: boolean) => Promise<boolean>;

    let resultElements: HTMLElement[] = [];
    let searchContainerElement: HTMLElement;
    let autoFocus: boolean = true
    let searchInputElement: HTMLInputElement;
    let query = "";
    let favoritesButton: HTMLButtonElement;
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

    $: showResults = favoritesOnly || query.trim().length > 0;
    $: filteredModules = filterModules(searchableModules, query, favoritesOnly, favoriteNames);
    $: clampSelection(filteredModules.length);

    function reset() {
        query = "";
        selectedIndex = 0;
        $highlightModuleName = null;
    }

    function filterModules(
        source: SearchableModule[], text: string, onlyFavorites: boolean, names: string[],
    ): Module[] {
        const pureQuery = text.trim().toLowerCase().replace(/ /g, "");
        if (!pureQuery && !onlyFavorites) return [];
        return source.filter(({raw, lowerName, lowerAliases}) =>
            (!onlyFavorites || names.includes(raw.name)) &&
            (!pureQuery || lowerName.includes(pureQuery) || lowerAliases.some(alias => alias.includes(pureQuery))))
            .map(({raw}) => raw);
    }

    function clampSelection(length: number) {
        selectedIndex = Math.min(selectedIndex, Math.max(0, length - 1));
    }

    function toggleFavorites() {
        if (!favoritesReady) return;
        selectedIndex = 0;
        onFavoritesOnlyChange(!favoritesOnly);
    }

    async function toggleFavorite(name: string, source: HTMLButtonElement) {
        if (!favoritesReady || favoritePending) return;
        const favorite = favoriteNames.includes(name);
        const focusWouldDisappear = favoritesOnly && favorite && document.activeElement === source;
        if (!await onFavoriteChange(name, !favorite) || !focusWouldDisappear) return;
        await tick();
        if (document.activeElement === document.body || document.activeElement === source) {
            favoritesButton.focus();
        }
    }

    async function locateModule(name: string) {
        if (favoritesOnly) onFavoritesOnlyChange(false);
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
        modules = modules;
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

        modules = modules;
    });

    listen("clickGuiValueChange", (e: ClickGuiValueChangeEvent) => {
        applyValues(e.configurable);
    });
</script>

<svelte:window on:click={handleWindowClick} on:keydown={handleWindowKeyDown} on:contextmenu={handleWindowClick}/>

<!-- svelte-ignore a11y-no-static-element-interactions -->
<div
        class="search"
        class:search-open={showResults}
        class:search-raised={hasFocus}
        bind:this={searchContainerElement}
        on:mouseenter={() => hasFocus = true}
        on:mouseleave={handleMouseOut}
>
    <div class="search-bar">
        <input
                type="text"
                class="search-input"
                placeholder={favoritesOnly ? "Search favorites" : "Search"}
                aria-label={favoritesOnly ? "Search favorite modules" : "Search modules"}
                aria-describedby="clickgui-search-help"
                spellcheck="false"
                bind:value={query}
                bind:this={searchInputElement}
                on:input={() => selectedIndex = 0}
                on:keydown={handleBrowserKeyDown}
                on:focusin={async () => await setTyping(true)}
                on:focusout={async () => await setTyping(false)}
        />
        <button type="button" class="favorites-filter" aria-pressed={favoritesOnly}
                bind:this={favoritesButton} disabled={!favoritesReady} on:click={toggleFavorites}>
            <span aria-hidden="true">★</span> Favorites
        </button>
    </div>
    {#if favoriteError}
        <div class="favorite-error" role="status">{favoriteError}</div>
    {/if}

    <span class="a11y-description" id="clickgui-search-help">
        Use the arrow keys to select a result, Enter to toggle it, or Shift+Enter to locate it.
        Tab moves to the next control.
    </span>
    <span class="a11y-description" role="status" aria-live="polite">
        {#if showResults && filteredModules[selectedIndex]}
            {filteredModules[selectedIndex].name}, {selectedIndex + 1} of {filteredModules.length}
        {:else if showResults}
            No modules found
        {/if}
    </span>

    {#if showResults}
        <div class="results">
            {#if filteredModules.length > 0}
                {#each filteredModules as {name, enabled, aliases}, index (name)}
                    <div class="result-row">
                        <button
                                type="button"
                                class="result"
                                aria-pressed={enabled}
                                class:result-enabled={enabled}
                                title="Right-click to locate"
                                on:click={() => toggleModule(name, !enabled)}
                                on:contextmenu|preventDefault={() => void locateModule(name)}
                                class:result-selected={selectedIndex === index}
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
                        <button type="button" class="result-star"
                                aria-label={`Favorite ${name}`} aria-pressed={favoriteNames.includes(name)}
                                aria-disabled={favoritePending} disabled={!favoritesReady}
                                on:click={(event) => toggleFavorite(name, event.currentTarget)}>
                            <span aria-hidden="true">{favoriteNames.includes(name) ? "★" : "☆"}</span>
                        </button>
                    </div>
                {/each}
            {:else}
                <div class="placeholder">
                    {favoritesOnly && favoriteNames.length === 0
                        ? "No favorites yet. Use the star next to a module to save it."
                        : "No modules found"}
                </div>
            {/if}
        </div>
    {/if}
</div>

<style>
  /* The bundled CEF75 cannot parse :where() or color-mix(). Keep these selectors
     flat and the critical surface colors concrete. */
  .search {
    position: fixed;
    left: 50%;
    top: 70px;
    transform: translateX(-50%);
    width: calc(100% - 24px);
    max-width: 410px;
    box-sizing: border-box;
    color: #eef1f6;
    background-color: #161c27;
    border-radius: 24px;
    overflow: hidden;
    transition: border-radius 0.15s ease;
    box-shadow: 0 4px 16px rgba(0, 0, 0, 0.55);
  }

  .search-open { border-radius: 12px; }
  .search:focus-within,
  .search-raised { z-index: 9999999999; }

  .search-bar,
  .result-row {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: center;
  }

  .favorites-filter,
  .result-star,
  .result {
    -webkit-appearance: none;
    appearance: none;
    box-sizing: border-box;
    font: inherit;
    color: #eef1f6;
    border: 0;
    background-image: none;
    box-shadow: none;
    cursor: pointer;
  }

  .favorites-filter {
    padding: 6px 10px;
    margin-right: 12px;
    border: 1px solid #51617b;
    border-radius: 16px;
    white-space: nowrap;
    background-color: #283449;
  }

  .favorites-filter:hover { background-color: #364764; }

  .result-row {
    gap: 5px;
    margin: 4px 0;
  }

  .result {
    display: grid;
    grid-template-columns: minmax(0, max-content) minmax(0, 1fr);
    align-items: baseline;
    gap: 8px;
    width: 100%;
    min-width: 0;
    padding: 9px 10px;
    border-radius: 5px;
    text-align: left;
    font-size: 14px;
    background-color: #232b38;
  }

  .result-selected,
  .result:hover,
  .result:focus { background-color: #34445d; }
  .result-enabled { color: #c2daff; }

  .module-name,
  .aliases {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .aliases { color: #b9c4d8; }

  .result-star {
    align-self: stretch;
    min-width: 34px;
    padding: 0 6px;
    border-radius: 5px;
    font-size: 16px;
    background-color: #2c394e;
  }

  .result-star:hover { background-color: #405573; }

  .favorites-filter[aria-pressed="true"],
  .result-star[aria-pressed="true"] {
    color: #d2e3ff;
    background-color: #324c73;
  }

  .favorites-filter:focus,
  .result-star:focus,
  .result:focus {
    outline: 2px solid #9fc5ff;
    outline-offset: -2px;
  }

  .favorites-filter:disabled,
  .result-star:disabled {
    opacity: 0.55;
    cursor: default;
  }

  .favorite-error {
    padding: 0 15px 8px;
    color: #eef1f6;
    font-size: 12px;
  }

  .results {
    border-top: 1px solid #47546a;
    padding: 5px 12px;
    max-height: 250px;
    overflow: auto;
  }

  .placeholder {
    color: #bec8da;
    font-size: 14px;
    padding: 10px 3px;
  }

  .search-input {
    box-sizing: border-box;
    min-width: 0;
    width: 100%;
    padding: 15px 16px;
    background-color: transparent;
    border: 0;
    font: 16px "Inter", sans-serif;
    color: #eef1f6;
  }

  .search-input::placeholder { color: #aebad0; }
  .search-input:focus { outline: 2px solid #9fc5ff; outline-offset: -2px; }
</style>
