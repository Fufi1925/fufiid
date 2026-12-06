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
document.querySelectorAll("[data-dismiss-message]").forEach(button => {
    button.hidden = false;
    button.addEventListener("click", () => button.closest(".app-message").remove());
});
