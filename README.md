# FoodSpot — Multi-Restaurant Ordering & Management Platform

**FoodSpot** is a full-stack multi-restaurant ordering, QR table dining, reservation, kitchen display, inventory, delivery, and platform administration application built with **Java 21 + Spring Boot**, **HTML5 + CSS3 + Vanilla JavaScript**, and **Firebase (Spark Plan compatible)**.

> **Workspace Note:** This web platform lives cleanly inside `foodspot-web/` so the existing FoodSpot Android Studio app in the parent directory remains completely untouched.

---

## 1. Architecture Overview

```text
Customer / Owner / Manager / Kitchen / Delivery / Admin Browser
        ↓  (HTML5 + CSS3 + Vanilla JS ES Modules)
Firebase Authentication (Email/Password + Google Sign-In)
        ↓  (Firebase ID Token in Authorization: Bearer <token>)
Java 21 Spring Boot REST API
        ├── Token Verification & Role/Permission Guards
        ├── Server-Side Price, Tax, Fee & Coupon Recalculation
        ├── ZXing QR Generation & OpenPDF Invoice / Report PDFs
        ├── Atomic Firestore Transactions (Reservations & Inventory)
        └── Firebase Admin SDK (Firestore + FCM Push Notifications)
```

---

## 2. Technology Stack & Firebase Spark Compatibility

- **Backend:** Java 21, Spring Boot 3.3.5, Spring Web, Spring Security, Bean Validation, Firebase Admin SDK 9.3.0, ZXing 3.5.3, OpenPDF 1.3.39, JUnit 5 + Mockito.
- **Frontend:** HTML5, CSS3 (Flexbox + Grid), Vanilla JS ES Modules, Firebase JS SDK 10.12.5, Fetch API.
- **Firebase Spark Free-Plan Compatible:**
  - Uses **Firebase Authentication**, **Cloud Firestore**, **Firebase Hosting**, and **Firebase Cloud Messaging (FCM)**.
  - **No Cloud Functions** and **no Blaze billing required** for core operation. Dish photos can use external URLs, compressed uploaded images, or optional Firebase Storage (`storage.rules` provided).
- **Smart Kitchen Assistant & Scheduling:**
  - Capacity-aware overlapping preparation schedules (`preparationSchedules` collection) factoring customer arrival time, cook-entered dish prep times, item quantities, active kitchen workload, and cook busy buffers.
  - Real-time KDS table & cards (`kitchen-dashboard.html`) with mobile browser Web Speech API voice announcements (`kitchen-voice.js`) and persisted `kitchenAnnouncements` log for missed instructions.
- **Common QR Table Ordering & Advance Orders:**
  - Single Common Restaurant QR code per venue; customers scan and select their table number manually with session isolation against unauthorized table assignment.
  - Advance pre-orders with expected arrival times and QR/order-page arrival linking (preserving paid orders independently from reservation expiry).
- **WhatsApp Business Cloud API Chatbot:**
  - One common FoodSpot WhatsApp Business number with restaurant-specific deep links embedding `RESTAURANT:<restaurantId>`.
  - Connected to the same Firestore database for menus, prices, availability, order drafts, payment initiation, reservations, order status, and direct FoodSpot website links.

### Production Architecture & Payment Readiness (Honest Status)
| Feature | Production Rule | Required Setup |
|---|---|---|
| **4 Core Roles** | `PLATFORM_ADMIN`, `RESTAURANT_OWNER` (with full inline Kitchen control), `KITCHEN_STAFF` (passive schedule & voice), `CUSTOMER` | Firebase Authentication + Firestore custom role enforcement in Spring Boot |
| **Mandatory Online Payments** | Verified gateway payment via **Razorpay Checkout** (supports Razorpay UPI apps including GPay/PhonePe/Paytm, Cards & NetBanking) + HMAC webhooks. Unpaid orders NEVER enter kitchen queues | Configure `PAYMENT_GATEWAY_KEY_ID`, `PAYMENT_GATEWAY_KEY_SECRET`, `PAYMENT_WEBHOOK_SECRET`; keep `DEMO_PAYMENT_ENABLED=false` in production |
| **2 Separate QR Codes** | 1) **Public Restaurant QR** (`restaurant-details.html?slug=...`) for website/Google advance orders; 2) **Single Common Table QR** (`public-order.html?slug=...&qr=...`) printed on all tables | Set `QR_HMAC_SECRET` (>= 32 chars) & `FRONTEND_PUBLIC_URL` |
| **Kitchen Scheduling & Voice** | `Asia/Kolkata` timezone default, dish-grouped consolidated announcements, automatic browser Web Speech API feed without required cooking clicks | Built-in (`firebaseConfig` RTDB signals optional fallback to 4s polling) |
| **Custom Transactional Emails** | Firebase Auth handles verification & password reset emails; in-app + FCM handle order alerts | Optional: configure `EMAIL_API_URL`, `EMAIL_API_KEY`, `EMAIL_FROM` |
| **Web Push (FCM)** | In-app notification inbox always works | Optional: configure `FCM_VAPID_KEY` in `frontend/js/config.js` |
| **WhatsApp Business Chatbot** | Webhook + restaurant-specific `wa.me` deep links + awaiting-payment flow work via `/api/whatsapp/webhook` | Optional: configure `WHATSAPP_*` Meta Cloud API env vars |

---

## 3. Prerequisites & Software Installation

1. **Java 21 (JDK 21):** Verify with `java -version` (or set `JAVA_HOME` to a JDK 21 installation such as Android Studio JBR / Eclipse Temurin 21).
2. **Apache Maven 3.9+:** Verify with `mvn -v`.
3. **Node.js 18+ & Firebase CLI:** Install globally with `npm install -g firebase-tools`.

---

