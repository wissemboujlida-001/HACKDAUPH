let mediaRecorder;
let audioChunks = [];
let isRecording = false;
let lastRecordedAudioUrl = null;
let volumeMax = null; // null si le volume ne peut pas être mesuré

const DUREE_MAX = 60000;      // arrêt automatique si l'enfant oublie d'arrêter
const VOLUME_SILENCE = 0.005; // en dessous, le micro n'a rien capté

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
    window.speechSynthesis.cancel();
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
    arreterVoix();
    const audio = new Audio('/exercice/voix?' + new URLSearchParams({ texte: texte }));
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
    const voix = window.speechSynthesis.getVoices();
    const voixLangue = voix.find(v => v.lang.toLowerCase().startsWith(lang));
    const message = document.getElementById('voix-message');

    const voixAbsente = voix.length > 0 && !voixLangue;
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
        arreterVoix();
        new Audio(lastRecordedAudioUrl).play();
    }
}

// --- Enregistrer la lecture ---

async function toggleEnregistrement() {
    if (cameraBouche && cameraPrete) {
        if (isRecording) {
            changerEtat('analyse');
            cameraBouche.arreter(); // envoie l'audio et la vidéo de la bouche (onEnregistrement)
        } else {
            arreterVoix(); // le modèle se tait pendant que l'enfant lit
            changerEtat('ecoute');
            document.getElementById('feedback-zone').classList.add('hidden');
            document.querySelectorAll('.mot-item').forEach(element => colorerMot(element, 'neutre'));
            cameraBouche.demarrer();
        }
        return;
    }
    if (isRecording) {
        mediaRecorder.stop();
        changerEtat('analyse');
        return;
    }

    const btn = document.getElementById('btn-record');
    btn.disabled = true; // évite un double démarrage pendant la demande d'autorisation
    arreterVoix();
    try {
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
        mediaRecorder = new MediaRecorder(stream);
        audioChunks = [];
        const arreterMesure = mesurerVolume(stream);
        const arretAuto = setTimeout(() => isRecording && toggleEnregistrement(), DUREE_MAX);
        mediaRecorder.ondataavailable = event => audioChunks.push(event.data);
        mediaRecorder.onstop = () => {
            clearTimeout(arretAuto);
            arreterMesure();
            stream.getTracks().forEach(piste => piste.stop()); // libère le micro
            if (volumeMax !== null && volumeMax < VOLUME_SILENCE) {
                changerEtat('pret', 'Réessayer');
                afficherMessage("Je n'ai rien entendu.", 'Approche-toi du micro et lis un peu plus fort.');
            } else {
                envoyerAudioAuBackend();
            }
        };
        mediaRecorder.start();
        changerEtat('ecoute');
        document.getElementById('feedback-zone').classList.add('hidden'); // l'ancien résultat ne compte plus
        document.querySelectorAll('.mot-item').forEach(element => colorerMot(element, 'neutre'));
    } catch (error) {
        console.error('Micro indisponible :', error);
        changerEtat('pret', 'Réessayer');
        afficherMessage("Je n'arrive pas à utiliser le micro.", "Demande à un adulte de l'autoriser dans le navigateur, puis réessaie.");
    }
}

function changerEtat(etat, texte) {
    const btn = document.getElementById('btn-record');
    isRecording = etat === 'ecoute';
    btn.dataset.etat = etat;
    btn.disabled = etat === 'analyse';
    document.getElementById('record-text').innerText = texte || { pret: 'Je lis', ecoute: "J'ai fini", analyse: "J'écoute..." }[etat];
}

// L'anneau du bouton grandit avec la voix : l'enfant voit que le micro l'entend
function mesurerVolume(stream) {
    volumeMax = null;
    if (!window.AudioContext) return () => {};
    const contexte = new AudioContext();
    const analyseur = contexte.createAnalyser();
    contexte.createMediaStreamSource(stream).connect(analyseur);
    const donnees = new Float32Array(analyseur.fftSize);
    const btn = document.getElementById('btn-record');
    const minuterie = setInterval(() => {
        if (contexte.state !== 'running') return;
        analyseur.getFloatTimeDomainData(donnees);
        const volume = Math.sqrt(donnees.reduce((somme, v) => somme + v * v, 0) / donnees.length);
        volumeMax = Math.max(volumeMax ?? 0, volume);
        btn.style.setProperty('--volume', Math.min(1, volume * 6).toFixed(2));
    }, 60);
    return () => {
        clearInterval(minuterie);
        contexte.close();
    };
}

async function envoyerAudioAuBackend() {
    // Le navigateur choisit le format (webm, mp4...) : on garde son vrai type.
    const type = mediaRecorder.mimeType || 'audio/webm';
    const audioBlob = new Blob(audioChunks, { type });
    const extension = type.includes('mp4') ? 'mp4' : type.includes('ogg') ? 'ogg' : 'webm';
    await envoyerAuBackend(audioBlob, 'lecture.' + extension, null);
}

// video : la bouche filmée (Nutq Plus, avec l'accord des parents), sinon null
async function envoyerAuBackend(audioBlob, nomFichier, video) {
    // Sauvegarde locale pour le bouton "Écouter ma voix"
    if (lastRecordedAudioUrl) URL.revokeObjectURL(lastRecordedAudioUrl);
    lastRecordedAudioUrl = URL.createObjectURL(audioBlob);
    document.getElementById('btn-ma-voix').disabled = false;

    const formData = new FormData();
    formData.append('audio', audioBlob, nomFichier);
    formData.append('etape', document.body.getAttribute('data-etape'));
    if (video && video.size) formData.append('video', video, 'bouche.webm');

    try {
        const response = await fetch('/api/analyser-audio', { method: 'POST', body: formData });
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
    erreur: ['bg-amber-50', 'border-amber-400']
};

function colorerMot(element, statut) {
    Object.values(STYLES_MOT).forEach(classes => element.classList.remove(...classes));
    element.classList.add(...STYLES_MOT[statut]);
}

function afficherResultats(data) {
    const motElements = document.querySelectorAll('.mot-item');
    motElements.forEach(element => colorerMot(element, 'neutre'));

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
function afficherVideoConseil(video) {
    const zone = document.getElementById('video-conseil');
    if (!zone) return;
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
