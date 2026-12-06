const recoveryView = document.querySelector("[data-recovery-reveal]");
const recoveryDownload = recoveryView.querySelector("[data-recovery-download]");
const recoveryStatus = recoveryView.querySelector("[data-recovery-status]");
recoveryDownload.addEventListener("click", () => {
    const codes = Array.from(recoveryView.querySelectorAll("code"), node => node.textContent);
    if (!codes.length) return;
    if (window.FuffRecoveryFile) {
        window.FuffRecoveryFile.postMessage(codes.join("\n"));
        return;
    }
    const text = [
        "Fuff ID · Wiederherstellungscodes",
        "PRIVATE — NICHT TEILEN / DO NOT SHARE",
        "Jeder Code gilt einmal. Neue Codes ersetzen alle bisherigen.",
        "",
        ...codes,
        "",
    ].join("\n");
    const url = URL.createObjectURL(new Blob([text], {type:"text/plain;charset=utf-8"}));
    const download = document.createElement("a");
    download.href = url;
    download.download = "Fuff-ID-Wiederherstellungscodes.txt";
    download.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    recoveryStatus.textContent = "Textdatei zum Download bereit.";
});
window.addEventListener("pagehide", () => {
    recoveryView.querySelector(".recovery-code-list").replaceChildren();
    recoveryDownload.disabled = true;
});
window.addEventListener("pageshow", event => {
    if (event.persisted) location.replace("../");
});
