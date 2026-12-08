(() => {
    if (document.getElementById('fuff-login-cloud')) return;
    const celebrate = CELEBRATE_LOGIN && !!document.querySelector('.identity, .appnav');
    const login = document.querySelector('.signin');
    const code = document.querySelector('main input[name="code"], main input[autocomplete="one-time-code"]');
    const screen = code?.closest('.task-screen') || code?.closest('main');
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
    const container = login || screen || document.querySelector('main') || document.body;
    document.body.append(host);
    const layout = new CSSStyleSheet();
    layout.replaceSync(`
      #fuff-login-cloud {position:fixed;right:max(10px,env(safe-area-inset-right));bottom:calc(82px + env(safe-area-inset-bottom));z-index:90}
      body:has(#fuff-cloud-tour) #fuff-login-cloud {visibility:hidden}
    `);
    document.adoptedStyleSheets=[...document.adoptedStyleSheets,layout];
    const controls = new CSSStyleSheet();
    controls.replaceSync(`
      .trigger {display:block;border:0;border-radius:20px;padding:0;background:transparent;cursor:pointer}
      .cloud {width:clamp(60px,16vw,80px);height:auto;aspect-ratio:1.38}
      .private .peek {animation:none}
      .caption:not(:empty){max-width:145px;background:#171717;color:#fff;padding:6px 9px;border-radius:8px}
      dialog{box-sizing:border-box;width:min(340px,calc(100% - 32px));margin:auto;background:#101010;color:#fff;
             border:1px solid #333;border-radius:22px;padding:22px;text-align:left;font:16px system-ui}
      dialog::backdrop{background:#000a;backdrop-filter:blur(4px)}
      dialog h2{margin:0;font-size:1.25rem}
      dialog p{margin:8px 0 20px;color:#c4c4c4;font-size:.92rem}
      dialog form{display:grid;gap:8px}
      dialog button,.restore{font:600 14px system-ui;min-height:44px;border-radius:12px;padding:0 12px;cursor:pointer}
      .primary{background:#fff;color:#111;border:1px solid #fff}
      .disable,.restore{background:#171717;color:#fff;border:1px solid #404040}
      button:focus-visible{outline:2px solid #fff;outline-offset:3px}
    `);
    root.adoptedStyleSheets=[...root.adoptedStyleSheets,controls];
    const trigger=document.createElement('button');
    trigger.className='trigger';
    trigger.setAttribute('aria-label','Fuffel öffnen');
    cloud.replaceWith(trigger);
    trigger.append(cloud);
    const dialog=document.createElement('dialog');
    dialog.setAttribute('aria-labelledby','fuffel-title');
    dialog.setAttribute('aria-describedby','fuffel-status');
    dialog.innerHTML=`
        <h2 id="fuffel-title">Fuffel</h2>
        <p id="fuffel-status">Hilfe kommt bald.</p>
        <form method="dialog">
            <button class="primary" autofocus>Schließen</button>
            <button class="disable" type="button">Fuffel ausschalten</button>
        </form>`;
    const restore=document.createElement('button');
    restore.className='restore';
    restore.textContent='Fuffel einschalten';
    root.append(dialog,restore);
    trigger.onclick=()=>{
        drift?.cancel();
        dialog.showModal();
    };
    const settingsPage=location.pathname==='/account/einstellungen/';
    let enabled=localStorage.getItem('fuff-cloud-disabled')!=='1';
    function visibility() {
        host.style.display=enabled || settingsPage ? '' : 'none';
        trigger.style.display=enabled?'block':'none';
        restore.hidden=enabled;
        root.querySelector('.caption').hidden=!enabled;
    }
    function toggle(value){
        enabled=value;
        localStorage.setItem('fuff-cloud-disabled',value?'0':'1');
        window.FuffelPreference?.postMessage(value?'enabled':'disabled');
        visibility();
    }
    dialog.querySelector('.disable').onclick=()=>{
        dialog.close();
        toggle(false);
        if(settingsPage) restore.focus();
    };
    dialog.onclick=event=>{
        const area=dialog.getBoundingClientRect();
        if(event.target===dialog && (event.clientX<area.left || event.clientX>area.right
                || event.clientY<area.top || event.clientY>area.bottom)) dialog.close();
    };
    restore.onclick=()=>toggle(true);
    visibility();
    if(!enabled) window.FuffelPreference?.postMessage('disabled');
    const privateSelector='input[type=password],input[autocomplete=one-time-code],input[name=code],input[autocomplete^="cc-"]';
    const privatePage=!!document.querySelector('.recovery-code-list, [data-recovery-codes], input[autocomplete=one-time-code]') ||
        /recovery-codes\/reveal|totp\/activate/.test(location.pathname);
    function privacy(){
        const cover=privatePage || document.activeElement?.matches(privateSelector);
        cloud.classList.toggle('cover',!!cover);
        cloud.classList.toggle('private',!!cover);
    }
    document.addEventListener('focusin',privacy);
    document.addEventListener('focusout',()=>requestAnimationFrame(privacy));
    privacy();
    const reduced=matchMedia('(prefers-reduced-motion: reduce)');
    let drift;
    let timer;
    function stopDrift(){
        clearTimeout(timer);
        drift?.cancel();
    }
    function scheduleDrift(){
        clearTimeout(timer);
        if(!enabled || reduced.matches || document.hidden) return;
        timer=setTimeout(()=>{
            if(!dialog.open && !cloud.matches('.cover') && !document.querySelector('#fuff-cloud-tour')
                    && !trigger.matches(':hover,:focus-visible')){
                const turn=Math.random() < .5 ? -4 : 4;
                drift=trigger.animate([
                    {transform:'none'},
                    {transform:`translate(-10px,-5px) rotate(${turn}deg)`},
                    {transform:'translate(-4px,-10px) rotate(-2deg)'},
                    {transform:'none'}
                ],{duration:2800,easing:'ease-in-out'});
            }
            scheduleDrift();
        },14000+Math.random()*8000);
    }
    if(enabled && !reduced.matches && !cloud.matches('.cover')){
        drift=trigger.animate([
            {transform:'translate(12px,6px)',opacity:0},
            {transform:'none',opacity:1}
        ],{duration:360,easing:'ease-out'});
    }
    scheduleDrift();
    document.addEventListener('visibilitychange',()=>{
        stopDrift();
        scheduleDrift();
    });
    document.addEventListener('focusin',()=>{if(cloud.matches('.cover')) drift?.cancel();});
    trigger.addEventListener('pointerenter',()=>drift?.cancel());
    dialog.addEventListener('close',scheduleDrift);
    restore.addEventListener('click',scheduleDrift);
    reduced.addEventListener('change',()=>{
        stopDrift();
        scheduleDrift();
    });
    window.addEventListener('pagehide',stopDrift);
    window.addEventListener('pageshow',scheduleDrift);
    const failed = !celebrate && Array.from(container.querySelectorAll('.errorlist,[aria-invalid=true],[role=alert]'))
        .some(el=>el.getClientRects().length && (el.matches('[aria-invalid=true]') || el.textContent.trim()));
    const caption=root.querySelector('.caption');
    if(celebrate || failed){
        caption.textContent=celebrate?'Angemeldet!':'Prüfe deine Eingabe.';
        if(!reduced.matches && !cloud.matches('.cover')){
            const poses=celebrate?['translateY(0)','translateY(-12px) rotate(-8deg)','translateY(0)']:['translateX(0)','translateX(-6px)','translateX(6px)','translateX(-3px)','translateX(0)'];
            cloud.animate(poses.map(transform=>({transform})),{duration:480,iterations:2});
        }
        setTimeout(()=>{caption.textContent='';img.src='POSE_welcome'},3200);
    }
})()
