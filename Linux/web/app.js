'use strict';

// The launcher puts its capability in the fragment. Keep it scoped to this tab.
let key = location.hash.slice(1);
try {
    if (key) sessionStorage.setItem('quadstellar', key);
    else key = sessionStorage.getItem('quadstellar');
    history.replaceState(null, '', location.pathname);
} catch { /* The fragment still supports a reload when storage is disabled. */ }

const $ = selector => document.querySelector(selector);
const icon = id => `<svg aria-hidden="true"><use href="#${id}"/></svg>`;
const escapeHtml = text => String(text ?? '').replaceAll('&', '&amp;').replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;').replaceAll('"', '&quot;').replaceAll("'", '&#39;');
const hex = n => '#' + (n & 0xffffff).toString(16).padStart(6, '0');
const t = (en, fr) => (state?.lang || navigator.language.slice(0, 2)) === 'fr' ? fr : en;
const dialogue = $('dialog');
let state, view = 'light', scope = 'studio', modal = '', confirmAction, approvalCode;
let ready = false, busy = false, stopped = false, pollTimer, toastTimer, revision = 0;
let adapter = '', direct = true;
let group = 0, profile = 1, fixed = 100;
let brightness = 80, speed = 50, rgb = 0x62eed3;
let colors = [0x61e5cf,0x649dff,0xac7cff,0xff729e,0xffa453,0xf6f7ff];
const modes = {studio:106, builtin:0, zones:0};
let paused = matchMedia('(prefers-reduced-motion: reduce)').matches;
let sampleKey = '', frames, sampleTimer, phase = 0, previousTime = 0, dirty = false;
const mode = () => modes[scope];
const effect = () => state.effects.find(e => e.mode === mode());
const canTint = () => scope === 'studio' ? effect()?.tintable : scope === 'builtin' && ![3,16,20,21,22].includes(mode());
const act = (id, label, cls = '', unavailable = false) =>
    `<button data-action="${id}" class="${cls}" ${unavailable ? 'disabled' : ''}>${label}</button>`;
const choice = (id, label, active) =>
    `<button data-action="${id}" aria-pressed="${active}">${label}</button>`;
const select = (id, label, values, active) =>
    `<label class="field">${label}<select id="${id}">${values.map(([value,name])=>
        `<option value="${escapeHtml(value)}" ${value===active?'selected':''}>${escapeHtml(name)}</option>`).join('')}</select></label>`;
const slider = (id, label, min, value) =>
    `<label><span class="scale">${label}<output id="${id}Value">${value}%</output></span>
     <input type="range" id="${id}" min="${min}" max="100" value="${value}"></label>`;
const colorPicker = (id, title, color) =>
    `<label class="line zone">${title}<input type="color" id="${id}" value="${hex(color)}"></label>`;

