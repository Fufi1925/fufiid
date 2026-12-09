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
    ["mfa_webauthn_reauthenticate", "Passkey wird geprüft …"],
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
    if (busy && pendingForm) {
        event.preventDefault();
        return;
    }
    if (busy) clearProgress();
    showProgress("Wird geladen …");
});

window.addEventListener("pageshow", clearProgress);
window.addEventListener("pagehide", clearProgress);
const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
const motionStyles = getComputedStyle(document.documentElement);
const settle = motionStyles.getPropertyValue("--motion-settle").trim();
const exit = motionStyles.getPropertyValue("--motion-exit").trim();

// The installed Android app injects Fuffel after the page loads.
const messageStack = document.querySelector(".app-messages");
const signInMessage = document.querySelector("[data-app-signin]");
let cloud;
let cloudFlight;
let cloudLift = 0;
let cloudFrame;

function placeCloud() {
    const host = document.getElementById("fuff-login-cloud");
    if (!host) return;
    if (host !== cloud) {
        cloud = host;
        cloudLift = 0;
        if (signInMessage && cloud.shadowRoot) {
            // Keep the installed companion's celebration pose and use the sheet for its text.
            const captionStyle = new CSSStyleSheet();
            captionStyle.replaceSync(".caption {display:none!important}");
            const root = cloud.shadowRoot;
            root.adoptedStyleSheets = [...root.adoptedStyleSheets, captionStyle];
        }
    }

    const viewportHeight = document.documentElement.clientHeight;
    const baseBottom = parseFloat(getComputedStyle(cloud).bottom);
    if (!Number.isFinite(baseBottom)) return;
    let lift = 0;
    for (const sheet of [progress, messageStack]) {
        if (!sheet || sheet.hidden || !sheet.offsetHeight) continue;
        const sheetBottom = parseFloat(getComputedStyle(sheet).bottom);
        if (Number.isFinite(sheetBottom)) {
            lift = Math.max(lift, sheetBottom + sheet.offsetHeight - baseBottom + 18);
        }
    }
    const available = Math.max(0, viewportHeight - baseBottom - cloud.offsetHeight - 8);
    lift = Math.min(available, Math.ceil(lift));
    if (lift === cloudLift) return;

    const from = getComputedStyle(cloud).translate;
    const previousLift = cloudLift;
    cloudLift = lift;
    cloudFlight?.cancel();
    cloud.style.translate = `0 ${-lift}px`;
    if (reducedMotion.matches || !cloud.offsetHeight) return;

    const frames = [{translate:from === "none" ? "0 0" : from}];
    if (!lift) {
        frames.push({translate:`-16px ${-previousLift * .45}px`, offset:.52});
    } else {
        frames.push({translate:`-6px ${-lift * .7}px`, offset:.58});
    }
    frames.push({translate:cloud.style.translate});
    cloudFlight = cloud.animate(frames, {duration:lift ? 260 : 340, easing:settle});
}

function scheduleCloud() {
    cancelAnimationFrame(cloudFrame);
    cloudFrame = requestAnimationFrame(placeCloud);
}

const feedbackSize = new ResizeObserver(scheduleCloud);
feedbackSize.observe(progress);
if (messageStack) feedbackSize.observe(messageStack);
const companionArrival = new MutationObserver(scheduleCloud);
companionArrival.observe(document.body, {childList:true});
window.addEventListener("resize", scheduleCloud);
window.addEventListener("pageshow", scheduleCloud);
reducedMotion.addEventListener("change", () => {
    if (reducedMotion.matches) cloudFlight?.cancel();
    scheduleCloud();
});
scheduleCloud();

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
        card.animate([{transform:"translateY(0)",opacity:1}, {transform:"translateY(10px)",opacity:0}],
            {duration:140,easing:exit, fill:"forwards"}).finished.then(() => card.remove(), () => card.remove());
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
        const button = event.target.closest('button[data-confirm-title], .email-management button[name="action_remove"]');
        if (!button || !button.form || event.defaultPrevented) return;
        const description = button.dataset.confirmDescription || button.form.dataset.emailLabel;
        if (!description) return;
        event.preventDefault();
        event.stopImmediatePropagation();
        if (busy || confirmDialog.open || !button.form.reportValidity()) return;
        confirmDialog.querySelector("h2").textContent = button.dataset.confirmTitle || "E-Mail-Adresse entfernen?";
        confirmDialog.querySelector("p").textContent = description;
        acceptDialog.textContent = button.dataset.confirmTitle
            ? (button.querySelector("strong") || button).textContent.trim()
            : "Entfernen";
        acceptDialog.classList.toggle("destructive-action", button.hasAttribute("data-confirm-title"));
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
    let current = tabs.findIndex(tab => tab.hasAttribute("aria-current"));
    let pending;
    let finishMotion;
    let lockLabel;

    function slide(element, from, to, duration) {
        return element.animate(
            [{transform:"translateX(" + from + ")"}, {transform:"translateX(" + to + ")"}],
            {duration,easing:settle,fill:"both"}
        );
    }

    async function switchTab(url, target, push) {
        pending?.abort();
        const request = new AbortController();
        pending = request;
        tabBar.querySelector("[data-tab-pending]")?.removeAttribute("data-tab-pending");
        tabs[target].setAttribute("data-tab-pending", "");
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
            const duration = skipped ? 310 : 235;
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
            if (pending === request) {
                pending = null;
                tabs[target].removeAttribute("data-tab-pending");
            }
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
                tabBar.querySelector("[data-tab-pending]")?.removeAttribute("data-tab-pending");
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
    reducedMotion.addEventListener("change", () => {
        if (reducedMotion.matches) finishMotion?.();
    });
    window.addEventListener("pagehide", () => {
        const request = pending;
        pending = null;
        request?.abort();
        tabBar.querySelector("[data-tab-pending]")?.removeAttribute("data-tab-pending");
        finishMotion?.();
    });
}
