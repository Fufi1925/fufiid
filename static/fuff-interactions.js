const progress = document.querySelector("[data-app-progress]");
const progressCopy = progress.querySelector("[data-progress-copy]");
let pendingForm = null;
let pendingButton = null;
let busy = false;
let progressTimer;
let recoveryTimer;

function clearProgress() {
    clearTimeout(progressTimer);
    clearTimeout(recoveryTimer);
    progress.hidden = true;
    progressCopy.textContent = "";
    pendingForm?.removeAttribute("aria-busy");
    pendingButton?.removeAttribute("aria-disabled");
    pendingButton?.classList.remove("app-action-pending");
    pendingForm = pendingButton = null;
    busy = false;
}

function showProgress(message) {
    clearTimeout(progressTimer);
    clearTimeout(recoveryTimer);
    progressTimer = setTimeout(() => {
        progress.hidden = false;
        progressCopy.textContent = message;
    }, 140);
    recoveryTimer = setTimeout(clearProgress, 15000);
}

document.addEventListener("submit", event => {
    if (event.defaultPrevented) return;
    const form = event.target;
    const button = event.submitter;
    const method = (button?.getAttribute("formmethod") || form.method).toLowerCase();
    const target = button?.getAttribute("formtarget") || form.target;
    if (method === "dialog" || (target && target !== "_self")) return;
    if (busy) {
        event.preventDefault();
        return;
    }
    busy = true;
    pendingForm = form;
    pendingButton = button;
    form.setAttribute("aria-busy", "true");
    // Preserve the submitter's name and value for Django.
    button?.setAttribute("aria-disabled", "true");
    button?.classList.add("app-action-pending");
    showProgress(button?.dataset.pending || form.dataset.pending
        || (method === "get" ? "Wird geladen …" : "Wird verarbeitet …"));
});

const passkeyActions = new Map([
    ["passkey_login", "Passkey-Anmeldung wird vorbereitet …"],
    ["mfa_webauthn_authenticate", "Passkey wird geprüft …"],
    ["mfa_webauthn_add", "Passkey wird eingerichtet …"],
    ["mfa_webauthn_signup", "Passkey-Anmeldung wird vorbereitet …"],
]);
document.addEventListener("click", event => {
    const button = event.target.closest("button[id]");
    if (!button || !passkeyActions.has(button.id)) return;
    if (busy) {
        event.preventDefault();
        event.stopImmediatePropagation();
        return;
    }
    busy = true;
    pendingButton = button;
    button.setAttribute("aria-disabled", "true");
    button.classList.add("app-action-pending");
    showProgress(passkeyActions.get(button.id));
}, true);
document.addEventListener("allauth.error", clearProgress);

document.addEventListener("click", event => {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey
            || event.altKey || event.shiftKey) return;
    const link = event.target.closest("a[href]");
    if (!link || link.hasAttribute("download") || (link.target && link.target !== "_self")
            || link.origin !== location.origin || link.pathname.startsWith("/android/")
            || link.getAttribute("href").startsWith("#") || link.href === location.href) return;
    if (busy) {
        event.preventDefault();
        return;
    }
    showProgress("Wird geladen …");
});

window.addEventListener("pageshow", clearProgress);
window.addEventListener("pagehide", clearProgress);
const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");

document.querySelectorAll(".app-message").forEach(card => {
    const button = card.querySelector("[data-dismiss-message]");
    let timer;
    function dismiss() {
        clearTimeout(timer);
        if (reducedMotion.matches || typeof card.animate !== "function") {
            card.remove();
            return;
        }
        if (card.classList.contains("app-message-exit")) return;
        card.classList.add("app-message-exit");
        card.animate([{transform:"translateY(0)",opacity:1}, {transform:"translateY(32px)",opacity:0}],
            {duration:280,easing:"cubic-bezier(.45,0,.8,.45)", fill:"forwards"}).finished.then(() => card.remove(), () => card.remove());
    }
    function schedule() {
        clearTimeout(timer);
        if (card.dataset.messageLevel === "success" && !card.matches(":hover, :focus-within")) {
            timer = setTimeout(dismiss, 5000);
        }
    }
    button.hidden = false;
    button.addEventListener("click", dismiss);
    card.addEventListener("pointerenter", () => clearTimeout(timer));
    card.addEventListener("pointerleave", schedule);
    card.addEventListener("focusin", () => clearTimeout(timer));
    card.addEventListener("focusout", () => requestAnimationFrame(schedule));
    schedule();
});

