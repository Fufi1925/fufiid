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
        if (seconds < 0.001) return "< 1 ms";
        if (seconds < 1) return `${number.format(Math.round(seconds * 1000))} ms`;
        if (seconds >= units[0][0] * 1000000) return "über 1 Mio. Jahre";
        const [size, single, plural] = units.find(([size]) => seconds >= size);
        const amount = Math.floor(seconds / size);
        return `etwa ${number.format(amount)} ${amount === 1 ? single : plural}`;
    }

    function shortRandomGuesses(password) {
        const alphabets = [
            [/[a-z]/, 26], [/[A-Z]/, 26], [/[0-9]/, 10],
            [/[!-/:-@\[-`{-~]/, 32], [/ /, 1], [/[^\x20-\x7e]/u, 100],
        ];
        const pool = alphabets.reduce((total, [pattern, size]) =>
            pattern.test(password) ? total + size : total, 0);
        return (pool ** Array.from(password).length + 1) / 2;
    }

    function update() {
        panel.hidden = !input.value;
        if (panel.hidden) return;
        const hints = Array.from(fields).flatMap(field => field.value.split(/[@.]/));
        const result = window.zxcvbn(input.value.slice(0, 100), hints);
        const score = Array.from(input.value).length < 15 ? Math.min(1, result.score) : result.score;
        panel.dataset.score = String(score);
        const strength = labels[score];
        if (label.textContent !== strength) label.textContent = strength;
        // For short unrecognized strings, size the search space by character class.
        // Keep the faster pattern estimate for common words, sequences and repeats.
        const shortRandom = input.value.length < 5
            && result.sequence.every(match => match.pattern === "bruteforce");
        const seconds = shortRandom ? shortRandomGuesses(input.value) / 10000
            : result.crack_times_seconds.offline_slow_hashing_1e4_per_second;
        time.textContent = `Knackzeit (geschätzt): ${duration(seconds)}`;
    }

    input.addEventListener("input", update);
    for (const field of fields) field.addEventListener("input", update);
    window.addEventListener("pageshow", update);
    update();
})();
