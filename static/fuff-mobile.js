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

const copyStatus = document.querySelector("[data-copy-status]");
document.querySelectorAll("[data-copy]").forEach((button) => {
    button.hidden = false;
    button.addEventListener("click", async () => {
        try {
            await navigator.clipboard.writeText(button.dataset.copy);
            copyStatus.textContent = "Kopiert.";
        } catch {
            const range = document.createRange();
            range.selectNodeContents(button.previousElementSibling);
            const selection = window.getSelection();
            selection.removeAllRanges();
            selection.addRange(range);
            copyStatus.textContent = "Markiert. Wähle im Textmenü „Kopieren“.";
        }
    });
});

const avatarFile = document.getElementById("id_picture");
const avatarPreview = document.querySelector("[data-avatar-preview]");
if (avatarFile && avatarPreview) {
    avatarFile.addEventListener("change", () => {
        const file = avatarFile.files[0];
        avatarPreview.hidden = true;
        avatarPreview.removeAttribute("src");
        if (!file || file.size > 256000 || !file.type.startsWith("image/")) return;
        const reader = new FileReader();
        reader.addEventListener("load", () => {
            if (avatarFile.files[0] !== file) return;
            avatarPreview.src = reader.result;
            avatarPreview.hidden = false;
        });
        reader.readAsDataURL(file);
    });
}
