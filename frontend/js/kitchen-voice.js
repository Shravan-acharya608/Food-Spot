/**
 * Smart Kitchen Assistant — Browser Voice Announcement Engine (Web Speech API)
 * Works directly on the vendor's mobile phone or desktop browser without external soundboxes.
 */
const SPOKEN_CACHE_KEY = "foodspot_spoken_announcements_v1";
const VOICE_PREFS_KEY = "foodspot_voice_prefs_v1";

export class KitchenVoiceAssistant {
  constructor() {
    this.supported = typeof window !== "undefined" && "speechSynthesis" in window;
    this.enabled = false;
    this.speaking = false;
    this.queue = [];
    this.queuedIds = new Set();
    this.spokenIds = this.loadSpokenCache();
    this.prefs = this.loadPrefs();
    this.audioCtx = null;
    this.onStateChange = null;
    this._speakWatchdog = null;
  }

  loadSpokenCache() {
    try {
      const arr = JSON.parse(localStorage.getItem(SPOKEN_CACHE_KEY) || "[]");
      return new Set(Array.isArray(arr) ? arr.slice(-200) : []);
    } catch {
      return new Set();
    }
  }

  saveSpokenCache() {
    try {
      const arr = Array.from(this.spokenIds).slice(-200);
      localStorage.setItem(SPOKEN_CACHE_KEY, JSON.stringify(arr));
    } catch {}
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
      ? initialAnnouncements.filter(a => this.isSpeakable(a) && !this.spokenIds.has(a.id))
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
      .filter(a => this.isSpeakable(a) && !this.spokenIds.has(a.id) && !this.queuedIds.has(a.id))
      .sort((a, b) => (a.createdAt || 0) - (b.createdAt || 0));

    for (const a of pending) {
      this.queuedIds.add(a.id);
      this.queue.push({ id: a.id, text: a.message, type: a.type });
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
      const finish = (markCache = true) => {
        if (finished) return;
        finished = true;
        if (this._speakWatchdog) {
          clearTimeout(this._speakWatchdog);
          this._speakWatchdog = null;
        }
        if (markCache && next.id && !String(next.id).startsWith("manual_")) {
          this.spokenIds.add(next.id);
          this.saveSpokenCache();
        }
        this.queuedIds.delete(next.id);
        this.speaking = false;
        this.notifyChange();
        setTimeout(() => this.drainQueue(), 250);
      };
      this._speakWatchdog = setTimeout(() => finish(false), 12000);
      utter.onend = () => finish(true);
      utter.onerror = () => finish(false);
      window.speechSynthesis.speak(utter);
    } catch {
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