## 4. Firebase Project Setup (Step-by-Step)

1. Go to [Firebase Console](https://console.firebase.google.com/) and create a project (Spark plan).
2. **Enable Firebase Authentication:**
   - Open **Authentication → Sign-in method**.
   - Enable **Email/Password**.
   - Enable **Google** provider and set a support email.
   - Under **Authentication → Settings → Authorized domains**, verify `localhost`, `127.0.0.1`, and your Firebase Hosting domain (`<project-id>.web.app`) are listed.
3. **Create Cloud Firestore:**
   - Open **Firestore Database → Create database** (Native / Standard mode, choose nearest region).
4. **Deploy Firestore Rules & Indexes:**
   ```bash
   cd foodspot-web
   firebase login
   firebase use --add   # select your Firebase project
   firebase deploy --only firestore:rules,firestore:indexes
   ```
5. **Generate Firebase Admin SDK Service Account (Backend Only):**
   - Go to **Project Settings → Service accounts → Generate new private key**.
   - Save the JSON outside `frontend/` (for example `foodspot-web/secrets/firebase-service-account.json`, and **never** commit it to Git or place it in `frontend/`).
6. **Configure Frontend Web SDK:**
   - Go to **Project Settings → General → Your apps → Add Web App**.
   - Copy the `firebaseConfig` values into `foodspot-web/frontend/js/config.js` (and `frontend/firebase-messaging-sw.js` if enabling FCM).

---

## 5. Secure Initial Platform Admin Provisioning

Public users **cannot** register themselves as `PLATFORM_ADMIN`.
Set one of the following environment variables on the Spring Boot backend before signing in with your verified admin account:
- `INITIAL_ADMIN_EMAIL=admin@yourdomain.com` (must have verified email in Firebase Auth)
- OR `INITIAL_ADMIN_UID=<your-firebase-uid>`

On verified login, `FirebaseAuthenticationFilter` automatically provisions `PLATFORM_ADMIN` in Firestore `users/{uid}` for that exact account.

---

## 6. Local Development Startup

### Start the Spring Boot Backend
1. Copy `.env.example` to `.env` (or export environment variables in your terminal):
   ```powershell
   $env:FIREBASE_PROJECT_ID="your-firebase-project-id"
   $env:FIREBASE_SERVICE_ACCOUNT_PATH="C:\path\to\firebase-service-account.json"
   $env:FRONTEND_ORIGIN="http://localhost:5000,http://127.0.0.1:5000"
   $env:BACKEND_PUBLIC_URL="http://localhost:8080"
   $env:FRONTEND_PUBLIC_URL="http://localhost:5000"
   $env:INITIAL_ADMIN_EMAIL="your-admin@example.com"
   ```
2. Run Spring Boot:
   ```bash
   cd foodspot-web/backend
   mvn spring-boot:run
   ```
   Backend runs at `http://localhost:8080`.

### Start the Frontend Locally
Serve `foodspot-web/frontend` via Firebase Hosting emulator or any static server on port `5000`:
```bash
cd foodspot-web
firebase emulators:start --only hosting
# OR: npx serve frontend -l 5000
```
Open `http://localhost:5000`.

---

## 7. Production Deployment

### A. Deploy Backend to Render (or compatible Java 21 host)
1. Push `foodspot-web/backend` to your Git repository.
2. Create a **Web Service** on Render using **Docker** (`foodspot-web/backend/Dockerfile`) or Maven build (`mvn clean package -DskipTests` and `java -jar target/foodspot-backend-1.0.0.jar`).
3. Add **Environment Variables** in Render Dashboard:
   - `FIREBASE_PROJECT_ID`
   - `FIREBASE_SERVICE_ACCOUNT_JSON` (paste raw JSON or Base64-encoded service-account JSON)
   - `FRONTEND_ORIGIN=https://<your-project>.web.app`
   - `FRONTEND_PUBLIC_URL=https://<your-project>.web.app`
   - `BACKEND_PUBLIC_URL=https://<your-render-service>.onrender.com`
   - `QR_HMAC_SECRET=<random-64-char-secret>`
   - `INITIAL_ADMIN_EMAIL=<your-admin-email>`
   - Optional Razorpay / Email / Maps keys if used.

### B. Deploy Frontend to Firebase Hosting
1. Update `BACKEND_API_URL` and `BACKEND_ORIGIN` in `foodspot-web/frontend/js/config.js` to your Render HTTPS URL.
2. Deploy:
   ```bash
   cd foodspot-web
   firebase deploy --only hosting,firestore:rules,firestore:indexes
   ```

---

## 8. Running Tests

Run all JUnit 5 + Mockito + MockMvc backend tests:
```bash
cd foodspot-web/backend
mvn test
```

Sample development reference payloads for seeding categories/restaurants in a dev Firestore project are available in `foodspot-web/docs/sample-data.json`.

---

## 9. Common Errors & Fixes

| Error | Cause | Fix |
|---|---|---|
| `auth/unauthorized-domain` on Google Sign-In | Frontend domain not whitelisted | Add `localhost` or your `.web.app` domain under Firebase Console → Auth → Settings → Authorized domains (no `http://` or port). |
| `503 AUTH_NOT_CONFIGURED` from backend | `FIREBASE_SERVICE_ACCOUNT_PATH` / `JSON` missing | Set valid service account path or JSON env var and restart Spring Boot. |
| CORS error in browser | `FRONTEND_ORIGIN` mismatch | Ensure `FRONTEND_ORIGIN` matches exact frontend origin (scheme + host + port). |
| `RESTAURANT_CLOSED` or not visible publicly | Restaurant is `PENDING_APPROVAL` | Sign in as `PLATFORM_ADMIN` in `admin-dashboard.html` and approve the restaurant. |
