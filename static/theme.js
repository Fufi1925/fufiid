(() => {
  const root = document.documentElement;
  const key = "fufid-theme";
  try {
    if (localStorage.getItem(key) === "light") root.dataset.theme = "light";
  } catch {}
  document.addEventListener("DOMContentLoaded", () => {
    const button = document.querySelector("#theme-switch");
    if (!button) return;
    const update = () => button.setAttribute("aria-pressed", String(root.dataset.theme === "light"));
    update();
    button.hidden = false;
    button.addEventListener("click", () => {
      root.dataset.theme = root.dataset.theme === "light" ? "dark" : "light";
      update();
      try { localStorage.setItem(key, root.dataset.theme); } catch {}
    });
  });
})();
