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
import { api, readSessionCache, writeSessionCache, clearFoodSpotCaches } from "./api.js";
import { renderHeader, renderFooter, resolveDashboardLink, showToast } from "./ui.js";

let cachedSession = null;

export const NON_CUSTOMER_ROLES = [
  "RESTAURANT_OWNER",
  "RESTAURANT_MANAGER",
  "KITCHEN_STAFF",
  "PLATFORM_ADMIN",
  "DELIVERY_PARTNER"
];

export function isCustomerAccount(session) {
  const roles = session?.profile?.roles || [];
  return roles.includes("CUSTOMER") && !roles.some(r => NON_CUSTOMER_ROLES.includes(r));
}

export function hasNonCustomerRole(session) {
  const roles = session?.profile?.roles || [];
  return roles.some(r => NON_CUSTOMER_ROLES.includes(r));
}

function hasRoleAccess(session, allowedRoles) {
  if (!allowedRoles || allowedRoles.length === 0) return true;
  const userRoles = session?.profile?.roles || [];
  if (allowedRoles.includes("CUSTOMER")) {
    return isCustomerAccount(session);
  }
  return allowedRoles.some(r => userRoles.includes(r)) || userRoles.includes("PLATFORM_ADMIN");
}

export function initSessionObserver(activePage = "", options = {}) {
  renderFooter();
  renderHeader(null, activePage);
  bindHeaderAuthActions();

  if (!auth) {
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
      clearFoodSpotCaches();
      renderHeader(null, activePage);
      bindHeaderAuthActions();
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

    const sessionCacheKey = `session_${firebaseUser.uid}`;
    const fastCached = readSessionCache(sessionCacheKey, 180_000);
    let servedFromCache = false;

    if (fastCached && fastCached.profile?.uid === firebaseUser.uid) {
      cachedSession = fastCached;
      renderHeader(fastCached, activePage);
      bindHeaderLogout();
      if (!hasRoleAccess(fastCached, options.allowedRoles)) {
        showToast("You do not have access to this portal.", "error");
        window.location.href = resolveDashboardLink(fastCached.profile?.roles || []);
        return;
      }
      servedFromCache = true;
      if (typeof options.onReady === "function") {
        options.onReady(fastCached);
      }
    }

    try {
      const session = await api.get("/me");
      cachedSession = session;
      writeSessionCache(sessionCacheKey, session);
      renderHeader(session, activePage);
      bindHeaderLogout();

      if (!hasRoleAccess(session, options.allowedRoles)) {
        showToast("You do not have access to this portal.", "error");
        window.location.href = resolveDashboardLink(session.profile?.roles || []);
        return;
      }

      tryEnableFcmMessaging((token) => api.post("/me/fcm-token", { token }));

      if (!servedFromCache && typeof options.onReady === "function") {
        options.onReady(session);
      }
    } catch (err) {
      if (err.errorCode === "ACCOUNT_INACTIVE") {
        await signOutCurrentUserOnly();
        renderHeader(null, activePage);
        showToast(err.message || "Your account is currently suspended.", "error");
        if (options.requireAuth || (options.allowedRoles && options.allowedRoles.length > 0)) {
          window.location.href = "login.html?suspended=1";
          return;
        }
        if (typeof options.onReady === "function") {
          options.onReady(null);
        }
        return;
      }

      if (servedFromCache) {
        return;
      }

      const reason = mapAuthError(err);
      const preservedRoles = fastCached?.profile?.uid === firebaseUser.uid
        && Array.isArray(fastCached?.profile?.roles)
        && fastCached.profile.roles.length > 0
        ? [fastCached.profile.roles[0]]
        : [];
      const fallbackSession = {
        backendOffline: true,
        backendError: reason,
        profile: {
          uid: firebaseUser.uid,
          fullName: fastCached?.profile?.fullName || firebaseUser.displayName || firebaseUser.email || "FoodSpot User",
          email: fastCached?.profile?.email || firebaseUser.email || "",
          profileImageUrl: fastCached?.profile?.profileImageUrl || firebaseUser.photoURL || "",
          roles: preservedRoles,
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

function bindHeaderAuthActions() {
  document.getElementById("headerGoogleBtn")?.addEventListener("click", async () => {
    const btn = document.getElementById("headerGoogleBtn");
    if (btn) btn.disabled = true;
    try {
      const session = await loginWithGoogle();
      if (session) {
        showToast("Signed in with Google! Welcome to FoodSpot.", "success");
      }
    } catch (err) {
      showToast(mapAuthError(err), "error");
    } finally {
      if (btn) btn.disabled = false;
    }
  });
}

export async function signOutCurrentUserOnly() {
  clearFoodSpotCaches();
  if (auth) {
    await signOut(auth).catch(() => {});
  }
  cachedSession = null;
}

export async function logoutUser() {
  await signOutCurrentUserOnly();
  window.location.href = "index.html";
}

export async function registerWithEmail({ fullName, email, phone, password, roleChoice }) {
  if (!auth) throw new Error("Firebase client authentication is not configured");
  const cred = await createUserWithEmailAndPassword(auth, email, password);
  await updateProfile(cred.user, { displayName: fullName });
  await sendEmailVerification(cred.user).catch(() => {});

  try {
    // Sync profile + phone to Java backend (backend sets default CUSTOMER role securely)
    await api.put("/me/profile", { fullName, phone });
    if (roleChoice === "RESTAURANT_OWNER") {
      await api.post("/me/partner-onboarding", { requestedRole: roleChoice });
    }
    clearFoodSpotCaches();
    return api.get("/me");
  } catch (err) {
    await signOutCurrentUserOnly();
    throw err;
  }
}

export async function loginWithEmail(email, password) {
  if (!auth) throw new Error("Firebase client authentication is not configured");
  clearFoodSpotCaches();
  await signInWithEmailAndPassword(auth, email, password);
  try {
    return await api.get("/me");
  } catch (err) {
    if (err?.errorCode === "ACCOUNT_INACTIVE" || err?.status === 403 || err?.status === 401) {
      await signOutCurrentUserOnly();
    }
    throw err;
  }
}

export async function loginWithGoogle(roleChoice = null) {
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
  if (roleChoice === "RESTAURANT_OWNER") {
    try {
      await api.post("/me/partner-onboarding", { requestedRole: "RESTAURANT_OWNER" });
    } catch (err) {
      await signOutCurrentUserOnly();
      throw err;
    }
  }
  clearFoodSpotCaches();
  try {
    return await api.get("/me");
  } catch (err) {
    if (err?.errorCode === "ACCOUNT_INACTIVE" || err?.status === 403 || err?.status === 401) {
      await signOutCurrentUserOnly();
    }
    throw err;
  }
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
  if (code === "auth/user-disabled") return "This account has been suspended by a FoodSpot administrator.";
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
