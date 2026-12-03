import { CONFIG, isFirebaseClientConfigured } from "./config.js";
import { initializeApp } from "https://www.gstatic.com/firebasejs/10.12.5/firebase-app.js";
import {
  getAuth,
  GoogleAuthProvider,
  setPersistence,
  browserLocalPersistence,
  onAuthStateChanged,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  sendPasswordResetEmail,
  confirmPasswordReset,
  sendEmailVerification,
  signOut,
  updateProfile
} from "https://www.gstatic.com/firebasejs/10.12.5/firebase-auth.js";
import { getFirestore } from "https://www.gstatic.com/firebasejs/10.12.5/firebase-firestore.js";

let app = null;
let auth = null;
let db = null;
let googleProvider = null;

if (isFirebaseClientConfigured()) {
  app = initializeApp(CONFIG.FIREBASE_CONFIG);
  auth = getAuth(app);
  setPersistence(auth, browserLocalPersistence).catch(() => {});
  db = getFirestore(app);
  googleProvider = new GoogleAuthProvider();
  googleProvider.setCustomParameters({ prompt: "select_account" });
}

export {
  app,
  auth,
  db,
  googleProvider,
  onAuthStateChanged,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  sendPasswordResetEmail,
  confirmPasswordReset,
  sendEmailVerification,
  signOut,
  updateProfile
};

export async function getFreshIdToken() {
  if (!auth || !auth.currentUser) {
    return null;
  }
  return auth.currentUser.getIdToken();
}

export async function tryEnableFcmMessaging(registerTokenCallback) {
  if (!app || !CONFIG.FCM_VAPID_KEY || !("Notification" in window) || !("serviceWorker" in navigator)) {
    return null;
  }
  try {
    const permission = await Notification.requestPermission();
    if (permission !== "granted") return null;
    const { getMessaging, getToken } = await import("https://www.gstatic.com/firebasejs/10.12.5/firebase-messaging.js");
    const reg = await navigator.serviceWorker.register("/firebase-messaging-sw.js");
    const messaging = getMessaging(app);
    const token = await getToken(messaging, {
      vapidKey: CONFIG.FCM_VAPID_KEY,
      serviceWorkerRegistration: reg
    });
    if (token && typeof registerTokenCallback === "function") {
      await registerTokenCallback(token);
    }
    return token;
  } catch {
    return null;
  }
}
