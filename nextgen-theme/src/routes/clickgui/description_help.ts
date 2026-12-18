import {writable} from "svelte/store";

interface HelpDescription {
    anchor: HTMLElement;
    text: string;
}

interface Trigger {
    text: string;
    hovered: boolean;
    focused: boolean;
    order: number;
}

const marker = "[data-clickgui-help]";
const triggers = new Map<HTMLElement, Trigger>();
let shown: HTMLElement | undefined;
let dismissed: HTMLElement | undefined;
let held = false;
let nextOrder = 0;
let nextId = 0;

const current = writable<HelpDescription | null>(null);
export const description = {subscribe: current.subscribe};

export function nextDescriptionId(): string {
    return `clickgui-help-${++nextId}`;
}

function refresh() {
    if (held && shown?.isConnected && triggers.get(shown)?.text) return;

    let best: HTMLElement | undefined;
    let bestOrder = -1;
    for (const [anchor, trigger] of triggers) {
        if ((trigger.focused || trigger.hovered)
            && trigger.order > bestOrder && anchor !== dismissed && anchor.isConnected) {
            best = anchor;
            bestOrder = trigger.order;
        }
    }
    shown = best;
    current.set(best ? {anchor: best, text: triggers.get(best)!.text} : null);
}

export function holdDescription(value: boolean) {
    held = value;
    if (!held) refresh();
}

export function dismissDescription() {
    if (!shown) return false;
    dismissed = shown;
    shown = undefined;
    held = false;
    current.set(null);
    return true;
}

export function describe(node: HTMLElement, text: string) {
    const trigger: Trigger = {text, hovered: false, focused: false, order: 0};
    let leave: number | undefined;

    function applyText(value: string) {
        trigger.text = value.trim();
        node.toggleAttribute("data-clickgui-help", Boolean(trigger.text));
        if (trigger.text) triggers.set(node, trigger);
        else triggers.delete(node);
        refresh();
    }

    function activate() {
        dismissed = undefined;
        trigger.order = ++nextOrder;
        refresh();
    }

    function onEnter() {
        window.clearTimeout(leave);
        trigger.hovered = true;
        activate();
    }

    function onLeave() {
        window.clearTimeout(leave);
        // Allow the pointer to cross the space between the control and its tooltip.
        leave = window.setTimeout(() => {
            trigger.hovered = false;
            refresh();
        }, 150);
    }

    function onFocus(event: FocusEvent) {
        if (!(event.target instanceof Element) || event.target.closest(marker) !== node) return;
        trigger.focused = true;
        activate();
    }

    function onBlur(event: FocusEvent) {
        if (event.relatedTarget instanceof Element && event.relatedTarget.closest(marker) === node) return;
        trigger.focused = false;
        refresh();
    }

    node.addEventListener("mouseenter", onEnter);
    node.addEventListener("mouseleave", onLeave);
    node.addEventListener("focusin", onFocus);
    node.addEventListener("focusout", onBlur);
    applyText(text);

    return {
        update: applyText,
        destroy() {
            window.clearTimeout(leave);
            node.removeEventListener("mouseenter", onEnter);
            node.removeEventListener("mouseleave", onLeave);
            node.removeEventListener("focusin", onFocus);
            node.removeEventListener("focusout", onBlur);
            triggers.delete(node);
            if (shown === node) {
                held = false;
                shown = undefined;
            }
            if (dismissed === node) dismissed = undefined;
            refresh();
        },
    };
}
