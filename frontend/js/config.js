/**
 * FoodSpot Frontend Configuration
 *
 * Replace the sample FIREBASE_CONFIG values with your Firebase Web App credentials
 * from Firebase Console -> Project Settings -> Your Apps -> Web App.
 *
 * For production deployment on Firebase Hosting, update BACKEND_API_URL to your
 * deployed Spring Boot backend domain (e.g. "https://foodspot-api.onrender.com/api").
 */
const isLocalhost = window.location.hostname === "localhost" || window.location.hostname === "127.0.0.1";

// =========================================================================
// DEPLOYMENT SETTING: Replace this ONE URL with your Render service URL
// Example: "https://foodspot-backend.onrender.com" (no trailing slash)
// =========================================================================
const PRODUCTION_BACKEND_ORIGIN = "https://foodspot-backend-gt62.onrender.com";

const DEFAULT_CONFIG = {
  APP_NAME: "FoodSpot",
  BACKEND_ORIGIN: isLocalhost ? "http://localhost:8080" : PRODUCTION_BACKEND_ORIGIN,
  BACKEND_API_URL: (isLocalhost ? "http://localhost:8080" : PRODUCTION_BACKEND_ORIGIN) + "/api",
  FIREBASE_CONFIG: {
    apiKey: "AIzaSyAMTSqiYBGtUgw5k5eAjUADIbQpZ3NoMWY",
    authDomain: "foodspot-66ebe.firebaseapp.com",
    databaseURL: "https://foodspot-66ebe-default-rtdb.asia-southeast1.firebasedatabase.app",
    projectId: "foodspot-66ebe",
    storageBucket: "foodspot-66ebe.firebasestorage.app",
    messagingSenderId: "602123937858",
    appId: "1:602123937858:web:231e3f0c96e65c3cf8a5db"
  },
  FCM_VAPID_KEY: "",
  MAPS_EMBED_ENABLED: false,
  IMAGE_FALLBACKS: {
    restaurantCover: "https://images.unsplash.com/photo-1517248135467-4c7edcad34c4?auto=format&fit=crop&w=1000&q=80",
    restaurantLogo: "https://images.unsplash.com/photo-1555396273-367ea4eb4db5?auto=format&fit=crop&w=300&q=80",
    food: "https://images.unsplash.com/photo-1546069901-ba9599a7e63c?auto=format&fit=crop&w=800&q=80",
    avatar: "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?auto=format&fit=crop&w=200&q=80"
  }
};

// Optional runtime overrides (e.g. injected via window.FOODSPOT_ENV before scripts load)
const runtime = window.FOODSPOT_ENV || {};

export const CONFIG = {
  ...DEFAULT_CONFIG,
  ...runtime,
  FIREBASE_CONFIG: {
    ...DEFAULT_CONFIG.FIREBASE_CONFIG,
    ...(runtime.FIREBASE_CONFIG || {})
  }
};

export function isFirebaseClientConfigured() {
  return Boolean(
    CONFIG.FIREBASE_CONFIG.apiKey &&
    !CONFIG.FIREBASE_CONFIG.apiKey.startsWith("YOUR_") &&
    CONFIG.FIREBASE_CONFIG.projectId &&
    !CONFIG.FIREBASE_CONFIG.projectId.startsWith("your-")
  );
}