const confirmDialog = document.querySelector("[data-app-dialog]");
const cancelDialog = confirmDialog.querySelector("[data-dialog-cancel]");
const acceptDialog = confirmDialog.querySelector("[data-dialog-confirm]");
let confirmedAction;
if (typeof confirmDialog.showModal === "function") {
    document.addEventListener("click", event => {
        const button = event.target.closest('.email-management button[name="action_remove"]');
        if (!button || !button.form || event.defaultPrevented) return;
        event.preventDefault();
        event.stopImmediatePropagation();
        if (busy || confirmDialog.open || !button.form.reportValidity()) return;
        const selected = button.form.querySelector('input[name="email"]:checked');
        if (!selected) return;
        confirmDialog.querySelector("h2").textContent = "E-Mail-Adresse entfernen?";
        confirmDialog.querySelector("p").textContent = selected.value;
        confirmedAction = button;
        confirmDialog.showModal();
        cancelDialog.focus();
    }, true);
    cancelDialog.addEventListener("click", () => confirmDialog.close());
    acceptDialog.addEventListener("click", () => {
        const action = confirmedAction;
        confirmedAction = null;
        confirmDialog.close();
        action?.form.requestSubmit(action);
    });
    confirmDialog.addEventListener("close", () => {
        confirmedAction?.focus();
        confirmedAction = null;
    });
}

document.addEventListener("click", async event => {
    const button = event.target.closest("button[data-copy]");
    if (!button) return;
    const status = button.closest("[data-tab-page]")?.querySelector("[data-copy-status]");
    if (!status) return;
    try {
        await navigator.clipboard.writeText(button.dataset.copy);
        status.textContent = "Kopiert.";
    } catch {
        const range = document.createRange();
        range.selectNodeContents(button.previousElementSibling);
        const selection = window.getSelection();
        selection.removeAllRanges();
        selection.addRange(range);
        status.textContent = "Markiert. Wähle im Textmenü „Kopieren“.";
    }
});

