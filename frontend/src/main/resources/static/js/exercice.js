let isRecording = false;
document.querySelectorAll('.mot-item').forEach(mot => mot.addEventListener('click', () => ecouterMot(mot)));
document.getElementById('btn-ecouter').addEventListener('click', ecouterPhraseComplete);
document.getElementById('btn-record').addEventListener('click', toggleEnregistrement);
document.getElementById('btn-ma-voix').addEventListener('click', ecouterMaVoix);
let captureBrute = null; // micro seul (formule gratuite) : voir demarrerMicroBrut
let lastRecordedAudioUrl = null;
const relectureBouche = document.getElementById('relecture-bouche');
relectureBouche?.addEventListener('play', arreterVoix);
if (relectureBouche) window.addEventListener('pagehide', () => montrerVideoDeLEssai(null));

function montrerVideoDeLEssai(video) {
    if (!relectureBouche) return;
    const precedente = relectureBouche.getAttribute('src');
    if (precedente) {
        relectureBouche.pause();
        relectureBouche.removeAttribute('src');
        relectureBouche.load();
        URL.revokeObjectURL(precedente);
    }
    if (video?.size) relectureBouche.src = URL.createObjectURL(video);
    document.getElementById('relecture-essai').hidden = !video?.size;
}

const DUREE_MAX = 60000;      // arrêt automatique si l'enfant oublie d'arrêter

// Nutq Plus, avec l'accord des parents : l'enregistreur de la bouche (nutq-enregistreur.js) remplace le micro seul.
// Il filme seulement la zone de la bouche et garde le moment où l'enfant parle. Sans caméra, on revient au micro seul.
let cameraBouche = null;
let cameraPrete = false;
if (document.body.dataset.filmer === 'true' && window.NutqEnregistreur) {
    cameraBouche = NutqEnregistreur.creer(document.getElementById('camera-bouche'), {
        langue: getLangueActive(),
        maxSecondes: 30,
        filmer: true,
        boutonInterne: false,
        onEnregistrement: ({ audio, video }) => {
            changerEtat('analyse');
            envoyerAuBackend(audio, 'lecture.wav', video);
        }
    });
    cameraBouche.pret.then(ok => {
        cameraPrete = ok;
        if (!ok) cameraBouche = null;
    });
}

function getLangueActive() {
    return document.body.getAttribute('data-lang') || 'fr';
}

// --- Écouter le modèle ---
// D'abord la voix modèle du moteur IA (MP3 relayé par le serveur : voix tunisienne en arabe, voix d'enfant
// en français). Si elle ne vient pas, la voix de l'appareil prend le relais.

const ATTENTE_VOIX_MODELE = 6000; // au-delà, la voix de l'appareil lit à la place
let audioModele = null;

function arreterVoix() {
    window.speechSynthesis?.cancel();
    if (audioModele) {
        const audio = audioModele;
        audioModele = null; // avant pause() : une lecture arrêtée ne doit pas passer à la voix de l'appareil
        audio.pause();
        audio.removeAttribute('src');
    }
    surligner(null);
}

// surMot(position) : position du caractère lu dans texte. surDebut() : la lecture commence vraiment.
function parler(texte, vitesse, surMot, surDebut) {
    relectureBouche?.pause();
    arreterVoix();
    const audio = new Audio('/exercice/voix?' + new URLSearchParams({ texte, seance: document.body.dataset.seance }));
    audioModele = audio;
    let commence = false;
    const parAppareil = () => {
        if (audioModele !== audio) return; // une autre lecture a pris la place
        audioModele = null;
        audio.pause();
        audio.removeAttribute('src');
        parlerAvecLAppareil(texte, vitesse, surMot, surDebut);
    };
    const delai = setTimeout(() => { if (!commence) parAppareil(); }, ATTENTE_VOIX_MODELE);
    audio.playbackRate = vitesse < 1 ? Math.max(vitesse, 0.8) : 1; // plus lent, sans changer la voix
    audio.onplaying = () => {
        if (audioModele !== audio || commence) return;
        commence = true;
        clearTimeout(delai);
        document.getElementById('voix-message').classList.add('hidden');
        surDebut?.();
    };
    // Pas de repère mot par mot dans un MP3 : le mot allumé avance avec la durée, au prorata des lettres
    audio.ontimeupdate = () => {
        if (audioModele === audio && surMot && audio.duration > 0) {
            surMot(Math.min(texte.length - 1, Math.floor(texte.length * audio.currentTime / audio.duration)));
        }
    };
    audio.onended = () => {
        if (audioModele === audio) {
            audioModele = null;
            surligner(null);
        }
    };
    audio.onerror = () => { clearTimeout(delai); if (!commence) parAppareil(); };
    audio.play().catch(() => { clearTimeout(delai); if (!commence) parAppareil(); });
}

