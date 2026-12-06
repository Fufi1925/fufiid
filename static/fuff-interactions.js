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

const tabBar = document.querySelector(".appnav");
const activeTab = tabBar?.querySelector('[aria-current="page"]');
if (activeTab) {
    const indicator = tabBar.querySelector(".appnav-indicator");
    const tabs = Array.from(tabBar.querySelectorAll("a"));
    const current = tabs.indexOf(activeTab);
    const offset = index => index * 100 + "%";
    let previous = current;
    try {
        const stored = sessionStorage.getItem("fuff-id-active-tab");
        if (stored !== null && /^[0-2]$/.test(stored)) previous = Number(stored);
        sessionStorage.setItem("fuff-id-active-tab", String(current));
    } catch { /* Tab navigation still works if storage is unavailable. */ }
    if (previous !== current && !reducedMotion.matches && typeof indicator.animate === "function") {
        indicator.animate(
            [{transform:"translateX(" + offset(previous) + ")"}, {transform:"translateX(" + offset(current) + ")"}],
            {duration:370,easing:"cubic-bezier(.22,1,.36,1)"}
        );
    }
    window.addEventListener("pageshow", event => {
        if (!event.persisted) return;
        try {
            sessionStorage.setItem("fuff-id-active-tab", String(current));
        } catch { /* Storage is optional. */ }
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
