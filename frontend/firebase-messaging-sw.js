/* eslint-disable no-undef */
importScripts("https://www.gstatic.com/firebasejs/10.12.5/firebase-app-compat.js");
importScripts("https://www.gstatic.com/firebasejs/10.12.5/firebase-messaging-compat.js");

// Replace with your Firebase Web App messaging config when enabling web push notifications.
const FIREBASE_SW_CONFIG = {
  apiKey: "AIzaSyAMTSqiYBGtUgw5k5eAjUADIbQpZ3NoMWY",
  authDomain: "foodspot-66ebe.firebaseapp.com",
  databaseURL: "https://foodspot-66ebe-default-rtdb.asia-southeast1.firebasedatabase.app",
  projectId: "foodspot-66ebe",
  storageBucket: "foodspot-66ebe.firebasestorage.app",
  messagingSenderId: "602123937858",
  appId: "1:602123937858:web:231e3f0c96e65c3cf8a5db"
};

if (FIREBASE_SW_CONFIG.apiKey && !FIREBASE_SW_CONFIG.apiKey.startsWith("YOUR_")) {
  firebase.initializeApp(FIREBASE_SW_CONFIG);
  const messaging = firebase.messaging();
  messaging.onBackgroundMessage((payload) => {
    const title = payload.notification?.title || "FoodSpot Update";
    const options = {
      body: payload.notification?.body || "You have a new update on FoodSpot.",
      icon: "/favicon.ico"
    };
    self.registration.showNotification(title, options);
  });
}
