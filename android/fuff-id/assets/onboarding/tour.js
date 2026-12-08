(() => {
    if (document.getElementById('fuff-cloud-tour')) return true;
    const steps = location.pathname === '/account/' ? [
        ['.greeting', 'Willkommen zurück', 'Hier beginnt deine Kontoübersicht. Sie fasst die wichtigsten Zugriffe zusammen.'],
        ['.identity', 'Dein Konto', 'Hier erkennst du dein aktives Konto. Tippe auf die Karte, um dein Profil zu öffnen.'],
        ['.overview-actions a:first-child', 'Verbundene Apps', 'Hier siehst du Apps mit Zugriff auf dein Konto. Öffne eine App, um ihre Berechtigungen anzusehen.'],
        ['.overview-actions a:last-child', 'Deine Geräte', 'Hier findest du deine angemeldeten Geräte. Prüfe die Liste, wenn du eine Anmeldung nicht zuordnen kannst.'],
        ['.appnav a:nth-of-type(1)', 'Übersicht', 'Dieser Tab bringt dich zur Übersicht zurück. Du kannst jederzeit zwischen den drei Bereichen wechseln.'],
        ['.appnav a:nth-of-type(2)', 'Profil', 'Im Profil kannst du deinen Namen bearbeiten. Hier kannst du auch ein eigenes Profilbild wählen.'],
        ['#fuff-help-cloud', 'Deine Wolkenhilfe', 'Tippe oben auf die Wolke, um die Hilfe zu öffnen. Dort siehst du aktuell „Coming soon“.'],
        ['.appnav a:nth-of-type(3)', 'Sicherheit', 'In den Einstellungen richtest du Passkeys und die Zwei-Faktor-Anmeldung ein. Hier findest du auch die App-Sperre und deine Wiederherstellungscodes.'],
    ] : [
        ['.signin input[name="login"]', 'Willkommen bei Fuff ID', 'Hier beginnt deine Anmeldung. Gib deine E-Mail-Adresse oder deinen Benutzernamen ein.'],
        ['.signin input[type="password"]', 'Dein Passwort', 'Gib hier dein Passwort ein. Ich halte mir dabei die Augen zu.'],
        ['.signin form button[type="submit"]', 'Anmelden', 'Hier bestätigst du deine Eingaben. Wenn du einen zweiten Faktor eingerichtet hast, folgt die Bestätigung.'],
        ['.login-alternatives', 'Andere Methode', 'Hier siehst du deine weiteren Anmeldeoptionen. Mit einem eingerichteten Passkey kannst du dich auf deinem Gerät bestätigen.'],
        ['.login-actions a[href*="reset"]', 'Zugang wiederherstellen', 'Hast du dein Passwort vergessen? Hier startest du die Wiederherstellung.'],
        ['.login-actions a[href*="signup"]', 'Konto erstellen', 'Hier erstellst du deine eigene Fuff ID. Nach der Anmeldung zeige ich dir dein Konto.'],
    ];
    const available = steps.filter(([selector]) => document.querySelector(selector)?.getClientRects().length);
    if (!available.length) return false;

    const host = document.createElement('div');
    host.id = 'fuff-cloud-tour';
    host.style.cssText = 'all:initial;position:fixed;inset:0;z-index:2147483647;display:block';
    const root = host.attachShadow({mode: 'open'});
    const styles = new CSSStyleSheet();
    styles.replaceSync(`
        .guide { font: 16px system-ui, sans-serif; color: #fff; }
        .veil { position:absolute; inset:0; background:#0a0712a8; backdrop-filter:blur(8px); }
        svg { position:absolute; inset:0; width:100%; height:100%; pointer-events:none; overflow:hidden; }
        ellipse,.arrow { fill:none; stroke:#e3c9ff; stroke-width:2.5; stroke-linecap:round; stroke-linejoin:round; }
        ellipse { filter:drop-shadow(0 0 5px #a87bef); }
        .guide { position:absolute; width:min(340px,calc(100% - 24px)); display:grid; justify-items:center; }
        .card { box-sizing:border-box; width:100%; max-height:var(--card-limit, none); overflow:auto;
                padding:16px; border:1px solid #544262; border-radius:20px; background:#21182c;
                box-shadow:0 12px 32px #0007; }
        .step { color:#ceb6e8; font-size:.75rem; font-weight:650; }
        h2:focus { outline:none; }
        h2 { font-size:1.15rem; line-height:1.25; margin:5px 0 6px; color:#fff; }
        p { font-size:.95rem; line-height:1.4; margin:0; color:#eee0f8; }
        .controls { display:flex; flex-wrap:wrap; justify-content:space-between; gap:4px; margin-top:9px; }
        button { min-height:44px; padding:0 14px; border:0; border-radius:12px;
                 font:600 .85rem system-ui; cursor:pointer; }
        button:focus-visible { outline:2px solid #fff; outline-offset:2px; }
        .skip { color:#eee0f8; background:transparent; }
        .next { color:#291841; background:#e2c9ff; }
        img { width:104px; height:75px; object-fit:contain; pointer-events:none; }
        @media (max-height:430px) { img { width:72px; height:50px; } .card { padding:12px; } }
    `);
    root.adoptedStyleSheets = [styles];
    root.innerHTML = `
      <div class="veil"></div>
      <svg aria-hidden="true"><ellipse></ellipse><path class="arrow"></path></svg>
      <div class="guide" role="dialog" aria-modal="true" aria-labelledby="tour-title" aria-describedby="tour-text">
        <div class="card">
          <div class="step"></div><h2 id="tour-title" tabindex="-1"></h2><p id="tour-text"></p>
          <div class="controls"><button type="button" class="skip">Überspringen</button><button type="button" class="next"></button></div>
        </div><img alt="">
      </div>`;
    const get = selector => root.querySelector(selector);
    const guide = get('.guide');
    const heading = get('h2');
    const picture = get('img');
    const veil = get('.veil');
    const ring = get('ellipse');
    const arrow = get('.arrow');
    const next = get('.next');
    const skip = get('.skip');
    const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)');
    const poses = ['POSE_welcome', 'POSE_point', 'POSE_done'];
    const props = ['⌂','✎','↗','▣','⌂','✎','?','✓'];
    const prop = document.createElement('span');
    prop.setAttribute('aria-hidden','true');
    prop.style.cssText='position:absolute;bottom:15px;left:calc(50% + 15px);border-radius:8px;background:#a7f1cf;color:#182c30;font: bold 18px/25px system-ui;width:25px;text-align:center;pointer-events:none';
    guide.append(prop);
    const previousFocus = document.activeElement;
    const background = Array.from(document.body.children).filter(el => !el.inert);
    const overflow = document.body.style.overflow;
    let index = 0;
    let motion;
    let scheduled;
    let spotlightFrame;
    let currentSpot;
    const clamp = (value, min, max) => Math.min(Math.max(min,max), Math.max(min, value));

    function place(animate) {
        const target = document.querySelector(available[index][0]);
        if (!target) return;
        const {width, height} = host.getBoundingClientRect();
        get('.card').style.setProperty('--card-limit', Math.max(100, height-picture.offsetHeight-24) + 'px');
        const rect = target.getBoundingClientRect();
        const visible = rect.bottom > 0 && rect.top < height && rect.width > 0;
        const cx = clamp((rect.left + rect.right)/2, 0, width);
        const cy = clamp((rect.top + rect.bottom)/2, 0, height);
        const rx = Math.min(width/2, rect.width*.58+5);
        const ry = rect.height*.60+5;
        const targetSpot = {cx,cy,rx,ry};
        const origin = currentSpot || targetSpot;
        cancelAnimationFrame(spotlightFrame);
        const began = performance.now();
        const duration = animate && !reduceMotion.matches ? 420 : 0;
        function paint(now) {
            const t = duration ? Math.min(1, (now-began)/duration) : 1;
            const progress = 1-Math.pow(1-t,3);
            currentSpot = {};
            for (const key of Object.keys(targetSpot)) {
                currentSpot[key] = origin[key] + (targetSpot[key]-origin[key])*progress;
            }
            const {cx,cy,rx,ry} = currentSpot;
            const hole = `M ${cx-rx} ${cy} a ${rx} ${ry} 0 1 0 ${2*rx} 0 a ${rx} ${ry} 0 1 0 ${-2*rx} 0 Z`;
            veil.style.clipPath = visible
                ? `path(evenodd, "M0 0 H${width} V${height} H0 Z ${hole}")` : 'none';
            ring.style.display = visible ? '' : 'none';
            for (const [key, value] of Object.entries({cx, cy, rx, ry})) ring.setAttribute(key, value);
            if (t < 1) spotlightFrame = requestAnimationFrame(paint);
        }
        paint(began);
        const old = guide.getBoundingClientRect();
        const above = rect.top >= old.height + ry + 22;
        const x = clamp(cx-old.width/2, 12, width-old.width-12);
        const y = visible ? clamp(above ? cy-ry-old.height-29 : cy+ry+29,
            12, height-old.height-12) : 12;
        motion?.cancel();
        guide.style.left = x+'px';
        guide.style.top = y+'px';
        const imgRect = picture.getBoundingClientRect();
        const tip = (above ? cy-ry-4 : cy+ry+4);
        const start = above ? imgRect.bottom-6 : y-4;
        const startX = above ? x+old.width/2 : clamp(cx,x+16,x+old.width-16);
        const sign = above ? -1 : 1;
        arrow.setAttribute('d', visible && sign*(start-tip)>7
            ? `M${startX} ${start} Q${cx} ${(start+tip)/2} ${cx} ${tip}
                m-5 ${-6*sign} l5 ${6*sign} l5 ${-6*sign}` : '');
        if (animate && !reduceMotion.matches) {
            const dx = old.left-x, dy = old.top-y;
            motion = guide.animate([
                {transform:`translate(${dx}px,${dy}px)`},
                {transform:`translate(${dx*.35}px,${dy*.35-16}px)`,offset:.55},
                {transform:'translate(0,0)'}
            ], {duration:420,easing:'cubic-bezier(.22,1,.36,1)'});
        }
    }

    function showStep(animate) {
        const [selector, title, copy] = available[index];
        const target = document.querySelector(selector);
        const rect = target.getBoundingClientRect();
        if (rect.top < 0 || rect.bottom > host.clientHeight) target.scrollIntoView({block:'center'});
        get('.step').textContent = `${index+1} von ${available.length}`;
        heading.textContent = title;
        get('p').textContent = copy;
        next.textContent = index === available.length-1 ? 'Los geht’s' : 'Weiter';
        picture.src = poses[index === 0 ? 0 : index === available.length-1 ? 2 : 1];
        prop.textContent = (location.pathname === "/account/" ? props : ["@", "●", "✓", "⚿", "↺", "+"])[steps.indexOf(available[index])];
        place(animate);
        heading.focus({preventScroll:true});
    }

    function finish() {
        motion?.cancel();
        cancelAnimationFrame(spotlightFrame);
        cancelAnimationFrame(scheduled);
        removeEventListener('resize', schedule);
        removeEventListener('scroll', schedule, true);
        background.forEach(el => {el.inert = false;});
        document.body.style.overflow = overflow;
        host.remove();
        previousFocus?.focus({preventScroll:true});
        location.assign('/android/onboarding-complete/');
    }
    function schedule() {
        cancelAnimationFrame(scheduled);
        scheduled = requestAnimationFrame(() => place(!!currentSpot));
    }
    root.addEventListener('keydown', event => {
        if (event.key === 'Escape') finish();
        if (event.key !== 'Tab') return;
        if ((event.shiftKey && root.activeElement === skip)
                || (!event.shiftKey && root.activeElement === next)) {
            event.preventDefault();
            (event.shiftKey ? next : skip).focus();
        }
    });
    next.addEventListener('click', () => {
        if (index === available.length-1) finish();
        else {index++; showStep(true);}
    });
    skip.addEventListener('click', finish);
    window.addEventListener('resize', schedule);
    window.addEventListener('scroll', schedule, true);
    document.body.append(host);
    background.forEach(el => {el.inert = true;});
    document.body.style.overflow = 'hidden';
    showStep(false);
    if (!reduceMotion.matches) picture.animate([
        {transform:"translate(-32px,24px)",opacity:0},
        {transform:"translate(0,0)",opacity:1}
    ],{duration:420,easing:"ease-out"});
    return true;
})()