async function request(payload) {
    if (!key) throw Error();
    const response = await fetch('/api', {
        method:'POST', headers:{'Content-Type':'application/json','X-Quadstellar':key},
        cache:'no-store', credentials:'omit', redirect:'error',
        signal:AbortSignal.timeout(15000), body:JSON.stringify(payload)
    });
    if (!response.ok) throw Error();
    return response.json();
}
function notice(message, error=false) {
    if (!message) return;
    if (dialogue.open && $('#feedback')) {
        $('#feedback').textContent = message;
        $('#feedback').className = error ? 'error' : '';
        return;
    }
    const bar = $('#toast');
    bar.textContent = message;
    bar.classList.toggle('error', error);
    bar.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(()=>bar.hidden=true, 4400);
}
function unavailable() {
    ready = false;
    const message = t('Open Quadstellar Local again from the Linux launcher to reconnect.',
                      'Relance Quadstellar Local sous Linux pour te reconnecter.');
    if (dialogue.open) dialogue.close();
    $('main').hidden = true;
    $('#fallback').hidden = false;
    $('#fallback').textContent = message;
}
async function poll() {
    clearTimeout(pollTimer);
    if (stopped) return;
    if (!busy && !document.hidden) {
        const observed = revision;
        try {
            const result = await request({op:'state'});
            if (observed === revision && !busy) render(result.state);
        } catch { if (observed === revision) unavailable(); }
    }
    if (!stopped && key) pollTimer = setTimeout(poll, 1100);
}
async function send(payload,after) {
    if (busy || stopped || !ready) return;
    busy = true;
    revision++;
    document.body.setAttribute('aria-busy','true');
    try {
        const result = await request(payload);
        if (payload.op === 'quit' && result.ok) {
            stopped = true;
            if (dialogue.open) dialogue.close();
            $('main').hidden = true;
            $('#fallback').hidden = false;
            $('#fallback').textContent = t('Quadstellar Local has stopped. You can close this tab.',
                                           'Quadstellar Local est arrêté. Tu peux fermer cet onglet.');
            try {sessionStorage.removeItem('quadstellar');} catch {}
            return;
        }
        if (result.state) render(result.state);
        if (result.ok && after) after();
        notice(result.message, !result.ok);
    } catch { unavailable(); }
    finally { busy = false; document.body.removeAttribute('aria-busy'); }
}
function render(next) {
    if (!next) throw Error();
    const rebuild = !ready || next.lang !== state?.lang || next.language !== state?.language;
    const setupChanged = next.paired !== state?.paired || next.direct !== state?.direct;
    const activityChanged = next.playing !== state?.playing || next.ready !== state?.ready;
    const adapterChanged = JSON.stringify(next.adapters) !== JSON.stringify(state?.adapters);
    const freshScene = next.scene && (!state || JSON.stringify(next.scene) !== JSON.stringify(state.scene));
    const sync = !dirty && freshScene && next.scene.mode >= 100 && next.scene.mode <= 111;
    const old = state;
    state = next;
    ready = true;
    if (sync) {
        modes.studio = state.scene.mode;
        scope = 'studio'; speed = state.scene.speed; brightness = state.scene.brightness; rgb = state.scene.rgb & 0xffffff;
        phase = 0;
    }
    if (rebuild) {
        document.documentElement.lang = state.lang;
        $('#fallback').hidden = true;
        $('main').hidden = false;
        $('#preferences').title = t('Settings','Réglages');
        $('#preferences').setAttribute('aria-label',$('#preferences').title);
        $('#version').textContent = 'Linux ARM64  ·  v'+state.version;
    }
    if (rebuild || setupChanged || activityChanged || old?.status !== state.status) {
        const connection = $('#connection');
        connection.classList.toggle('ready',state.ready);
        const label = !state.paired ? t('Connect case','Connecter le boîtier') :
            state.ready ? t('Connected','Connecté') : t('Offline','Hors ligne');
        connection.innerHTML = (!state.paired ? icon('link') : '<i class="dot"></i>')+label;
        connection.title = label;
        connection.setAttribute('aria-label',label);
        $('#status').textContent = state.status;
    }
    if (rebuild || setupChanged || sync || old.fanCount !== state.fanCount) draw();
    else if (activityChanged) actions();
    readings();
    if (state.approval && state.approval !== approvalCode) showApproval();
    else if (modal === 'approval' && !state.approval) showConnection();
    else if (modal === 'connect' && (adapterChanged || rebuild || setupChanged || !!state.invite !== !!old?.invite)) showConnection();
    else if (modal === 'settings' && (rebuild || state.update !== old?.update || state.autoUpdate !== old?.autoUpdate)) settings();
}
function readings() {
    const metrics = [['temp', t('Case','Boîtier'), state.celsius?.toLocaleString(state.lang,{minimumFractionDigits:1,maximumFractionDigits:1}), '°C'],
                     ['fan', t('Intake','Admission'), state.intake, 'RPM'],
                     ['fan', t('Exhaust','Extraction'), state.exhaust, 'RPM']];
    const markup = metrics.map(([symbol,name,n,unit]) =>
        `<div class="metric">${icon(symbol)}<span>${name}<strong>${state.ready && n != null ? escapeHtml(n) : '—'} ${unit}</strong></span></div>`).join('')+
        `<button id="refresh" title="${t('Refresh readings','Actualiser les mesures')}" data-action="refresh" ${state.paired?'':'disabled'}>${icon('refresh')}${t('Refresh','Actualiser')}</button>`;
    if (readings.last !== markup) { $('#readings').innerHTML = markup; readings.last = markup; }
}

