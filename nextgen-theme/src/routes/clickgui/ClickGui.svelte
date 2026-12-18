<script lang="ts">
    import type {GroupedModules, Module} from "../../integration/types";
    import Panel from "./Panel.svelte";
    import Search from "./Search.svelte";
    import Description from "./Description.svelte";
    import {fade} from "svelte/transition";
    import {onMount} from "svelte";
    import {getModules} from "../../integration/rest";
    import {REST_BASE} from "../../integration/host";
    import {groupByCategory} from "../../integration/util";
    import {listen} from "../../integration/ws";
    import {gridSize, showGrid} from "./clickgui_store";
    import ScaledClickGuiContent from "./ScaledClickGuiContent.svelte";

    let categories = $state<GroupedModules>({});
    let modules = $state<Module[]>([]);
    let favoriteNames = $state<string[]>([]);
    let favoritesOnly = $state(false);
    let favoritesReady = $state(false);
    let favoritePending = $state(false);
    let favoriteError = $state("");
    let favoriteRequestId = 0;
    const favoritesUrl = `${REST_BASE}/api/v1/client/clickgui/favorites`;

    async function readFavoriteNames(response: Response): Promise<string[]> {
        if (!response.ok) throw new Error("Favorites request failed");
        const data: unknown = await response.json();
        if (!Array.isArray(data) || !data.every(name => typeof name === "string")) {
            throw new Error("Invalid favorites response");
        }
        return data;
    }

    async function refreshFavorites() {
        if (favoritePending) return;
        const requestId = ++favoriteRequestId;
        try {
            const names = await readFavoriteNames(await fetch(favoritesUrl, {cache: "no-store", headers: {"X-FDP-ClickGUI": "favorites"}}));
            if (requestId !== favoriteRequestId) return;
            favoriteNames = names;
            favoritesReady = true;
            favoriteError = "";
        } catch {
            if (requestId === favoriteRequestId && !favoritesReady) {
                favoriteError = "Couldn't load favorites.";
            }
        }
    }

    async function setFavorite(name: string, favorite: boolean): Promise<boolean> {
        if (!favoritesReady || favoritePending) return false;
        ++favoriteRequestId;
        favoritePending = true;
        favoriteError = "";
        try {
            favoriteNames = await readFavoriteNames(await fetch(favoritesUrl, {
                method: "POST",
                headers: {"Content-Type": "application/json", "X-FDP-ClickGUI": "favorites"},
                body: JSON.stringify({name, favorite})
            }));
            return true;
        } catch {
            favoriteError = "Couldn't save the favorite. Try again.";
            return false;
        } finally {
            favoritePending = false;
        }
    }

    async function refreshModules() {
        modules = await getModules();
        categories = groupByCategory(modules);
    }

    function refreshClickGui() {
        void refreshModules();
        void refreshFavorites();
    }

    onMount(refreshClickGui);
    listen("configurationChanged", refreshClickGui);
    listen("socketReady", refreshClickGui);

    function cloneModules(value: Module[]): Module[] {
        return JSON.parse(JSON.stringify(value));
    }
</script>

<ScaledClickGuiContent>
    <div
            class="clickgui"
            class:grid={$showGrid}
            style="background-size: {$gridSize}px {$gridSize}px;"
            transition:fade|global={{ duration: 200 }}
    >
        <Description/>
        <Search modules={cloneModules($state.snapshot(modules))}
                {favoriteNames} {favoritesOnly} {favoritesReady} {favoritePending} {favoriteError}
                onFavoritesOnlyChange={(enabled) => favoritesOnly = enabled}
                onFavoriteChange={setFavorite}/>

        <div class:hidden-by-favorites={favoritesOnly}>
            {#each Object.entries(categories) as [category, modules], panelIndex (category)}
                <Panel {category} {modules} {panelIndex} {favoriteNames} {favoritesReady} {favoritePending}
                       onFavoriteChange={setFavorite}/>
            {/each}
        </div>
    </div>
</ScaledClickGuiContent>

<style lang="scss">
  .hidden-by-favorites { display: none; }

  .clickgui {
    position: absolute;
    top: 0;
    right: 0;
    bottom: 0;
    left: 0;

    &.grid {
      background-image: linear-gradient(to right, var(--clickgui-grid-color) 1px, transparent 1px),
      linear-gradient(to bottom, var(--clickgui-grid-color) 1px, transparent 1px);
    }
  }
</style>
