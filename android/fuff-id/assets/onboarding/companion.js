(() => {
    if (document.getElementById('fuff-login-cloud')) return;
    const celebrate = CELEBRATE_LOGIN && !!document.querySelector('.identity, .appnav');
    const login = document.querySelector('.signin');
    const code = document.querySelector('main input[name="code"], main input[autocomplete="one-time-code"]');
    const screen = code?.closest('.task-screen') || code?.closest('main');
    const accountBar = location.pathname.startsWith('/account/') && document.querySelector('.appbar');
    if (accountBar && !document.getElementById('fuff-help-cloud')) {
        const help = document.createElement('span');
        help.id = 'fuff-help-cloud';
        help.style.marginInlineStart = 'auto';
        const ui = help.attachShadow({mode:'open'});
        const css = new CSSStyleSheet();
        css.replaceSync(`
            button {min-width:44px;min-height:44px;cursor:pointer;font:600 15px system-ui}
            .trigger {display:grid;place-items:center;border:0;background:transparent;padding:0}
            img {width:44px;height:36px;object-fit:contain}
            dialog {background:#21182c;color:white;border:1px solid #554363;border-radius:20px;
                    padding:24px;width:min(280px,76vw);text-align:center;font:600 18px system-ui}
            dialog::backdrop {background:#080610aa;backdrop-filter:blur(4px)}
            dialog button {border:0;border-radius:12px;padding:0 20px}
        `);
        ui.adoptedStyleSheets=[css];
        ui.innerHTML='<button class="trigger" aria-label="Wolkenhilfe öffnen" aria-haspopup="dialog"><img alt=""></button><dialog aria-label="Wolkenhilfe"><p>Coming soon</p><form method="dialog"><button>Schließen</button></form></dialog>';
        ui.querySelector('img').src='POSE_welcome';
        ui.querySelector('.trigger').onclick=()=>ui.querySelector('dialog').showModal();
        accountBar.append(help);
    }
    if (!login && !screen && !celebrate) return;
    if (screen) {
        screen.classList.add('cloud-code-screen');
        const layout = new CSSStyleSheet();
        layout.replaceSync(`
            main .cloud-code-screen {max-width:400px;margin:12px auto;padding:12px 4px;background:transparent;border:0;box-shadow:none}
            main .cloud-code-screen form, main.narrow .cloud-code-screen form:has(button) {border:0;background:transparent;box-shadow:none;padding:0;margin:12px 0}
            .cloud-code-screen h2 {font-size:1rem}
            .cloud-code-screen input:not([type=hidden]) {box-sizing:border-box;width:100%;min-width:0;font:500 1.2rem system-ui;min-height:48px}
            main .cloud-code-screen :is(button.outline,.app-button-secondary) {min-height:44px;background:transparent;border:0;color:inherit;width:auto;margin:auto;text-decoration:none}
            main .cloud-code-screen .errorlist {color:#ffb4ab}
        `);
        document.adoptedStyleSheets = [...document.adoptedStyleSheets,layout];
    }
    const host = document.createElement('div');
    host.id = 'fuff-login-cloud';
    const root = host.attachShadow({mode:'open'});
    const style = new CSSStyleSheet();
    style.replaceSync(`
      :host{display:block;text-align:center}
      .cloud{position:relative;display:inline-block;width:90px;height:65px}
      img{display:block;width:100%;height:100%;object-fit:contain}
      svg{display:none;width:100%;height:100%}
      .cover img{display:none}.cover svg{display:block}
      .cover .peek{transform-box:fill-box;transform-origin:right center;animation:peek 2.8s ease-in-out infinite}
      @keyframes peek{0%,55%,100%{transform:rotate(0)}75%{transform:rotate(-12deg)}}
      .caption{display:block;color:#e9d8ff;font:600 14px system-ui}
      @media(prefers-reduced-motion:reduce){.cover .peek{animation:none}}
    `);
    root.adoptedStyleSheets=[style];
    root.innerHTML='<span class="cloud"><img alt=""><svg viewBox="0 0 120 84" aria-hidden="true"><path fill="#8145d4" d="M7 56Q7 42 21 38C24 7 59 1 74 26C91 18 105 28 106 40C122 47 118 68 104 73Q62 85 21 74Q6 72 7 56Z"/><g fill="#f3e5ff"><ellipse cx="46" cy="42" rx="10" ry="13"/><ellipse cx="69" cy="42" rx="10" ry="13"/></g><ellipse cx="70" cy="43" rx="5" ry="7" fill="#331344"/><path d="M51 59q7 5 13-1" fill="none" stroke="#351a50" stroke-width="3" stroke-linecap="round"/><g fill="none" stroke="#9957e5" stroke-width="13" stroke-linecap="round"><path d="M21 57Q31 54 46 39"/><path class="peek" d="M97 57Q84 54 70 40"/></g></svg></span><span class="caption" role="status"></span>';
    const cloud=root.querySelector('.cloud');
    const img=root.querySelector('img');
    img.src=celebrate?'POSE_done':'POSE_welcome';
    const container = celebrate ? document.querySelector('.greeting,main') : (login || screen);
    if (!container) return;
    container.prepend(host);
    const password=login?.querySelector('input[type=password]');
    if(password){
        const cover=()=>cloud.classList.toggle('cover',document.activeElement===password);
        password.addEventListener('focus',cover);
        password.addEventListener('blur',cover);
        cover();
    }
    const failed = !celebrate && Array.from(container.querySelectorAll('.errorlist,[aria-invalid=true],[role=alert]'))
        .some(el=>el.getClientRects().length && (el.matches('[aria-invalid=true]') || el.textContent.trim()));
    const caption=root.querySelector('.caption');
    if(celebrate || failed){
        caption.textContent=celebrate?'Angemeldet! Oben kannst du mich für Hilfe antippen.':'Nein – prüfe deine Eingabe.';
        if(!matchMedia('(prefers-reduced-motion: reduce)').matches){
            const poses=celebrate?['translateY(0)','translateY(-12px) rotate(-8deg)','translateY(0)']:['translateX(0)','translateX(-6px)','translateX(6px)','translateX(-3px)','translateX(0)'];
            cloud.animate(poses.map(transform=>({transform})),{duration:480,iterations:2});
        }
        if(celebrate)setTimeout(()=>host.remove(),3200);
    }
})()