const nativeModes = () => [
    [0,t('Solid','Fixe')], [1,t('Breathing','Respiration')], [6,'Flash'],
    [4,t('Alternating breathing','Respiration alternée')], [9,t('Alternating flash','Flash alterné')],
    [5,t('Circular breathing','Respiration circulaire')], [10,t('Circular flash','Flash circulaire')],
    [18,t('Clock','Horloge')], ...(scope==='zones'? [[19,t('Clock 2','Horloge 2')]] : [
        [3,t('Seven colors','Sept couleurs')],[16,t('Neon','Néon')],[21,t('Multicolor clock','Horloge multicolore')],
        [22,t('Multicolor flow','Flux multicolore')],[20,t('Motherboard','Carte mère')]])];
function draw() {
    $('#sections').innerHTML = [['light',t('Lighting','Éclairage')],['fan',t('Fans','Ventilation')],['vents',t('Vents','Volets')]]
        .map(([id,name])=>choice('view-'+id,icon(id)+name,id===view)).join('');
    $('#previewLabel').textContent = t('Preview','Aperçu');
    $('#motion').title = paused ? t('Resume preview','Reprendre l’aperçu') : t('Pause preview','Mettre l’aperçu en pause');
    $('#motion').setAttribute('aria-label',$('#motion').title);
    $('#motion').innerHTML = icon(paused?'play':'pause');
    $('#motion').hidden = [0,20].includes(mode());
    $('#scene').textContent = effect()?.name || nativeModes().find(([id])=>id===mode())[1];
    $('#description').textContent = effect()?.description || (mode()===20 ?
        t('The motherboard controls the colors.','Couleurs gérées par la carte mère.') :
        t('The case controller plays this effect on its own.','Le contrôleur du boîtier joue cet effet en autonomie.'));
    $('#adjust').innerHTML = view==='light' && mode()!==20 ?
        (scope==='studio' && canTint() ? colorPicker('rgb',t('Tint','Teinte'),rgb) : '') +
        slider('brightness',t('Brightness','Luminosité'),2,brightness) +
        (mode() ? slider('speed',t('Speed','Vitesse'),0,speed) : '') : '';
    $('#controls').innerHTML = (view==='light' ? lights() : view==='fan'? fans() : vents())+'<div class="actions"></div>';
    for (const tile of document.querySelectorAll('[data-color]')) tile.style.backgroundColor = tile.dataset.color;
    tintSwatches();
    actions();
    loadSamples();
    paint();
}
function lights() {
    let html = '<div class="segment">'+choice('scope-studio','Studio',scope==='studio')+
        choice('scope-builtin',t('All zones','Ensemble'),scope==='builtin')+
        choice('scope-zones',t('By zone','Par zone'),scope==='zones')+'</div>';
    if (scope==='studio') return html+'<div class="grid">'+state.effects.map(e=>
        choice('effect-'+e.mode,escapeHtml(e.name)+(e.mode===mode()?icon('check'):'')+
            `<span class="spectrum s${Number(e.mode)}"></span>`, e.mode===mode())).join('')+'</div>';
    html+='<div class="card stack">'+select('effect',t('Built-in effect','Effet intégré'),nativeModes(),mode());
    if (scope==='zones') {
        const names = [t('Top','Haut'),t('Right','Droite'),t('Bottom','Bas'),t('Left','Gauche'),
            t('Logo outline','Contour du logo'),t('Logo center','Centre du logo')];
        html+='<div class="grid">'+names.map((name,i)=>colorPicker('zone'+i,name,colors[i])).join('')+'</div>';
    } else if (canTint()) {
        html+=colorPicker('rgb',t('Color','Couleur'),rgb)+'<div class="colors">'+
            ['#62eed3','#4690ff','#a273ff','#ff4584','#ff9341','#ffea82','#ffffff'].map(c=>
               `<button aria-label="${c}" data-action="color" data-color="${c}" aria-pressed="${hex(rgb)===c}"></button>`).join('')+'</div>';
    }
    if(mode()===20) html+='<p class="warning">'+t('Only use this mode with a motherboard sync cable connected.',
        'Utilise ce mode uniquement si le câble de synchronisation de la carte mère est branché.')+'</p>';
    else html+='<p>'+t('Adjust the preview first. Apply your settings when you are ready.',
        'Ajuste l’aperçu puis applique tes réglages quand tu es prêt.')+'</p>';
    return html+'</div>';
}
function tintSwatches() {
    for (const tile of document.querySelectorAll('.s102,.s105,.s110')) {
        tile.style.background = 'linear-gradient(to right,'+hex(rgb)+',#0a111a 57%,'+hex(rgb)+')';
    }
}
const profiles = () => ['Performance','Normal',t('Quiet','Silencieux'),t('Fixed speed','Vitesse fixe')];
const groups = () => [t('Intake','Admission'),t('Exhaust','Extraction')];
function fans() {
    if (state.fanCount===1) group=0;
    const explanations = [
        t('Maximizes airflow.','Privilégie le débit d’air.'),
        t('Uses the default controller profile.','Utilise le profil normal du contrôleur.'),
        t('Reduces fan noise.','Réduit le bruit de ventilation.'),
        t('Replaces automatic control for this group.','Remplace la régulation automatique de ce groupe.')];
    return '<h2>'+t('Fan control','Ventilation')+'</h2><div class="segment">'+
        groups().slice(0,state.fanCount===1?1:2).map((name,i)=>choice('group-'+i,name,group===i)).join('')+
        '</div><div class="card stack">'+select('profile',t('Profile','Profil'),profiles().map((p,i)=>[i,p]),profile)+
        (profile===3?slider('fixed',t('Fixed speed','Puissance fixe'),30,fixed):'')+
        '<p>'+explanations[profile]+'</p></div><p>'+t('Only the selected fan group will change. Check RPM and case temperature after each adjustment.',
            'Seul le groupe choisi recevra la commande. Vérifie les tours par minute et la température après chaque changement.')+'</p>';
}
function vents() {
    return '<h2>'+t('Motorized vents','Volets motorisés')+'</h2><p>'+
        t('This moves all four front vents together. Keep the area around the vents clear.',
          'La commande agit sur les quatre volets de façade. Vérifie que rien ne gêne leur mouvement.')+'</p>'+
        '<div class="card stack">'+act('open',icon('vents')+t('Open vents','Ouvrir les volets'),'primary',!state.paired)+
        act('closeVents',t('Close vents','Fermer les volets'),'',!state.paired)+'</div><p class="warning">'+
        t('Monitor airflow and temperature after closing the vents. The controller does not report their position continuously.',
          'Après la fermeture, surveille le débit d’air et la température. Le contrôleur ne signale pas la position des volets en continu.')+'</p>';
}
function actions() {
    const el = $('.actions');
    if (!state.paired) {
        el.innerHTML = act('connect',t('Connect to a case','Connecter mon boîtier')+icon('arrow'),'primary');
    } else if (view==='light') {
        el.innerHTML = act('apply',t('Apply lighting','Appliquer l’éclairage'),'primary')+
            act('stop',t('Stop','Arrêter'),'',!state.playing)+act('off',icon('power')+t('Off','Éteindre'));
    } else if (view==='fan') {
        el.innerHTML = act('fan',t('Apply fan settings','Appliquer la ventilation'),'primary',!state.fanCount);
    } else el.innerHTML = '';
}

