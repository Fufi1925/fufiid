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
    const avatarStatus = document.querySelector("[data-avatar-status]");
    avatarFile.addEventListener("change", () => {
        const file = avatarFile.files[0];
        avatarPreview.hidden = true;
        avatarPreview.removeAttribute("src");
        avatarFile.setCustomValidity("");
        if (avatarStatus) avatarStatus.textContent = "";
        if (!file) return;
        function rejectImage(message) {
            avatarFile.setCustomValidity(message);
            if (avatarStatus) avatarStatus.textContent = message;
        }
        if (file.size > 256000) {
            rejectImage("Das Bild ist zu groß. Wähle eine Datei bis 250 KiB.");
            return;
        }
        if (file.type && !file.type.startsWith("image/")) {
            rejectImage("Wähle eine Bilddatei.");
            return;
        }
        const reader = new FileReader();
        reader.addEventListener("load", () => {
            if (avatarFile.files[0] !== file) return;
            avatarPreview.onload = () => {
                if (avatarFile.files[0] !== file) return;
                if (avatarPreview.naturalWidth * avatarPreview.naturalHeight > 4000000) {
                    rejectImage("Das Bild darf höchstens 4 Megapixel groß sein.");
                    return;
                }
                avatarPreview.hidden = false;
                if (avatarStatus) avatarStatus.textContent = "Bild bereit zum Speichern.";
            };
            avatarPreview.onerror = () => {
                if (avatarFile.files[0] === file) rejectImage("Das Bild konnte nicht geöffnet werden.");
            };
            avatarPreview.src = reader.result;
        });
        reader.addEventListener("error", () => {
            if (avatarFile.files[0] === file) rejectImage("Die Datei konnte nicht gelesen werden.");
        });
        reader.readAsDataURL(file);
    });
}