function parlerAvecLAppareil(texte, vitesse, surMot, surDebut) {
    const lang = getLangueActive();
    const voix = window.speechSynthesis?.getVoices() || [];
    const voixLangue = voix.find(v => v.lang.toLowerCase().startsWith(lang));
    const message = document.getElementById('voix-message');

    const voixAbsente = !window.speechSynthesis || (voix.length > 0 && !voixLangue);
    message.classList.toggle('hidden', !voixAbsente);
    if (voixAbsente) {
        message.innerText = (lang === 'ar' ? "La voix arabe n'est pas installée" : "La voix française n'est pas installée")
            + " sur cet appareil. Demande à un adulte de te lire la phrase.";
        return;
    }

    window.speechSynthesis.cancel();
    const utterance = new SpeechSynthesisUtterance(texte);
    utterance.lang = (lang === 'ar') ? 'ar-SA' : 'fr-FR';
    if (voixLangue) utterance.voice = voixLangue;
    utterance.rate = vitesse;
    utterance.onboundary = event => surMot?.(event.charIndex);
    utterance.onend = utterance.onerror = () => surligner(null);
    window.speechSynthesis.speak(utterance);
    surDebut?.();
}

function surligner(mot) {
    document.querySelectorAll('.mot-item').forEach(element => element.classList.toggle('lu', element === mot));
}

function ecouterMot(buttonElement) {
    parler(buttonElement.getAttribute('data-mot'), 0.75, null, () => surligner(buttonElement));
}

// Chaque mot s'allume quand il est prononcé
function ecouterPhraseComplete() {
    const mots = Array.from(document.querySelectorAll('.mot-item'));
    const debuts = [];
    let texte = '';
    mots.forEach(mot => {
        debuts.push(texte.length);
        texte += mot.getAttribute('data-mot') + ' ';
    });
    parler(texte.trim(), 0.80, position => surligner(mots[debuts.findLastIndex(debut => debut <= position)]));
}

function ecouterMaVoix() {
    if (lastRecordedAudioUrl) {
        relectureBouche?.pause();
        arreterVoix();
        audioModele = new Audio(lastRecordedAudioUrl);
        audioModele.play().catch(() => {});
    }
}

// --- Enregistrer la lecture ---

async function toggleEnregistrement() {
    try {
        if (isRecording) {
            changerEtat('analyse');
            if (captureBrute) await arreterMicroBrut();
            else await cameraBouche.arreter();
            return;
        }
        changerEtat('ouverture', 'Ouverture du micro…');
        montrerVideoDeLEssai(null);
        arreterVoix();
        if (cameraPrete) {
            try {
                await cameraBouche.demarrer();
            } catch (error) {
                cameraBouche.fermer();
                cameraBouche = null;
                cameraPrete = false;
                await demarrerMicroBrut();
            }
        } else {
            await demarrerMicroBrut();
        }
        changerEtat('ecoute');
        document.getElementById('feedback-zone').classList.add('hidden'); // l'ancien résultat ne compte plus
        document.querySelectorAll('.mot-item').forEach(element => colorerMot(element, 'neutre'));
    } catch (error) {
        console.error('Micro indisponible :', error);
        changerEtat('pret', 'Réessayer');
        afficherMessage("Je n'arrive pas à utiliser le micro.", "Demande à un adulte de l'autoriser dans le navigateur, puis réessaie.");
    }
}