function openModal(id, title, content, closable=true) {
    modal=id;
    $('#modal').innerHTML = '<div class="modalTop"><h2 id="modalHeading">'+escapeHtml(title)+'</h2>'+
        (closable ? `<button class="square" data-action="dismiss" aria-label="${t('Close','Fermer')}">${icon('close')}</button>` : '')+
        '</div>'+content+'<p id="feedback" role="status"></p>';
    if (!dialogue.open) dialogue.showModal();
}
function dismiss() {
    modal='';
    confirmAction=null;
    dialogue.close();
    $('#modal').replaceChildren();
}
function ask(title,note,cta,payload,destructive=false) {
    confirmAction=payload;
    openModal('confirm',title,'<p>'+escapeHtml(note)+'</p><div class="row">'+
        act('dismiss',t('Cancel','Annuler'))+act('confirm',escapeHtml(cta),destructive?'danger':'primary')+'</div>');
}
function settings() {
    const update=state.update ? `<a href="https://github.com/ugomeguerditchian/Quadstellar-Local/releases/latest/download/Quadstellar-Linux-arm64.tar.gz" rel="noreferrer noopener" target="_blank">${t('Download', 'Télécharger')} v${escapeHtml(state.update)} · Linux ARM64</a>` : '';
    openModal('settings',t('Settings','Réglages'),
        select('language',t('Language','Langue'),[['system',t('System','Système')],['en','English'],['fr','Français']],state.language)+
        '<label class="line">'+t('Check GitHub for updates daily','Vérifier les mises à jour GitHub chaque jour')+
        `<input type="checkbox" id="automatic" ${state.autoUpdate?'checked':''}></label>`+
        update+act('update',t('Check now','Vérifier maintenant'))+
        '<hr><p>'+t('Closing this tab keeps Studio running. Quit to stop the local service.',
            'Fermer cet onglet laisse le Studio actif. Quitter arrête le service local.')+'</p>'+
        act('quit',t('Quit app','Quitter complètement'),'danger'));
}
function showConnection() {
    if (state.paired) {
        openModal('connect',state.direct ? t('Direct connection','Connexion directe') : t('Phone paired','Téléphone associé'),
            '<p>'+escapeHtml(state.status)+'</p><div class="line">'+t('Case address','Adresse du boîtier')+
            '<code>'+escapeHtml(state.caseIp)+'</code></div>'+
            (state.firmware?'<div class="line">'+t('Firmware','Micrologiciel')+'<code>'+escapeHtml(state.firmware)+'</code></div>':'')+
            act('forget',t('Forget connection','Oublier la connexion'),'danger'));
        return;
    }
    if (state.invite) {
        const {ip,pin}=state.invite;
        openModal('connect',t('Pair my phone','Associer mon téléphone'),
            '<p>'+t('In the Android app, go to PC → Pair my PC. Enter the address and code below within five minutes.',
                'Sur Android, ouvre PC → Relier mon PC. Saisis cette adresse et ce code dans les cinq minutes.')+
            '</p><hr><span>'+t('PC IPv4 address','Adresse IPv4 du PC')+'</span><code>'+escapeHtml(ip)+
            '</code><span>'+t('PC code','Code du PC')+'</span><code>'+escapeHtml(pin.match(/.{1,4}/g).join(' '))+
            '</code><p>'+t('Keep this tab visible to confirm the six digits.','Garde cet onglet visible pour confirmer les six chiffres.')+
            '</p>'+act('cancelInvite',t('Cancel invitation','Annuler l’invitation')));
        return;
    }
    if (!state.adapters.some(a=>a.ip===adapter)) adapter=state.adapters[0]?.ip||'';
    const network = state.adapters.length ? select('adapter',t('Home network adapter','Interface du réseau local'),
        state.adapters.map(a=>[a.ip,a.name+' · '+a.ip]),adapter) :
        '<p class="warning">'+t('Connect to your home network first.','Connecte-toi d’abord au réseau de la maison.')+'</p>';
    openModal('connect',t('Connect case','Connecter le boîtier'),
        '<div class="segment">'+choice('direct',t('Direct IP','Adresse IP'),direct)+choice('phone','Android',!direct)+'</div>'+network+
        (direct ?
            '<label class="field">'+t('Case IPv4 address','Adresse IPv4 du boîtier')+
            '<input type="text" inputmode="decimal" autocomplete="off" id="ip" maxlength="15" placeholder="192.168.1.40"></label><p>'+
            t('The case must already be on the same local network. Find its address in your router’s device list.',
              'Le boîtier doit déjà être sur le même réseau local. Son adresse figure dans les appareils de ta box.')+'</p><p class="warning">'+
            t('Pairing directly may replace an existing phone association. If Android already works, use the Android tab instead.',
              'L’association directe peut remplacer celle du téléphone. Si Android fonctionne déjà, utilise l’onglet Android.')+'</p>'+
            act('pair',t('Continue','Continuer'),'primary',!adapter)
        : '<p>'+t('Use the case pairing already saved on your Android phone. Keep both devices on the same home network.',
            'Réutilise l’association du boîtier enregistrée sur le téléphone Android. Garde les deux appareils sur le même réseau local.')+
            '</p>'+act('invite',t('Show PC code','Afficher le code du PC'),'primary',!adapter)));
}
function showApproval() {
    approvalCode=state.approval;
    openModal('approval',t('Allow this phone?','Autoriser ce téléphone ?'),
        '<p>'+t('Approve only if these six digits match your Android screen. The request expires after 45 seconds.',
                  'Accepte uniquement si ces six chiffres correspondent à ceux sur Android. La demande expire au bout de 45 secondes.')+
        '</p><code class="approval">'+escapeHtml(approvalCode)+'</code><div class="row">'+
        act('deny',t('Reject','Refuser'))+act('allow',t('Codes match','Les codes correspondent'),'primary')+'</div>',false);
}
dialogue.addEventListener('cancel',e=>{
    e.preventDefault();
    if (modal!=='approval') dismiss();
});
document.addEventListener('click',e=>{
    const button = e.target.closest('button[data-action]');
    if (!button || button.disabled || !ready || busy) return;
    const [action,value] = button.dataset.action.split('-');
    const lightCommand = {op:'apply',mode:mode(),rgb,brightness,speed,zones:scope==='zones',colors:[...colors],on:true};
    switch (action) {
        case 'view': view=value; draw(); break;
        case 'scope': scope=value; phase=0; dirty=true; draw(); break;
        case 'effect': modes.studio=Number(value); phase=0; dirty=true; draw(); break;
        case 'motion': paused=!paused; draw(); break;
        case 'color': rgb=parseInt(button.dataset.color.slice(1),16); dirty=true; draw(); break;
        case 'refresh': send({op:'refresh'}); break;
        case 'group': group=Number(value); draw(); break;
        case 'connect': showConnection(); break;
        case 'direct': case 'phone': direct=action==='direct'; showConnection(); break;
        case 'settings': settings(); break;
        case 'update': send({op:'update'}); break;
        case 'dismiss': dismiss(); break;
        case 'confirm': {
            if (!confirmAction) break;
            const data=confirmAction;
            dismiss();
            send(data,()=>{ if (data.op==='apply') dirty=false; });
            break;
        }
        case 'invite': send({op:'invite',local:adapter},showConnection); break;
        case 'cancelInvite': send({op:'forget',confirm:true},dismiss); break;
        case 'allow': case 'deny':
            send({op:'approve',check:approvalCode,confirm:action==='allow'},dismiss);
            break;
        case 'pair': {
            const ip=$('#ip').value.trim();
            if (!/^(?:\d{1,3}\.){3}\d{1,3}$/.test(ip) || ip.split('.').some(s=>+s>255) || ip===adapter) {
                notice(t('Enter your case’s IPv4 address.','Saisis l’adresse IPv4 du boîtier.'),true);
                break;
            }
            ask(t('Pair with ','Associer le boîtier ')+ip+'?',
                t('Only continue for your own case. Direct pairing may replace your phone association. Use Android pairing to keep it.',
                  'Continue uniquement pour ton propre boîtier. L’association directe peut remplacer celle du téléphone. Pour la conserver, choisis Android.'),
                t('Pair case','Associer'),{op:'pair',local:adapter,ip,confirm:true});
            break;
        }
        case 'forget':
            ask(t('Forget connection?','Oublier la connexion ?'),
                t('Stops Studio and removes the connection on this computer. Your case Wi-Fi settings stay unchanged.',
                  'Arrête le Studio et retire la connexion sur cet ordinateur. Le Wi-Fi du boîtier reste inchangé.'),
                t('Forget','Oublier'),{op:'forget',confirm:true},true);
            break;
        case 'fan': {
            const selection=groups()[group]+' · '+profiles()[profile]+(profile===3?' · '+fixed+'%':'');
            ask(t('Change fan settings?','Modifier la ventilation ?'),selection+'. '+
                t('Check airflow, fan speed and temperature after applying this profile.',
                  'Contrôle le débit d’air, les tours par minute et la température après ce changement.'),
                t('Apply','Appliquer'),{op:'fan',group,profile,speed:fixed,confirm:true});
            break;
        }
        case 'open': case 'closeVents': {
            const open=action==='open';
            ask(open?t('Open all four vents?','Ouvrir les quatre volets ?'):t('Close all four vents?','Fermer les quatre volets ?'),
                t('Make sure all vents can move freely. Keep fingers clear and check the case temperature afterward.',
                  'Assure-toi que les quatre volets peuvent bouger librement. Garde les doigts à distance puis surveille la température.'),
                open?t('Open','Ouvrir'):t('Close','Fermer'),{op:'vents',open,confirm:true});
            break;
        }
        case 'apply':
            if (mode()===20) ask(t('Enable motherboard control?','Passer à la carte mère ?'),
                t('Check that the sync cable is connected.','Vérifie que le câble de synchronisation est branché.'),
                t('Enable','Activer'),lightCommand);
            else send(lightCommand,()=>{dirty=false;phase=0;});
            break;
        case 'off': send({...lightCommand,mode:0,on:false,zones:false}); break;
        case 'stop': send({op:'stop'}); break;
        case 'quit':
            ask(t('Quit Quadstellar Local?','Quitter Quadstellar Local ?'),
                t('Studio playback and phone control will stop.','Le Studio et la commande par téléphone vont s’arrêter.'),
                t('Quit','Quitter'),{op:'quit',confirm:true},true);
            break;
    }
});
document.addEventListener('change',e=>{
    const {id,value}=e.target;
    if (id==='language') send({op:'language',language:value});
    if (id==='automatic') send({op:'autoUpdate',enabled:e.target.checked});
    if (id==='profile') {profile=Number(value);draw();}
    if (id==='effect') {modes[scope]=Number(value);dirty=true;phase=0;draw();}
    if (id==='adapter') adapter=value;
});
document.addEventListener('input',e=>{
    const {id,type,value}=e.target;
    if(type==='range') {
        $('#'+id+'Value').textContent=value+'%';
        if(id==='fixed') {fixed=Number(value);return;}
        if(id==='brightness') brightness=Number(value);
        if(id==='speed') speed=Number(value);
    } else if(type==='color') {
        const color=parseInt(value.slice(1),16);
        if(id==='rgb') {
            rgb=color; tintSwatches(); loadSamples();
            for(const tile of document.querySelectorAll('[data-color]'))
                tile.setAttribute('aria-pressed',tile.dataset.color===value);
        } else colors[Number(id.slice(-1))]=color;
    } else return;
    dirty=true;
    paint();
});


