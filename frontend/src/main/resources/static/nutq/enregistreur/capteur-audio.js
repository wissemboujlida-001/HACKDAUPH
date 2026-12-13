class NutqCapteur extends AudioWorkletProcessor {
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
registerProcessor("nutq-capteur", NutqCapteur);

class NutqCapteurBrut extends AudioWorkletProcessor {
    process(entrees) {
        const c = entrees[0] && entrees[0][0];
        if (c) this.port.postMessage(c.slice(0));
        return true;
    }
}
registerProcessor("nutq-capteur-brut", NutqCapteurBrut);
