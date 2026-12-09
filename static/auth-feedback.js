for (const form of document.querySelectorAll("[data-auth-feedback]")) {
    const fields = Array.from(form.querySelectorAll("input:not([type=hidden]):not([type=checkbox])"));
    const marked = new Set(fields.filter(field => field.getAttribute("aria-invalid") === "true"));
    if (form.hasAttribute("data-login-feedback") && form.querySelector(".errorlist.nonfield")) {
        // The server intentionally does not identify which credential was wrong.
        for (const field of fields) marked.add(field);
    }

    function mark(field) {
        field.setAttribute("aria-invalid", "true");
    }

    function shake() {
        if (form.classList.contains("auth-error-motion")) return;
        form.classList.add("auth-error-motion");
        window.setTimeout(() => form.classList.remove("auth-error-motion"), 450);
    }

    for (const field of marked) mark(field);
    if (form.querySelector(".errorlist")) shake();
    form.addEventListener("invalid", event => {
        mark(event.target);
        shake();
    }, true);
    form.addEventListener("input", event => {
        if (fields.includes(event.target) && event.target.validity.valid) {
            event.target.removeAttribute("aria-invalid");
        }
    });
}


for (const toggle of document.querySelectorAll("[data-password-visibility]")) {
    const field = document.getElementById(toggle.getAttribute("aria-controls"));
    if (!(field instanceof HTMLInputElement)) continue;
    toggle.hidden = false;
    toggle.addEventListener("click", () => {
        const show = field.type === "password";
        field.type = show ? "text" : "password";
        toggle.setAttribute("aria-pressed", String(show));
    });
    field.form.addEventListener("focusout", event => {
        if (field.parentElement.contains(event.relatedTarget)) return;
        field.type = "password";
        toggle.setAttribute("aria-pressed", "false");
    });
}
