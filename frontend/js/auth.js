import {
  auth,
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
  updateProfile,
  tryEnableFcmMessaging
} from "./firebase-init.js";
import { CONFIG } from "./config.js";
import { api } from "./api.js";
import { renderHeader, renderFooter, resolveDashboardLink, showToast } from "./ui.js";

let cachedSession = null;

export function initSessionObserver(activePage = "", options = {}) {
  renderFooter();

  if (!auth) {
    renderHeader(null, activePage);
    if (options.requireAuth) {
      showToast("Configure Firebase Web credentials in frontend/js/config.js first.", "error");
    }
    if (typeof options.onReady === "function") {
      options.onReady(null);
    }
    return;
  }

  getRedirectResult(auth).catch((err) => {
    if (err && err.code !== "auth/no-auth-event") {
      showToast(mapAuthError(err), "error");
    }
  });

  onAuthStateChanged(auth, async (firebaseUser) => {
    if (!firebaseUser) {
      cachedSession = null;
      renderHeader(null, activePage);
      if (options.requireAuth) {
        const next = encodeURIComponent(window.location.pathname + window.location.search);
        window.location.href = `login.html?next=${next}`;
        return;
      }
      if (typeof options.onReady === "function") {
        options.onReady(null);
      }
      return;
    }

    try {
      const session = await api.get("/me");
      cachedSession = session;
      renderHeader(session, activePage);
      bindHeaderLogout();

      if (options.allowedRoles && options.allowedRoles.length > 0) {
        const userRoles = session.profile?.roles || [];
        const hasAccess = options.allowedRoles.some(r => userRoles.includes(r)) || userRoles.includes("PLATFORM_ADMIN");
        if (!hasAccess) {
          showToast("You do not have access to this portal.", "error");
          window.location.href = resolveDashboardLink(userRoles);
          return;
        }
      }

      tryEnableFcmMessaging((token) => api.post("/me/fcm-token", { token }));

      if (typeof options.onReady === "function") {
        options.onReady(session);
      }
    } catch (err) {
      if (err.errorCode === "ACCOUNT_INACTIVE") {
        renderHeader(null, activePage);
        showToast(err.message || "Your account is inactive.", "error");
        await signOut(auth);
        if (typeof options.onReady === "function") {
          options.onReady(null);
        }
        return;
      }

      const reason = mapAuthError(err);
      const fallbackSession = {
        backendOffline: true,
        backendError: reason,
        profile: {
          uid: firebaseUser.uid,
          fullName: firebaseUser.displayName || firebaseUser.email || "FoodSpot User",
          email: firebaseUser.email || "",
          profileImageUrl: firebaseUser.photoURL || "",
          roles: ["CUSTOMER"],
          emailVerified: Boolean(firebaseUser.emailVerified)
        }
      };
      cachedSession = fallbackSession;
      renderHeader(fallbackSession, activePage);
      bindHeaderLogout();
      showToast(reason, "error");
      if (typeof options.onReady === "function") {
        options.onReady(fallbackSession);
      }
    }
  });
}

function bindHeaderLogout() {
  document.getElementById("headerLogoutBtn")?.addEventListener("click", async () => {
    await logoutUser();
  });
}

export async function logoutUser() {
  if (auth) {
    await signOut(auth);
  }
  cachedSession = null;
  window.location.href = "index.html";
}

export async function registerWithEmail({ fullName, email, phone, password, roleChoice }) {
  if (!auth) throw new Error("Firebase client authentication is not configured");
  const cred = await createUserWithEmailAndPassword(auth, email, password);
  await updateProfile(cred.user, { displayName: fullName });
  await sendEmailVerification(cred.user).catch(() => {});

  // Sync profile + phone to Java backend (backend sets default CUSTOMER role securely)
  await api.put("/me/profile", { fullName, phone });
  if (roleChoice === "RESTAURANT_OWNER" || roleChoice === "DELIVERY_PARTNER") {
    await api.post("/me/partner-onboarding", { requestedRole: roleChoice });
  }
  return api.get("/me");
}

export async function loginWithEmail(email, password) {
  if (!auth) throw new Error("Firebase client authentication is not configured");
  await signInWithEmailAndPassword(auth, email, password);
  return api.get("/me");
}

export async function loginWithGoogle() {
  if (!auth || !googleProvider) throw new Error("Firebase Google Sign-In is not configured");
  try {
    await signInWithPopup(auth, googleProvider);
  } catch (err) {
    if (err.code === "auth/popup-blocked") {
      await signInWithRedirect(auth, googleProvider);
      return null;
    }
    throw err;
  }
  return api.get("/me");
}

export async function requestPasswordReset(email) {
  if (!auth) throw new Error("Firebase client authentication is not configured");
  await sendPasswordResetEmail(auth, email);
}

export async function completePasswordReset(oobCode, newPassword) {
  if (!auth) throw new Error("Firebase client authentication is not configured");
  await confirmPasswordReset(auth, oobCode, newPassword);
}

export async function resendVerificationEmail() {
  if (!auth || !auth.currentUser) throw new Error("Sign in first");
  await sendEmailVerification(auth.currentUser);
}

export function getCachedSession() {
  return cachedSession;
}

export function mapAuthError(err) {
  const code = err?.code || "";
  if (code === "auth/operation-not-allowed") {
    return "This sign-in provider (such as Google Sign-In) is not enabled in Firebase Authentication yet. Enable it in Firebase Console or run firebase deploy --only auth.";
  }
  if (code === "auth/unauthorized-domain") {
    return "This domain is not authorized for Firebase Auth. Add it under Firebase Console → Authentication → Settings → Authorized domains.";
  }
  if (code === "auth/email-already-in-use") return "An account with this email already exists.";
  if (code === "auth/wrong-password" || code === "auth/invalid-credential") return "Invalid email or password.";
  if (code === "auth/user-not-found") return "No account found for this email.";
  if (code === "auth/popup-closed-by-user" || code === "auth/cancelled-popup-request") return "Google sign-in was cancelled.";
  if (code === "auth/account-exists-with-different-credential") {
    return "An account already exists with the same email using another sign-in method. Sign in with that method first.";
  }
  if (code === "auth/network-request-failed") return "Network error. Check your internet connection and retry.";
  if (code === "auth/too-many-requests") return "Too many attempts. Please wait a moment before retrying.";
  if (err instanceof TypeError || (err?.message && err.message.includes("Failed to fetch"))) {
    return `FoodSpot Java backend is not reachable at ${CONFIG.BACKEND_API_URL}. Start the Spring Boot server (or set your deployed backend URL in frontend/js/config.js).`;
  }
  return err?.message || "Authentication failed";
}