// --- Micro seul : la voix BRUTE en WAV, comme la première version de Nutq ---
// Sans réduction de bruit, ni annulation d'écho, ni volume automatique : activés par défaut, ils déforment
// les « s » et les « ch ». Le son est gardé tel quel (fréquence native du micro), sans compression.
// Le micro n'est ouvert que pendant la lecture.

const MODULE_CAPTEUR = new URL("../nutq/enregistreur/capteur-audio.js", document.currentScript.src).href;

async function ouvrirMicroBrut() {
    const brut = { echoCancellation: false, noiseSuppression: false, autoGainControl: false };
    try {
        return await navigator.mediaDevices.getUserMedia({ audio: brut });
    } catch (e) {
        // Si le micro refuse la voix brute, on réessaie avec les réglages normaux au lieu d'échouer
        return await navigator.mediaDevices.getUserMedia({ audio: true });
    }
}

async function demarrerMicroBrut() {
    const stream = await ouvrirMicroBrut();
    const contexte = new AudioContext();
    await contexte.resume();
    const morceaux = [];
    const source = contexte.createMediaStreamSource(stream);
    const muet = contexte.createGain();
    muet.gain.value = 0;
    muet.connect(contexte.destination);
    let capteur;
    try {
        await contexte.audioWorklet.addModule(MODULE_CAPTEUR);
        capteur = new AudioWorkletNode(contexte, 'nutq-capteur-brut');
        capteur.port.onmessage = ev => morceaux.push(ev.data);
    } catch (e) { // ancien navigateur
        capteur = contexte.createScriptProcessor(4096, 1, 1);
        capteur.onaudioprocess = ev => morceaux.push(new Float32Array(ev.inputBuffer.getChannelData(0)));
    }
    source.connect(capteur);
    capteur.connect(muet);
    captureBrute = {
        stream, contexte, morceaux, noeuds: [source, capteur, muet],
        arreterMesure: mesurerVolume(contexte, source),
        arretAuto: setTimeout(() => isRecording && toggleEnregistrement(), DUREE_MAX)
    };
}

async function arreterMicroBrut() {
    const c = captureBrute;
    captureBrute = null;
    if (!c) return;
    clearTimeout(c.arretAuto);
    c.arreterMesure();
    await new Promise(ok => setTimeout(ok, 120)); // les derniers paquets du capteur
    c.noeuds.forEach(n => n.disconnect());
    c.stream.getTracks().forEach(piste => piste.stop()); // libère le micro
    const frequence = c.contexte.sampleRate;
    c.contexte.close();
    const total = c.morceaux.reduce((somme, m) => somme + m.length, 0);
    const tout = new Float32Array(total);
    let k = 0;
    for (const m of c.morceaux) { tout.set(m, k); k += m.length; }
    await envoyerAuBackend(enWav(tout, frequence), 'lecture.wav', null);
}

function enWav(echantillons, frequence) {
    const n = echantillons.length, tampon = new ArrayBuffer(44 + n * 2), v = new DataView(tampon);
    const ecrire = (o, texte) => { for (let i = 0; i < texte.length; i++) v.setUint8(o + i, texte.charCodeAt(i)); };
    ecrire(0, 'RIFF'); v.setUint32(4, 36 + n * 2, true); ecrire(8, 'WAVE'); ecrire(12, 'fmt ');
    v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true); v.setUint32(24, frequence, true);
    v.setUint32(28, frequence * 2, true); v.setUint16(32, 2, true); v.setUint16(34, 16, true); ecrire(36, 'data');
    v.setUint32(40, n * 2, true);
    for (let i = 0; i < n; i++) {
        const x = Math.max(-1, Math.min(1, echantillons[i]));
        v.setInt16(44 + i * 2, x < 0 ? x * 0x8000 : x * 0x7fff, true);
    }
    return new Blob([tampon], { type: 'audio/wav' });
}

function changerEtat(etat, texte) {
    const btn = document.getElementById('btn-record');
    isRecording = etat === 'ecoute';
    btn.dataset.etat = etat;
    btn.disabled = etat === 'analyse' || etat === 'ouverture';
    const microActif = etat === 'ouverture' || isRecording;
    document.querySelectorAll('.mot-item, #btn-ecouter').forEach(b => { b.disabled = microActif; });
    document.getElementById('btn-ma-voix').disabled = microActif || !lastRecordedAudioUrl;
    document.getElementById('record-text').innerText = texte || { pret: 'Je lis', ecoute: "J'ai fini", analyse: "J'écoute..." }[etat];
}

