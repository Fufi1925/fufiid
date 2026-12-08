(() => {
    if (document.getElementById('fuff-login-cloud')) return;
    const celebrate = CELEBRATE_LOGIN && !!document.querySelector('.identity, .appnav');
    const login = document.querySelector('.signin');
    const code = document.querySelector('main input[name="code"], main input[autocomplete="one-time-code"]');
    const screen = code?.closest('.task-screen') || code?.closest('main');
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
      .hand{position:absolute;top:54%;left:30%;width:17%;height:17%;border-radius:60%;background:#a066e9;opacity:0;transform:translateY(12px);transition:.22s ease}
      .right{left:49%}
      .cover .hand{opacity:1;transform:translateY(-13px) rotate(12deg)}
      .cover .right{transform:translateY(-11px) rotate(-18deg);animation:peek 2.8s ease-in-out infinite}
      @keyframes peek{0%,55%,100%{translate:0 0}70%,84%{translate:3px 4px}}
      .caption{display:block;color:#e9d8ff;font:600 14px system-ui}
      @media(prefers-reduced-motion:reduce){.hand{transition:none}.cover .right{animation:none}}
    `);
    root.adoptedStyleSheets=[style];
    root.innerHTML='<span class="cloud"><img alt=""><i class="hand"></i><i class="hand right"></i></span><span class="caption" role="status"></span>';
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
        caption.textContent=celebrate?'Angemeldet!':'Nein – prüfe deine Eingabe.';
        if(!matchMedia('(prefers-reduced-motion: reduce)').matches){
            const poses=celebrate?['translateY(0)','translateY(-12px) rotate(-8deg)','translateY(0)']:['translateX(0)','translateX(-6px)','translateX(6px)','translateX(-3px)','translateX(0)'];
            cloud.animate(poses.map(transform=>({transform})),{duration:480,iterations:2});
        }
        if(celebrate)setTimeout(()=>host.remove(),3200);
    }
})()