// The preview samples the same Studio engine that controls the case.
// Native modes approximate the controller, using Android's ColorFlow curves.
const flow = [
        [0,0xff231b, 170,0xff8750, 410,0xffbc68, 840,0xffec94, 1030,0xd3ffa1,
         1230,0x68f693, 1420,0x08e9b5, 1740,0x00d9eb, 2100,0x00c5ff, 2330,0x018cff,
         2470,0x1239ff, 2600,0x7323ff, 2730,0xe012dd, 2880,0xff1364, 2990,0xff1509],
        [0,0x7331ff, 160,0xf716e9, 300,0xff1d88, 470,0xff2e36, 640,0xff864f,
         890,0xffcca0, 1260,0xffe6bc, 1540,0xffefbd, 1660,0xa0f695, 1860,0x22edbd,
         2090,0x0cdeed, 2610,0x00c6ff, 2820,0x0096ff, 2970,0x0052ff],
        [0,0x06e2eb, 220,0x00e4d7, 330,0x00be89, 428,0x102e22, 530,0xf51404,
         660,0xff1810, 790,0xfb16bb, 930,0xff3049, 1130,0xff9770, 1380,0xffde9b,
         1830,0xffedb5, 2140,0xfff1de, 2360,0x84f8ed, 2590,0x13ebed],
        [0,0x4fe9c8, 310,0x19dfe2, 620,0x19c8ff, 920,0x3959ff, 1070,0xba46ff,
         1210,0xff3593, 1400,0xff291e, 1650,0xff8a39, 1970,0xffc563,
         2300,0xffe8a4, 2590,0xffefbd, 2780,0xb6ff96, 2960,0x5af6a2],
        [0,0xb5e784, 290,0x6edd81, 650,0x11df94, 960,0x06d6c6,
         1220,0x00aefc, 1600,0x006dff, 1890,0x073afa, 2130,0x1412ee,
         2280,0x6920ff, 2400,0xe417ac, 2490,0xff1608, 2650,0xff7931, 2870,0xffdb77],
        [0,0xddffd9, 300,0x3df8c4, 530,0x00dfee, 800,0x00a1ff, 1140,0x036dff,
         1450,0x1645ff, 1610,0x4141ff, 1770,0xb729ff, 1900,0xff15ae,
         2050,0xff3420, 2220,0xffa677, 2440,0xffe5b3, 2790,0xfff4da]
    ];
