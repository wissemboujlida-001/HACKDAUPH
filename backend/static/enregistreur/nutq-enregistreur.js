/*
 * Nutq — enregistreur de la bouche, pour n'importe quel frontend (HTML, React, Angular, Vue...).
 *
 *   <script src="http://localhost:8000/static/enregistreur/nutq-enregistreur.js"></script>
 *   const rec = NutqEnregistreur.creer(document.getElementById("zone"), {
 *     langue: "fr",              // "fr" ou "ar"
 *     maxSecondes: 8,            // arrêt automatique (8 s pour un mot, 20 s pour une phrase)
 *     filmer: true,              // false = micro seul (pas d'accord du parent)
 *     onEnregistrement: ({ audio, video, secondes }) => { ... },  // audio : Blob WAV ; video : Blob webm ou null
 *     modele: "/nutq/face_mesh/",  // facultatif : où sont les fichiers face_mesh (par défaut ../face_mesh/)
 *     boutonInterne: true          // false : la page garde son propre bouton et appelle rec.demarrer() / rec.arreter()
 *   });
 *   rec.pret.then(ok => ...);    // true quand la caméra et le micro sont ouverts, false s'ils sont refusés
 *   rec.fermer();                // libère la caméra et le micro
 *
 * Ce qu'il fait (tout dans le navigateur, rien n'est envoyé ailleurs) :
 *  - trouve la bouche (MediaPipe Face Mesh, fichiers servis par l'API) et ne filme QUE cette zone ;
 *  - enregistre la voix brute (sans réduction de bruit, qui déforme les « s » et les « ch ») en WAV ;
 *  - coupe la vidéo sur le seul moment où l'enfant parle (+0,2 s avant, +0,25 s après).
 * Le frontend envoie ensuite `audio` et `video` à POST /patients/{p}/seances/{s}/essais (FormData).
 */