const tabBar = document.querySelector(".appnav");
let tabPage = document.querySelector("[data-tab-page]");
if (tabBar && tabPage) {
    const tabs = Array.from(tabBar.querySelectorAll("a"));
    const indicator = tabBar.querySelector(".appnav-indicator");
    const main = tabPage.closest("main");
    const curve = "cubic-bezier(.22,1,.36,1)";
    let current = tabs.findIndex(tab => tab.hasAttribute("aria-current"));
    let pending;
    let finishMotion;
    let lockLabel;

    function slide(element, from, to, duration) {
        return element.animate(
            [{transform:"translateX(" + from + ")"}, {transform:"translateX(" + to + ")"}],
            {duration,easing:curve,fill:"both"}
        );
    }

    async function switchTab(url, target, push) {
        pending?.abort();
        const request = new AbortController();
        pending = request;
        showProgress("Wird geladen …");
        const timeout = setTimeout(() => request.abort("timeout"), 5000);
        try {
            const response = await fetch(url, {signal:request.signal, credentials:"same-origin", cache:"no-store"});
            if (response.redirected || !response.ok) throw new Error("Tab unavailable");
            const next = new DOMParser().parseFromString(await response.text(), "text/html");
            const body = next.querySelector("[data-tab-page]");
            const header = next.querySelector(".appbar");
            if (!body || !header) throw new Error("Tab content missing");
            if (pending !== request) return;
            if (busy) return;

            const previous = current;
            finishMotion?.();
            clearProgress();
            lockLabel = tabPage.querySelector("[data-lock-state]")?.textContent || lockLabel;
            const nextLockLabel = body.querySelector("[data-lock-state]");
            if (nextLockLabel && lockLabel) nextLockLabel.textContent = lockLabel;
            const profile = document.querySelector("[data-tab-profile]") || next.querySelector("[data-tab-profile]");
            // Use the server-rendered page and form actions at their actual URL.
            if (push) history.pushState({fuffTab:true}, "", url);
            else history.replaceState({fuffTab:true}, "", url);

            const old = tabPage;
            const currentScroll = scrollY;
            const oldHeight = old.getBoundingClientRect().height;
            tabPage = document.importNode(body, true);
            old.after(tabPage);
            document.querySelector(".appbar").replaceWith(document.importNode(header, true));
            document.title = next.title;
            tabs[previous]?.removeAttribute("aria-current");
            tabs[target].setAttribute("aria-current", "page");
            current = target;

            if (reducedMotion.matches || typeof tabPage.animate !== "function" || previous === target) {
                old.remove();
                window.scrollTo(0, 0);
                return;
            }

            const direction = Math.sign(target - previous);
            const skipped = Math.abs(target - previous) > 1 && profile;
            const width = document.documentElement.clientWidth;
            const distance = direction * width;
            const steps = skipped ? 2 : 1;
            const duration = skipped ? 470 : 290;
            const panel = old.parentElement;
            const originalMinHeight = panel.style.minHeight;
            panel.style.minHeight = Math.max(oldHeight, tabPage.offsetHeight) + "px";
            main.classList.add("tab-page-moving");

            old.classList.add("tab-page-preview");
            old.inert = true;
            old.setAttribute("aria-hidden", "true");
            if (currentScroll) old.style.top = -currentScroll + "px";
            window.scrollTo(0, 0);

            const animations = [
                slide(old, "0px", -steps * distance + "px", duration),
                slide(tabPage, steps * distance + "px", "0px", duration),
                slide(indicator, previous * 100 + "%", target * 100 + "%", duration)
            ];
            let preview;
            if (skipped) {
                preview = document.createElement("div");
                preview.className = "tab-page-preview account-body";
                preview.inert = true;
                preview.setAttribute("aria-hidden", "true");
                preview.append(profile.content.cloneNode(true));
                tabPage.before(preview);
                animations.push(slide(preview, distance + "px", -distance + "px", duration));
            }
            const cleanup = () => {
                if (finishMotion !== cleanup) return;
                finishMotion = null;
                animations.forEach(animation => animation.cancel());
                old.remove();
                preview?.remove();
                panel.style.minHeight = originalMinHeight;
                main.classList.remove("tab-page-moving");
            };
            finishMotion = cleanup;
            animations[1].finished.then(cleanup, cleanup);
        } catch {
            if (pending !== request) return;
            clearProgress();
            if (push) location.assign(url);
            else location.reload();
        } finally {
            clearTimeout(timeout);
            if (pending === request) pending = null;
        }
    }

    // Only the three read-only landing routes use animated navigation.
    if (!location.search && !location.hash && tabs[current]?.href === location.href) {
        history.replaceState({fuffTab:true}, "", location.href);
        tabBar.addEventListener("click", event => {
            if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey
                    || event.altKey || event.shiftKey || busy) return;
            const link = event.target.closest("a");
            const target = tabs.indexOf(link);
            if (target < 0) return;
            event.preventDefault();
            if (target === current) {
                const request = pending;
                pending = null;
                request?.abort();
                clearProgress();
                return;
            }
            switchTab(link.href, target, true);
        });
        window.addEventListener("popstate", event => {
            const target = tabs.findIndex(tab => tab.href === location.href);
            if (event.state?.fuffTab && target >= 0) switchTab(location.href, target, false);
        });
    }
    window.addEventListener("pagehide", () => {
        const request = pending;
        pending = null;
        request?.abort();
        finishMotion?.();
    });
}

const addEmailForm = document.querySelector('.email-management button[name="action_add"]')?.form;
const addEmailHeading = addEmailForm?.previousElementSibling;
if (addEmailHeading?.tagName === "H2" && typeof confirmDialog.showModal === "function") {
    const addEmailDialog = document.createElement("dialog");
    addEmailDialog.className = "app-dialog";
    addEmailHeading.id = "app-add-email-title";
    addEmailDialog.setAttribute("aria-labelledby", addEmailHeading.id);

    const open = document.createElement("button");
    open.type = "button";
    open.className = "email-dialog-open";
    open.textContent = addEmailHeading.textContent.trim();
    addEmailHeading.before(open, addEmailDialog);
    addEmailDialog.append(addEmailHeading, addEmailForm);

    const cancel = document.createElement("button");
    cancel.type = "button";
    cancel.className = "email-dialog-open";
    cancel.textContent = "Abbrechen";
    addEmailDialog.append(cancel);
    const email = addEmailForm.querySelector('input[type="email"]');
    open.addEventListener("click", () => {
        if (busy) return;
        addEmailDialog.showModal();
        email?.focus();
    });
    cancel.addEventListener("click", () => addEmailDialog.close());
    addEmailDialog.addEventListener("close", () => open.focus());
    if (addEmailForm.querySelector(".errorlist")) addEmailDialog.showModal();
}