const mix=(from,to,f)=>[16,8,0].reduce((rgb,shift)=>{
    const a=from>>shift&255,b=to>>shift&255;
    return rgb | Math.round(a+(b-a)*f)<<shift;
},0);
const wave=x=>.5+.5*Math.cos(x*Math.PI*2);
function spectrum(hue) {
    const shades=[0xff1e1e,0xffff1e,0x1eff1e,0x1effff,0x1e1eff,0xff1eff];
    let x=hue*6%6;
    return mix(shades[Math.floor(x)],shades[(Math.floor(x)+1)%6],x%1);
}
function nativeColor(id,i,at) {
    const angle=i<4?i*.25:i===4?0:.5;
    let color=scope==='zones'?colors[i]:rgb;
    if(id===20) return 0;
    if ([1,4,5,6,9,10].includes(id)){
        const pulse=wave(at-([4,9].includes(id)?i%2*.5:[5,10].includes(id)?angle:0));
        return mix(0,color,id>=6?.36+.64*pulse**4:.14+.86*pulse);
    }
    if(id===3) {
        const seven=[0xff4249,0xff822b,0xffde43,0x33ee7b,0x29e0ff,0x436bff,0xc054ff];
        const pos=Math.floor(at*7), f=Math.max(0,(at*7-pos-.56)/.44);
        return mix(seven[pos],seven[(pos+1)%7],f*f*(3-2*f));
    }
    if (id===16) return spectrum(at+.44);
    if ([18,19,21].includes(id)){
        const pulse=wave((id===19?angle*2+at:angle-at)+.045);
        if(id===21) color=spectrum(.5+angle+at);
        return mix(0,color,i<4?.2+.8*pulse**3:.6+.4*wave(at));
    }
    if(id===22) {
        const keys=flow[i],ms=at*3070;
        let p=0;
        while(p+2<keys.length && keys[p+2]<=ms) p+=2;
        return mix(keys[p+1],keys[p+3]??keys[1],(ms-keys[p])/((keys[p+2]??3070)-keys[p]));
    }
    return color;
}
function periodSeconds() {
    const id=mode();
    if (id>=100) return effect().period * Math.pow(4,.5-speed/100);
    if (id===22) return 3.07*Math.pow(5,.5-speed/100);
    const fastest={1:1.7,4:1.7,5:1.7,6:1.1,9:1.1,10:1.1,3:4.2,16:2.8,18:2,19:2,21:2};
    return (fastest[id]||0)*Math.pow(5,1-speed/100);
}
function loadSamples() {
    const id=mode(), tag=id+'-'+rgb;
    if(id<100 || sampleKey===tag) return;
    clearTimeout(sampleTimer);
    sampleKey=tag;
    sampleTimer=setTimeout(async()=>{
        try {
            const data=await request({op:'samples',mode:id,rgb});
            if(sampleKey!==tag) return;
            if(!data.ok || !data.frames?.length) throw Error();
            frames=data.frames;
            paint();
        } catch {sampleKey='';frames=null;notice(t('Preview unavailable.','Aperçu indisponible.'),true);}
    },70);
}
const leds=Array.from({length:6},(_,i)=>document.querySelector('[data-light="'+i+'"]'));
const halo=leds.map((_,i)=>document.querySelectorAll('[data-glow="'+i+'"]'));
function paint() {
    if(!ready) return;
    for(let i=0;i<6;i++) {
        let color;
        if(mode()<100) color=nativeColor(mode(),i,phase);
        else if(frames) {
            const x=phase*frames.length,p=Math.floor(x);
            color=mix(frames[p][i],frames[(p+1)%frames.length][i],x-p);
        } else color=0;
        const shade=hex(mix(0,color,brightness/100));
        if(leds[i].getAttribute('fill')===shade) continue;
        leds[i].setAttribute('fill',shade);
        for(const stop of halo[i]) stop.setAttribute('stop-color',shade);
    }
}
function tick(time) {
    if(stopped) return;
    if(time-previousTime>=40) {
        if(ready && !paused && !dialogue.open) {
            const seconds=periodSeconds();
            if(seconds) {
                phase=(phase+Math.min(150,time-previousTime)/(seconds*1000))%1;
                paint();
            }
        }
        previousTime=time;
    }
    requestAnimationFrame(tick);
}
document.addEventListener('visibilitychange',()=>{if(!document.hidden) poll();});
poll();
requestAnimationFrame(tick);