// L'anneau du bouton grandit avec la voix : l'enfant voit que le micro l'entend
function mesurerVolume(contexte, source) {
    const analyseur = contexte.createAnalyser();
    source.connect(analyseur);
    const donnees = new Float32Array(analyseur.fftSize);
    const btn = document.getElementById('btn-record');
    const minuterie = setInterval(() => {
        if (contexte.state !== 'running') return;
        analyseur.getFloatTimeDomainData(donnees);
        const volume = Math.sqrt(donnees.reduce((somme, v) => somme + v * v, 0) / donnees.length);
        btn.style.setProperty('--volume', Math.min(1, volume * 6).toFixed(2));
    }, 60);
    return () => {
        clearInterval(minuterie);
        source.disconnect(analyseur);
        btn.style.removeProperty('--volume');
    };
}

// video : la bouche filmée (Nutq Plus, avec l'accord des parents), sinon null
async function envoyerAuBackend(audioBlob, nomFichier, video) {
    montrerVideoDeLEssai(video);
    // Sauvegarde locale pour le bouton "Écouter ma voix"
    if (lastRecordedAudioUrl) URL.revokeObjectURL(lastRecordedAudioUrl);
    lastRecordedAudioUrl = URL.createObjectURL(audioBlob);
    document.getElementById('btn-ma-voix').disabled = false;

    const formData = new FormData();
    formData.append('audio', audioBlob, nomFichier);
    formData.append('etape', document.body.getAttribute('data-etape'));
    formData.append('seance', document.body.dataset.seance);
    if (video && video.size) formData.append('video', video, 'bouche.webm');

    try {
        const response = await fetch('/api/analyser-audio', { method: 'POST', body: formData });
        if (response.status === 409) {
            afficherMessage("La séance a changé.", "Reviens à la carte pour ouvrir l’exercice en cours.");
            return;
        }
        if (response.status === 503) {
            afficherMessage("Le moteur de Nutq est indisponible.", "Réessaie quand le moteur sera prêt.");
            return;
        }
        if (!response.ok) throw new Error('HTTP ' + response.status);
        afficherResultats(await response.json());
    } catch (error) {
        console.error('Erreur :', error);
        afficherMessage("Oups, je n'ai pas pu écouter ta lecture.", "Réessaie dans un instant.");
    } finally {
        changerEtat('pret', 'Relire');
    }
}

function afficherMessage(message, astuce) {
    const astuceEl = document.getElementById('feedback-astuce');
    document.getElementById('feedback-message').innerText = message;
    astuceEl.innerText = astuce || '';
    astuceEl.classList.toggle('hidden', !astuce);
    document.getElementById('schema-bouche-box')?.classList.add('hidden');
    afficherFautes([]);
    afficherVideoConseil(null);
    document.getElementById('etoiles-exercice').classList.add('hidden');
    document.getElementById('etoiles-message').innerText = '';
    afficherDetailsRetour(null);
    document.getElementById('feedback-zone').dataset.genre = '';
    document.getElementById('feedback-zone').classList.remove('hidden');
    montrerFeedback();
}

// Le résultat apparaît sous les mots : on l'amène à l'écran
function montrerFeedback() {
    document.getElementById('feedback-zone').scrollIntoView({ block: 'nearest' });
}

const STYLES_MOT = {
    neutre: ['bg-[#FDFBF7]', 'border-slate-200'],
    ok: ['bg-emerald-50', 'border-emerald-400'],
    erreur: ['bg-amber-50', 'border-amber-400'],
    doute: ['bg-slate-100', 'border-slate-400', 'border-dashed'] // pas sûr d'avoir bien entendu
};

function colorerMot(element, statut) {
    Object.values(STYLES_MOT).forEach(classes => element.classList.remove(...classes));
    element.classList.add(...STYLES_MOT[statut]);
    effacerSoulignement(element);
}

