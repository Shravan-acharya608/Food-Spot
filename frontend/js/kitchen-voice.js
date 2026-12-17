/**
 * Smart Kitchen Assistant — Browser Voice Announcement Engine (Web Speech API)
 * Works directly on the vendor's mobile phone or desktop browser without external soundboxes.
 */
const SPOKEN_CACHE_KEY = "foodspot_spoken_announcements_v1";
const SPOKEN_SEMANTIC_KEY = "foodspot_spoken_semantic_v1";
const VOICE_PREFS_KEY = "foodspot_voice_prefs_v1";

export class KitchenVoiceAssistant {
  constructor() {
    this.supported = typeof window !== "undefined" && "speechSynthesis" in window;
    this.enabled = false;
    this.speaking = false;
    this.queue = [];
    this.queuedIds = new Set();
    this.spokenIds = this.loadCacheSet(SPOKEN_CACHE_KEY);
    this.spokenSemanticKeys = this.loadCacheSet(SPOKEN_SEMANTIC_KEY);
    this.prefs = this.loadPrefs();
    this.audioCtx = null;
    this.onStateChange = null;
    this.onSpokenCallback = null;
    this._speakWatchdog = null;
    this._activeUtterance = null;
  }

  loadCacheSet(key) {
    try {
      const arr = JSON.parse(localStorage.getItem(key) || "[]");
      return new Set(Array.isArray(arr) ? arr.slice(-300) : []);
    } catch {
      return new Set();
    }
  }

  saveSpokenCache() {
    try {
      localStorage.setItem(SPOKEN_CACHE_KEY, JSON.stringify(Array.from(this.spokenIds).slice(-300)));
      localStorage.setItem(SPOKEN_SEMANTIC_KEY, JSON.stringify(Array.from(this.spokenSemanticKeys).slice(-300)));
    } catch {}
  }

  semanticKeyFor(a) {
    if (!a) return "";
    if (a.dedupeKey) return String(a.dedupeKey);
    const type = String(a.type || "").toUpperCase();
    if (a.orderId && (type === "NEW_ORDER" || type === "PREP_START_DUE" || type === "CUSTOMER_ARRIVED")) {
      return `${type}:${a.orderId}`;
    }
    return "";
  }

  hasAlreadySpoken(a) {
    if (!a) return true;
    if (a.id && (this.spokenIds.has(a.id) || this.queuedIds.has(a.id))) return true;
    const sk = this.semanticKeyFor(a);
    return Boolean(sk && (this.spokenSemanticKeys.has(sk) || this.queuedIds.has(sk)));
  }

  markAnnouncementSpoken(item) {
    if (!item || String(item.id || "").startsWith("manual_")) return;
    if (item.id) this.spokenIds.add(item.id);
    if (item.semanticKey) this.spokenSemanticKeys.add(item.semanticKey);
    // Also mark covered order keys when NEW_ORDER already spoke for an order
    if (item.orderId && String(item.type || "").toUpperCase() === "NEW_ORDER") {
      this.spokenSemanticKeys.add(`NEW_ORDER:${item.orderId}`);
      this.spokenSemanticKeys.add(`PREP_START_DUE:${item.orderId}`);
    }
    this.saveSpokenCache();
    if (typeof this.onSpokenCallback === "function" && item.id) {
      try { this.onSpokenCallback(item.id); } catch {}
    }
  }

  loadPrefs() {
    try {
      return {
        rate: 0.98,
        pitch: 1.0,
        volume: 1.0,
        chime: true,
        ...JSON.parse(localStorage.getItem(VOICE_PREFS_KEY) || "{}")
      };
    } catch {
      return { rate: 0.98, pitch: 1.0, volume: 1.0, chime: true };
    }
  }

  savePrefs(next) {
    this.prefs = { ...this.prefs, ...next };
    try {
      localStorage.setItem(VOICE_PREFS_KEY, JSON.stringify(this.prefs));
    } catch {}
  }

  isSpeakable(a) {
    if (!a || !a.id || a.acknowledged) return false;
    const type = String(a.type || "").toUpperCase();
    // Advance bookings and payment-only receipts stay visual in the feed until PREP_START_DUE fires.
    if (type === "ADVANCE_ORDER_SCHEDULED" || type === "PAYMENT_CONFIRMED") return false;
    const triggerAfter = Number(a.triggerAfter || 0);
    if (triggerAfter > Date.now() + 60_000) return false;
    return true;
  }

  enable(initialAnnouncements = []) {
    this.enabled = true;
    if (this.prefs.chime) {
      this.playChime();
    }
    const pending = Array.isArray(initialAnnouncements)
      ? initialAnnouncements.filter(a => this.isSpeakable(a) && !this.hasAlreadySpoken(a))
      : [];
    if (pending.length > 0) {
      this.enqueueAnnouncements(pending);
    } else if (this.supported) {
      try {
        window.speechSynthesis.cancel();
        window.speechSynthesis.resume();
        const unlockUtter = new SpeechSynthesisUtterance("Smart Kitchen Voice Assistant is active.");
        unlockUtter.rate = Number(this.prefs.rate || 0.98);
        unlockUtter.volume = Number(this.prefs.volume || 1.0);
        window.speechSynthesis.speak(unlockUtter);
      } catch {}
    }
    this.notifyChange();
  }