(function () {
  "use strict";
  const SCRIPT = document.currentScript;
  // Les fichiers du modèle de visage sont dans le dossier « face_mesh » voisin de celui de ce script :
  //   API Python : /static/enregistreur/nutq-enregistreur.js -> /static/face_mesh/
  //   Spring Boot : /nutq/enregistreur/nutq-enregistreur.js  -> /nutq/face_mesh/
  let baseModele = SCRIPT ? new URL("../face_mesh/", SCRIPT.src).href : "/static/face_mesh/";

  const TEXTES = {
    fr: { pret: "🎥 Appuie et parle", micro: "🎙️ Appuie et parle", stop: "⏹️ J'ai fini",
          aide: "Regarde la caméra : le cadre vert suit ta bouche. Appuie et dis le mot.",
          aideMicro: "Appuie, dis le mot, puis appuie sur « J'ai fini ».",
          trouvee: "✅ Bouche trouvée : seule cette zone est filmée.", cherche: "🔍 Je cherche ta bouche : mets ton visage face à la caméra.",
          fixe: "Détection indisponible : mets ta bouche dans le cadre vert.", attente: "Ouverture de la caméra…",
          refus: "Caméra ou micro refusés : autorise-les dans le navigateur (icône à gauche de l'adresse).",
          envoi: "Envoi…", coupe: "✂️ Je garde seulement le moment où tu parles…" },
    ar: { pret: "🎥 اِضْغَطْ وَتَكَلَّمْ", micro: "🎙️ اِضْغَطْ وَتَكَلَّمْ", stop: "⏹️ اِنْتَهَيْتُ",
          aide: "اُنْظُرْ إِلَى الْكَامِيرَا: الْإِطَارُ الْأَخْضَرُ يَتْبَعُ فَمَكَ. اِضْغَطْ وَقُلِ الْكَلِمَةَ.",
          aideMicro: "اِضْغَطْ، قُلِ الْكَلِمَةَ، ثُمَّ اِضْغَطْ « اِنْتَهَيْتُ ».",
          trouvee: "✅ وَجَدْتُ فَمَكَ: هَذَا الْجُزْءُ فَقَطْ يُصَوَّرُ.", cherche: "🔍 أَبْحَثُ عَنْ فَمِكَ: ضَعْ وَجْهَكَ أَمَامَ الْكَامِيرَا.",
          fixe: "ضَعْ فَمَكَ فِي الْإِطَارِ الْأَخْضَرِ.", attente: "…",
          refus: "اِسْمَحْ لِلْمُتَصَفِّحِ بِاسْتِعْمَالِ الْكَامِيرَا وَالْمِيكْرُوفُونِ.", envoi: "…", coupe: "✂️ …" },
  };
  const LEVRES = [61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267, 0, 37, 39, 40, 185];
  const FIXE = { x: 0.30, y: 0.55, l: 0.40, h: 0.30 };
  const MARGE_AVANT = 0.20, MARGE_APRES = 0.25;

  // ---- Un seul modèle de visage pour toute la page (le charger deux fois en même temps le casse) -------------
  let detecteurPromesse = null, instanceActive = null;
  function chargerScript(src) {
    return new Promise((ok, ko) => {
      if (window.FaceMesh) return ok();
      const s = document.createElement("script"); s.src = src; s.onload = ok; s.onerror = ko; document.head.appendChild(s);
    });
  }
  function detecteur() {
    if (!detecteurPromesse) {
      detecteurPromesse = chargerScript(baseModele + "face_mesh.js").then(async () => {
        const d = new window.FaceMesh({ locateFile: (f) => baseModele + f });
        d.setOptions({ maxNumFaces: 1, refineLandmarks: false, minDetectionConfidence: 0.5, minTrackingConfidence: 0.5 });
        d.onResults((r) => instanceActive && instanceActive._surResultats(r));
        await d.initialize();
        return d;
      });
    }
    return detecteurPromesse;
  }

  // Capture du micro sur le fil audio (AudioWorklet) : aucun morceau perdu même si la page est occupée
  // (détection du visage). Chaque paquet porte son instant (horloge audio) pour synchroniser image et voix.
  const CODE_CAPTEUR = `class NutqCapteur extends AudioWorkletProcessor {
    constructor() { super(); this.paquet = []; this.taille = 0; this.debut = 0; }
    process(entrees) {
      const c = entrees[0] && entrees[0][0];
      if (c) {
        if (!this.taille) this.debut = currentTime;
        this.paquet.push(c.slice(0)); this.taille += c.length;
        if (this.taille >= 2048) {
          const tout = new Float32Array(this.taille); let k = 0;
          for (const p of this.paquet) { tout.set(p, k); k += p.length; }
          this.port.postMessage({ t: this.debut, d: tout }, [tout.buffer]); this.paquet = []; this.taille = 0;
        }
      }
      return true;
    }
  }
  registerProcessor("nutq-capteur", NutqCapteur);`;
  async function brancherMicro(contexte, flux, surPaquet) {
    const source = contexte.createMediaStreamSource(flux), muet = contexte.createGain();
    muet.gain.value = 0; muet.connect(contexte.destination);
    try {
      if (!contexte.nutqCapteur) {
        await contexte.audioWorklet.addModule(URL.createObjectURL(new Blob([CODE_CAPTEUR], { type: "application/javascript" })));
        contexte.nutqCapteur = true;
      }
      const noeud = new AudioWorkletNode(contexte, "nutq-capteur");
      noeud.port.onmessage = (ev) => surPaquet(ev.data.t, ev.data.d);
      source.connect(noeud); noeud.connect(muet);
      return [source, noeud, muet];
    } catch (e) {                                       // ancien navigateur : ScriptProcessor
      const capteur = contexte.createScriptProcessor(4096, 1, 1);
      capteur.onaudioprocess = (ev) => surPaquet(ev.playbackTime - ev.inputBuffer.duration, new Float32Array(ev.inputBuffer.getChannelData(0)));
      source.connect(capteur); capteur.connect(muet);
      return [source, capteur, muet];
    }
  }

  // ---- Outils son -------------------------------------------------------------------------------------------
  function wav(echantillons, frequence) {
    const n = echantillons.length, tampon = new ArrayBuffer(44 + n * 2), v = new DataView(tampon);
    const ecrire = (o, s) => { for (let i = 0; i < s.length; i++) v.setUint8(o + i, s.charCodeAt(i)); };
    ecrire(0, "RIFF"); v.setUint32(4, 36 + n * 2, true); ecrire(8, "WAVE"); ecrire(12, "fmt ");
    v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true); v.setUint32(24, frequence, true);
    v.setUint32(28, frequence * 2, true); v.setUint16(32, 2, true); v.setUint16(34, 16, true); ecrire(36, "data");
    v.setUint32(40, n * 2, true);
    for (let i = 0; i < n; i++) { const x = Math.max(-1, Math.min(1, echantillons[i])); v.setInt16(44 + i * 2, x < 0 ? x * 0x8000 : x * 0x7fff, true); }
    return new Blob([tampon], { type: "audio/wav" });
  }
  function momentDeParole(son, frequence) {          // où l'enfant parle : énergie par tranches de 20 ms
    const pas = Math.round(frequence * 0.02), n = Math.floor(son.length / pas);
    if (n < 5) return null;
    const energie = new Float32Array(n);
    for (let i = 0; i < n; i++) { let e = 0; for (let j = i * pas; j < (i + 1) * pas; j++) e += son[j] * son[j]; energie[i] = Math.sqrt(e / pas); }
    const triee = Array.from(energie).sort((a, b) => a - b), bruit = triee[Math.floor(0.2 * n)], pic = triee[n - 1];
    if (pic < 0.01) return null;
    const seuil = Math.max(bruit * 3, pic * 0.1);
    const voix = (i) => { let k = 0; for (let j = i; j < Math.min(n, i + 5); j++) k += energie[j] > seuil; return k >= 3; };
    let debut = -1, fin = -1;
    for (let i = 0; i < n; i++) if (energie[i] > seuil && voix(i)) { debut = i; break; }
    for (let i = n - 1; i >= 0; i--) if (energie[i] > seuil && voix(Math.max(0, i - 4))) { fin = i + 1; break; }
    if (debut < 0 || fin <= debut) return null;
    return { debut: Math.max(0, debut * 0.02 - MARGE_AVANT), fin: Math.min(son.length / frequence, fin * 0.02 + MARGE_APRES) };
  }

  // ---- Un enregistreur dans un élément de la page -------------------------------------------------------------
  function creer(conteneur, options) {
    const o = Object.assign({ langue: "fr", maxSecondes: 8, filmer: true, boutonInterne: true, onEnregistrement: () => {} }, options || {});
    if (o.modele && !detecteurPromesse) baseModele = o.modele.replace(/\/?$/, "/");   // autre emplacement du modèle
    const T = TEXTES[o.langue] || TEXTES.fr;
    conteneur.innerHTML = `
      <div class="nutq-rec" dir="${o.langue === "ar" ? "rtl" : "ltr"}" style="display:flex;gap:14px;align-items:flex-start;flex-wrap:wrap;font-family:system-ui,sans-serif">
        <div style="display:${o.filmer ? "flex" : "none"};flex-direction:column">
          <div class="ecran" style="position:relative;width:360px;height:270px;border-radius:12px;overflow:hidden;background:#222">
            <div style="position:absolute;inset:0;transform:scaleX(-1)">
              <video class="camera" autoplay muted playsinline style="width:100%;height:100%;object-fit:fill"></video>
              <div class="cadre" style="position:absolute;border:3px solid #2ecc71;border-radius:18px;display:none;box-shadow:0 0 0 999px rgba(0,0,0,.3)"></div>
            </div>
            <div class="point" style="position:absolute;top:8px;left:10px;display:none;font-weight:700;color:#ff4b4b">● REC</div>
          </div>
          <div class="etat" style="font-size:14px;margin-top:6px"></div>
        </div>
        <div style="display:${o.boutonInterne ? "flex" : "none"};flex-direction:column;gap:8px;min-width:200px">
          <button class="bouton" disabled style="font-size:17px;padding:10px 16px;border-radius:10px;border:0;cursor:pointer;color:#fff;background:#ff4b4b">…</button>
          <div class="aide" style="font-size:14px;opacity:.85"></div>
          <video class="apercu" controls playsinline style="width:200px;border-radius:8px;display:none"></video>
        </div>
      </div>`;
    const $ = (c) => conteneur.querySelector("." + c);
    const camera = $("camera"), cadre = $("cadre"), ecran = $("ecran"), point = $("point"), etat = $("etat"),
          bouton = $("bouton"), aide = $("aide"), apercu = $("apercu");
    const toile = document.createElement("canvas"); toile.width = 320; toile.height = 180;
    let flux = null, contexte = null, enCours = false, minuteur = null, dessin = null, ferme = false, noeuds = [];
    let morceaux = [], videoMorceaux = [], images = [], debutAudio = null, derniereImage = 0, enregistreur = null;
    let boite = null, modeFixe = false, vuA = 0;
    const W = () => camera.videoWidth, H = () => camera.videoHeight;
    const zoneFixe = () => ({ x: FIXE.x * W(), y: FIXE.y * H(), l: FIXE.l * W(), h: FIXE.h * H() });

    function placerCadre() {
      const b = boite || (modeFixe ? zoneFixe() : null);
      if (!W() || !b) { cadre.style.display = "none"; return; }
      Object.assign(cadre.style, { display: "block", left: 100 * b.x / W() + "%", top: 100 * b.y / H() + "%",
                                   width: 100 * b.l / W() + "%", height: 100 * b.h / H() + "%" });
    }
    const instance = {
      _surResultats(res) {
        const pts = res.multiFaceLandmarks && res.multiFaceLandmarks[0];
        if (!pts || !W()) { if (performance.now() - vuA > 1000 && !enCours) etat.textContent = T.cherche; return; }
        let x0 = 1, x1 = 0, y0 = 1, y1 = 0;
        for (const i of LEVRES) { const p = pts[i]; x0 = Math.min(x0, p.x); x1 = Math.max(x1, p.x); y0 = Math.min(y0, p.y); y1 = Math.max(y1, p.y); }
        const visage = Math.abs(pts[454].x - pts[234].x) * W();
        let l = Math.max((x1 - x0) * W() * 2.0, visage * 0.85), h = l * 9 / 16;
        if (h < (y1 - y0) * H() * 1.8) { h = (y1 - y0) * H() * 1.8; l = h * 16 / 9; }
        l = Math.min(l, W()); h = Math.min(h, H());
        const c = { x: Math.min(Math.max((x0 + x1) / 2 * W() - l / 2, 0), W() - l), y: Math.min(Math.max((y0 + y1) / 2 * H() - h / 2, 0), H() - h), l, h };
        const k = boite ? 0.35 : 1;
        boite = boite ? { x: boite.x + k * (c.x - boite.x), y: boite.y + k * (c.y - boite.y), l: boite.l + k * (c.l - boite.l), h: boite.h + k * (c.h - boite.h) } : c;
        vuA = performance.now();
        if (!enCours) etat.textContent = T.trouvee;
        placerCadre();
      },
    };

    async function suivreBouche() {
      let d;
      try { d = await detecteur(); } catch (e) {
        console.error("Nutq : détection de la bouche indisponible", e); modeFixe = true; etat.textContent = T.fixe; placerCadre(); return;
      }
      instanceActive = instance; etat.textContent = T.cherche;
      while (!ferme) {
        if (instanceActive === instance && camera.readyState >= 2) { try { await d.send({ image: camera }); } catch (e) {} }
        await new Promise((ok) => setTimeout(ok, 90));
      }
    }

    let signalerPret;
    const pret = new Promise((ok) => { signalerPret = ok; });

    async function ouvrir() {
      aide.textContent = T.attente;
      const audio = { echoCancellation: false, noiseSuppression: false, autoGainControl: false };
      try {
        flux = await navigator.mediaDevices.getUserMedia(o.filmer
          ? { video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: "user" }, audio } : { audio });
      } catch (e) {
        try { flux = await navigator.mediaDevices.getUserMedia({ video: o.filmer, audio: true }); }
        catch (e2) { aide.textContent = T.refus; etat.textContent = T.refus; signalerPret(false); return; }
      }
      if (ferme) { flux.getTracks().forEach((p) => p.stop()); signalerPret(false); return; }
      if (o.filmer) {
        camera.srcObject = flux;
        camera.addEventListener("loadedmetadata", () => { ecran.style.height = Math.round(360 * H() / W()) + "px"; placerCadre(); });
        suivreBouche();
      }
      bouton.disabled = false; bouton.textContent = o.filmer ? T.pret : T.micro; aide.textContent = o.filmer ? T.aide : T.aideMicro;
      signalerPret(true);
    }

    function dessinerBouche() {
      const b = boite || zoneFixe();
      if (W() && H()) toile.getContext("2d").drawImage(camera, b.x, b.y, b.l, b.h, 0, 0, toile.width, toile.height);
      const t = contexte.currentTime;
      if (enCours && W() && t - derniereImage >= 0.038) {
        derniereImage = t; toile.toBlob((bl) => { if (bl) images.push({ t, blob: bl }); }, "image/jpeg", 0.88);
      }
      dessin = requestAnimationFrame(dessinerBouche);
    }

    async function demarrer() {
      if (enCours || !flux) return;
      enCours = true; morceaux = []; videoMorceaux = []; images = []; debutAudio = null; derniereImage = 0;
      contexte = contexte || new AudioContext();
      await contexte.resume();
      noeuds = await brancherMicro(contexte, flux, (t, paquet) => {
        if (!enCours) return;
        if (debutAudio === null) debutAudio = t;                 // instant du 1er échantillon
        morceaux.push(paquet);
      });
      if (o.filmer) {
        dessinerBouche();
        const fluxBouche = toile.captureStream(25);
        flux.getAudioTracks().forEach((p) => fluxBouche.addTrack(p));
        const type = ["video/webm;codecs=vp8,opus", "video/webm;codecs=vp9,opus", "video/webm"]
          .find((t) => window.MediaRecorder && MediaRecorder.isTypeSupported(t)) || "";
        enregistreur = new MediaRecorder(fluxBouche, type ? { mimeType: type } : undefined);
        enregistreur.ondataavailable = (ev) => { if (ev.data.size) videoMorceaux.push(ev.data); };
        enregistreur.start(250);
        point.style.display = "block";
      }
      bouton.textContent = T.stop;
      minuteur = setTimeout(arreter, o.maxSecondes * 1000);
    }

    async function monter(son, frequence, debut, fin, type) {   // vidéo du seul moment de parole, image et voix synchrones
      const choisies = images.filter((im) => im.t - debutAudio >= debut - 0.05 && im.t - debutAudio <= fin + 0.05);
      if (choisies.length < 3) return null;
      const dessins = await Promise.all(choisies.map((im) => createImageBitmap(im.blob)));
      const temps = choisies.map((im) => im.t - debutAudio - debut);
      const extrait = son.subarray(Math.floor(debut * frequence), Math.floor(fin * frequence));
      const tampon = contexte.createBuffer(1, extrait.length, frequence); tampon.copyToChannel(extrait, 0);
      const lecteur = contexte.createBufferSource(), sortieSon = contexte.createMediaStreamDestination();
      lecteur.buffer = tampon; lecteur.connect(sortieSon);
      const g = toile.getContext("2d"); g.drawImage(dessins[0], 0, 0, toile.width, toile.height);
      const sortie = toile.captureStream(25); sortieSon.stream.getAudioTracks().forEach((p) => sortie.addTrack(p));
      const parts = [], rec = new MediaRecorder(sortie, type ? { mimeType: type } : undefined);
      rec.ondataavailable = (ev) => { if (ev.data.size) parts.push(ev.data); };
      const fini = new Promise((ok) => { rec.onstop = ok; });
      rec.start(100);
      const t0 = contexte.currentTime + 0.05, duree = fin - debut;
      lecteur.start(t0);
      await new Promise((ok) => {
        const image = () => {
          const t = contexte.currentTime - t0; let k = 0;
          while (k + 1 < temps.length && temps[k + 1] <= t) k++;
          g.drawImage(dessins[k], 0, 0, toile.width, toile.height);
          if (t >= duree) ok(); else requestAnimationFrame(image);
        };
        requestAnimationFrame(image);
      });
      rec.stop(); await fini; dessins.forEach((d) => d.close());
      return new Blob(parts, { type: rec.mimeType || "video/webm" });
    }

    async function arreter() {
      if (!enCours) return;
      enCours = false; clearTimeout(minuteur); point.style.display = "none";
      bouton.disabled = true; bouton.textContent = T.envoi;
      let video = null;
      if (enregistreur) { const fini = new Promise((ok) => { enregistreur.onstop = ok; }); enregistreur.stop(); await fini; }
      cancelAnimationFrame(dessin);
      noeuds.forEach((n) => n.disconnect());
      const total = morceaux.reduce((s, m) => s + m.length, 0), tout = new Float32Array(total);
      let k = 0; for (const m of morceaux) { tout.set(m, k); k += m.length; }
      const frequence = contexte.sampleRate;
      if (enregistreur) {
        const type = enregistreur.mimeType || "video/webm";
        video = new Blob(videoMorceaux, { type });
        try {
          const moment = momentDeParole(tout, frequence);
          if (moment && debutAudio !== null) {
            etat.textContent = T.coupe;
            const coupe = await monter(tout, frequence, moment.debut, moment.fin, type);
            if (coupe && coupe.size) video = coupe;
          }
        } catch (e) { console.error("Nutq : découpage de la vidéo", e); }
        etat.textContent = boite ? T.trouvee : "";
        if (o.boutonInterne) { apercu.src = URL.createObjectURL(video); apercu.style.display = "block"; }
        enregistreur = null;
      }
      bouton.disabled = false; bouton.textContent = o.filmer ? T.pret : T.micro;
      o.onEnregistrement({ audio: wav(tout, frequence), video, secondes: total / frequence });
    }

    bouton.addEventListener("click", () => (enCours ? arreter() : demarrer()));
    ouvrir();
    return {
      demarrer,
      arreter,
      pret,
      fermer() {
        ferme = true; clearTimeout(minuteur); cancelAnimationFrame(dessin);
        if (instanceActive === instance) instanceActive = null;
        if (flux) flux.getTracks().forEach((p) => p.stop());
        if (contexte) contexte.close();
        signalerPret(false);
        conteneur.innerHTML = "";
      },
    };
  }

  window.NutqEnregistreur = { creer, version: "1.1" };
})();
