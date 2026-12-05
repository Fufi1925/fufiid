(() => {
    const input = document.querySelector('input[name="password1"]');
    const panel = document.getElementById("password-strength");
    if (!input || !panel || typeof window.zxcvbn !== "function") return;

    const fields = input.form.querySelectorAll('[name="email"], [name="username"]');
    const label = document.getElementById("strength-label");
    const time = document.getElementById("strength-time");
    const labels = ["Sehr schwach", "Schwach", "Mittel", "Stark", "Sehr stark"];
    const number = new Intl.NumberFormat("de-DE");
    const units = [[31557600, "Jahr", "Jahre"], [86400, "Tag", "Tage"],
        [3600, "Stunde", "Stunden"], [60, "Minute", "Minuten"], [1, "Sekunde", "Sekunden"]];

    function duration(seconds) {
        if (seconds < 1) return "unter einer Sekunde";
        if (seconds >= units[0][0] * 1000000) return "über eine Million Jahre";
        const [size, single, plural] = units.find(([size]) => seconds >= size);
        const amount = Math.floor(seconds / size);
        return `etwa ${number.format(amount)} ${amount === 1 ? single : plural}`;
    }

    function update() {
        panel.hidden = !input.value;
        if (panel.hidden) return;
        const hints = Array.from(fields).flatMap(field => field.value.split(/[@.]/));
        const result = window.zxcvbn(input.value.slice(0, 100), hints);
        const score = Array.from(input.value).length < 15 ? Math.min(1, result.score) : result.score;
        panel.dataset.score = String(score);
        const strength = `Passwortstärke: ${labels[score]}`;
        if (label.textContent !== strength) label.textContent = strength;
        time.textContent = `Geschätzte Knackzeit: ${duration(result.crack_times_seconds.offline_slow_hashing_1e4_per_second)}.`;
    }

    input.addEventListener("input", update);
    for (const field of fields) field.addEventListener("input", update);
    window.addEventListener("pageshow", update);
    update();
})();