// Formule gratuite : on souligne l'endroit de l'erreur dans le mot lui-même, sans changer ses lettres
function effacerSoulignement(element) {
    element.querySelectorAll('.souligne').forEach(s => s.replaceWith(...s.childNodes));
    element.normalize();
}

// morceaux : le mot coupé par le moteur, { etat: 'souligne' ou 'neutre', texte }
function soulignerErreur(element, morceaux) {
    const liaison = /[\u0640\u200c\u200d]/; // traits d'attache ajoutés aux morceaux arabes : pas des lettres du mot
    const lettres = texte => Array.from(texte).filter(c => !liaison.test(c));
    const marques = morceaux.flatMap(m => lettres(m.texte).map(() => m.etat === 'souligne'));
    const syllabes = Array.from(element.children).filter(e => !e.classList.contains('absolute'));
    const mot = lettres(syllabes.map(e => e.textContent).join('')).length;
    const toutLeMot = marques.length !== mot || !marques.includes(true); // endroit inconnu
    let i = 0;
    syllabes.forEach(syllabe => {
        const parties = [];
        Array.from(syllabe.textContent).forEach(c => {
            const rouge = toutLeMot || (liaison.test(c) ? marques[Math.max(i - 1, 0)] : marques[i++]);
            const derniere = parties[parties.length - 1];
            if (derniere && derniere.rouge === rouge) derniere.texte += c;
            else parties.push({ rouge, texte: c });
        });
        syllabe.replaceChildren(...parties.map(p => {
            if (!p.rouge) return document.createTextNode(p.texte);
            const s = document.createElement('span');
            s.className = 'souligne';
            s.textContent = p.texte;
            return s;
        }));
    });
}

function afficherResultats(data) {
    const motElements = document.querySelectorAll('.mot-item');
    motElements.forEach(element => colorerMot(element, 'neutre'));

    if (data.retour) { // moteur IA : le retour de la première version de Nutq
        afficherRetour(data, motElements);
        return;
    }

    if (data.confiance < 0.70) {
        afficherMessage("Je n'ai pas très bien entendu, on la relit ensemble tout doucement ?");
        return;
    }

    data.motsStatuts.forEach((statut, index) => {
        if (motElements[index]) colorerMot(motElements[index], statut === 'ok' ? 'ok' : 'erreur');
    });

    afficherMessage(data.feedbackMessage, data.astuceTactile);
    afficherEtoiles(data.etoiles, data.etoilesSeance);
    afficherFautes(data.messagesFautes || []);
    afficherVideoConseil(data.videoConseil);
    document.getElementById('schema-bouche-box')?.classList.toggle('hidden', !data.erreurDetectee);
    montrerFeedback();
}

// Lettres du mot, colorées comme dans la première version. Chaque état a une couleur ET un soulignement
// différent, pour les enfants qui distinguent mal les couleurs. Ni marge ni bordure (écriture arabe attachée).
const STYLES_LETTRES = {
    juste: 'color:#1b8a3a',
    remplace: 'color:#d97706;background:#d9770626;text-decoration:underline solid 4px',
    oublie: 'color:#c0262d;background:#c0262d1f;text-decoration:underline dotted 4px',
    ajoute: 'color:#8b5cf6;background:#8b5cf626;font-size:.6em;vertical-align:super',
    incertain: 'color:#7a7a7a;text-decoration:underline dashed 3px',
    neutre: ''
};

function afficherRetour(data, motElements) {
    const r = data.retour;
    const statuts = data.motsStatuts || [];
    // Formule gratuite : l'endroit de l'erreur seulement ; Nutq Plus : le mot en couleurs, sous les mots
    const gratuit = (r.mots || []).some(m => (m.morceaux || []).some(p => p.etat === 'souligne'));
    statuts.forEach((statut, index) => {
        if (motElements[index]) colorerMot(motElements[index], STYLES_MOT[statut] ? statut : 'erreur');
        if (gratuit && statut === 'erreur' && motElements[index]) soulignerErreur(motElements[index], r.mots[index]?.morceaux || []);
    });
    const compte = statuts.length > 0 && !statuts.includes('doute'); // dans le doute, on ne compte rien
    afficherMessage(r.titre, r.conseil);
    document.getElementById('feedback-zone').dataset.genre = r.genre;
    if (compte) afficherEtoiles(data.etoiles, data.etoilesSeance);
    afficherFautes(r.messages || []);
    afficherDetailsRetour(gratuit ? null : r);
    afficherVideoConseil(data.videoConseil, r.introVideo);
    document.getElementById('schema-bouche-box')?.classList.add('hidden'); // la première version n'en montre pas
    montrerFeedback();
}