  disable() {
    this.enabled = false;
    this.queue = [];
    this.queuedIds.clear();
    this.speaking = false;
    if (this.supported) {
      try { window.speechSynthesis.cancel(); } catch {}
    }
    this.notifyChange();
  }

  hasSpoken(id) {
    return this.spokenIds.has(id);
  }

  enqueueAnnouncements(announcements = []) {
    if (!this.enabled || !Array.isArray(announcements)) return;
    // Sort chronological ascending so older missed items speak before newer ones
    const pending = announcements
      .filter(a => this.isSpeakable(a) && !this.hasAlreadySpoken(a))
      .sort((a, b) => (a.createdAt || 0) - (b.createdAt || 0));

    for (const a of pending) {
      const sk = this.semanticKeyFor(a);
      this.queuedIds.add(a.id);
      if (sk) this.queuedIds.add(sk);
      this.queue.push({ id: a.id, text: a.message, type: a.type, orderId: a.orderId || "", semanticKey: sk });
    }
    if (pending.length > 0) {
      this.drainQueue();
    }
  }

  speakNow(text, replayId = null) {
    if (!this.supported) return false;
    if (this.prefs.chime && !this.speaking) {
      this.playChime();
    }
    this.queue.push({ id: replayId || ("manual_" + Date.now()), text, type: "MANUAL" });
    if (!this.enabled) {
      this.enabled = true;
      this.notifyChange();
    }
    this.drainQueue();
    return true;
  }

  drainQueue() {
    if (!this.supported || this.speaking || this.queue.length === 0) return;
    const next = this.queue.shift();
    if (!next || !next.text) {
      this.drainQueue();
      return;
    }

    this.speaking = true;
    this.notifyChange();

    if (this.prefs.chime) {
      this.playChime();
    }

    try {
      try { window.speechSynthesis.resume(); } catch {}
      const utter = new SpeechSynthesisUtterance(next.text);
      utter.rate = Number(this.prefs.rate || 0.98);
      utter.pitch = Number(this.prefs.pitch || 1.0);
      utter.volume = Number(this.prefs.volume || 1.0);

      const voices = window.speechSynthesis.getVoices() || [];
      const preferred = voices.find(v => v.lang && v.lang.toLowerCase().startsWith("en-in"))
        || voices.find(v => v.lang && v.lang.toLowerCase().startsWith("en"))
        || voices[0];
      if (preferred) {
        utter.voice = preferred;
        if (preferred.lang) utter.lang = preferred.lang;
      }

      let finished = false;
      const finish = () => {
        if (finished) return;
        finished = true;
        if (this._speakWatchdog) {
          clearTimeout(this._speakWatchdog);
          this._speakWatchdog = null;
        }
        this._activeUtterance = null;
        this.queuedIds.delete(next.id);
        if (next.semanticKey) this.queuedIds.delete(next.semanticKey);
        this.speaking = false;
        this.notifyChange();
        setTimeout(() => this.drainQueue(), 250);
      };

      // Record spoken state immediately before speaking so stalled onend/onerror or polling NEVER repeats the same order
      this.markAnnouncementSpoken(next);
      this._activeUtterance = utter;
      this._speakWatchdog = setTimeout(() => finish(), 25000);
      utter.onend = () => finish();
      utter.onerror = () => finish();
      window.speechSynthesis.speak(utter);
    } catch {
      this.markAnnouncementSpoken(next);
      this.queuedIds.delete(next.id);
      if (next.semanticKey) this.queuedIds.delete(next.semanticKey);
      this._activeUtterance = null;
      if (this._speakWatchdog) {
        clearTimeout(this._speakWatchdog);
        this._speakWatchdog = null;
      }
      this.speaking = false;
      this.notifyChange();
    }

    // Also fire browser Web Notification if tab is hidden and permission granted
    if (document.hidden && "Notification" in window && Notification.permission === "granted") {
      try {
        new Notification("FoodSpot Kitchen Assistant", { body: next.text });
      } catch {}
    }
  }

  playChime() {
    try {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return;
      if (!this.audioCtx) this.audioCtx = new AudioCtx();
      if (this.audioCtx.state === "suspended") {
        this.audioCtx.resume().catch(() => {});
      }
      const osc = this.audioCtx.createOscillator();
      const gain = this.audioCtx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(784, this.audioCtx.currentTime);
      osc.frequency.setValueAtTime(1046.5, this.audioCtx.currentTime + 0.11);
      gain.gain.setValueAtTime(0.08, this.audioCtx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, this.audioCtx.currentTime + 0.3);
      osc.connect(gain);
      gain.connect(this.audioCtx.destination);
      osc.start();
      osc.stop(this.audioCtx.currentTime + 0.3);
    } catch {}
  }

  notifyChange() {
    if (typeof this.onStateChange === "function") {
      this.onStateChange({
        supported: this.supported,
        enabled: this.enabled,
        speaking: this.speaking,
        queuedCount: this.queue.length
      });
    }
  }
}
