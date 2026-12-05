const copyButton = document.getElementById("copy-setup-secret");
copyButton?.addEventListener("click", async () => {
    const field = document.getElementById("setup-secret");
    const status = document.getElementById("copy-setup-status");
    try {
        try {
            await navigator.clipboard.writeText(field.value);
        } catch {
            field.focus();
            field.select();
            if (!document.execCommand("copy")) throw new Error("Copy unavailable");
        }
        status.textContent = "Schlüssel kopiert.";
    } catch {
        field.focus();
        field.select();
        status.textContent = "Schlüssel markiert. Wähle im Textmenü „Kopieren“.";
    }
});