// Le mot en couleurs, la note sur le gris, « Pour l'orthophoniste », et « Entendu : /…/ »
function afficherDetailsRetour(r) {
    const mots = document.getElementById('retour-mots');
    if (mots) {
        const enfants = [];
        (r?.mots || []).forEach((mot, i) => {
            if (i) enfants.push(document.createTextNode(' '));
            const b = document.createElement('b');
            (mot.morceaux || []).forEach(m => {
                const span = document.createElement('span');
                span.textContent = m.texte;
                span.style.cssText = STYLES_LETTRES[m.etat] ?? '';
                b.append(span);
            });
            enfants.push(b);
        });
        mots.replaceChildren(...enfants);
        mots.classList.toggle('hidden', enfants.length === 0);
    }
    for (const [id, texte] of [['retour-gris', r?.noteGris], ['retour-ortho', r?.pourOrthophoniste], ['retour-entendu', r?.entendu]]) {
        const el = document.getElementById(id);
        if (!el) continue;
        el.textContent = texte || '';
        el.classList.toggle('hidden', !texte);
    }
}

// Chaque faute, dite simplement : l'enfant sait quelle lettre reprendre
function afficherFautes(messages) {
    const liste = document.getElementById('feedback-fautes');
    if (!liste) return;
    liste.replaceChildren(...messages.map(message => {
        const ligne = document.createElement('li');
        ligne.textContent = message;
        return ligne;
    }));
    liste.classList.toggle('hidden', messages.length === 0);
}

// Nutq Plus : la vidéo YouTube choisie pour cette faute (lecteur youtube-nocookie)
function afficherVideoConseil(video, intro) {
    const zone = document.getElementById('video-conseil');
    if (!zone) return;
    const titre = document.getElementById('video-conseil-titre');
    if (titre) titre.textContent = intro || "📺 Regarde cette vidéo pour t'aider";
    const lecteur = document.getElementById('video-conseil-lecteur');
    const adresse = video && /^https:\/\/www\.youtube-nocookie\.com\/embed\/[\w-]+$/.test(video.urlIntegration)
        ? video.urlIntegration : null;
    if (!adresse) {
        zone.classList.add('hidden');
        lecteur.removeAttribute('src');
        return;
    }
    if (lecteur.getAttribute('src') !== adresse) lecteur.src = adresse;
    const source = document.getElementById('video-conseil-source');
    source.textContent = video.titre || 'la vidéo';
    const plus = document.getElementById('video-conseil-plus');
    if (plus) plus.textContent = (video.choisieParOrthophoniste ? " · choisie par l'orthophoniste" : '') + ' · à regarder avec un adulte';
    source.href = /^https:\/\/(www\.)?(youtube\.com|youtu\.be)\//.test(video.url || '') ? video.url : 'https://www.youtube.com/';
    zone.classList.remove('hidden');
}

// Le serveur renvoie le meilleur résultat de l'exercice : les étoiles ne baissent jamais.
function afficherEtoiles(gagnees, totalSeance) {
    const zone = document.getElementById('etoiles-exercice');
    zone.querySelectorAll('.etoile').forEach((etoile, index) => etoile.classList.toggle('gagnee', index < gagnees));
    zone.setAttribute('aria-label', gagnees + ' étoiles sur 3');
    zone.classList.remove('hidden');
    document.getElementById('etoiles-seance').innerText = totalSeance;
    document.getElementById('etoiles-message').innerText = gagnees < 3
        ? 'Tu peux relire pour gagner une étoile de plus, ou continuer.'
        : 'Les 3 étoiles sont à toi !';
}
