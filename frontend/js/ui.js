import { CONFIG, isFirebaseClientConfigured } from "./config.js";

export function escapeHtml(str) {
  if (str === null || str === undefined) return "";
  return String(str)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function formatCurrency(amount) {
  const num = Number(amount || 0);
  return `₹${num.toFixed(2)}`;
}

export function formatDate(ms) {
  if (!ms) return "—";
  return new Date(ms).toLocaleString(undefined, {
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit"
  });
}

export function imgWithFallback(url, type = "food") {
  const fallback = CONFIG.IMAGE_FALLBACKS[type] || CONFIG.IMAGE_FALLBACKS.food;
  const safe = url && String(url).trim() ? url.trim() : fallback;
  return { src: safe, fallback };
}

export function showToast(message, type = "info") {
  let container = document.getElementById("toastContainer");
  if (!container) {
    container = document.createElement("div");
    container.id = "toastContainer";
    container.className = "toast-container";
    container.setAttribute("aria-live", "polite");
    document.body.appendChild(container);
  }
  const toast = document.createElement("div");
  toast.className = `toast ${type}`;
  toast.textContent = message;
  container.appendChild(toast);
  setTimeout(() => toast.remove(), 4200);
}

export function renderLoading(targetEl, text = "Loading...") {
  if (!targetEl) return;
  targetEl.innerHTML = `<div class="state-box"><div class="spinner" aria-hidden="true"></div><p class="muted">${escapeHtml(text)}</p></div>`;
}

export function renderEmpty(targetEl, title, subtitle = "", actionHtml = "") {
  if (!targetEl) return;
  targetEl.innerHTML = `
    <div class="state-box">
      <h3>${escapeHtml(title)}</h3>
      ${subtitle ? `<p class="muted">${escapeHtml(subtitle)}</p>` : ""}
      ${actionHtml}
    </div>`;
}

export function renderError(targetEl, message, retryFn = null) {
  if (!targetEl) return;
  const retryId = "retryBtn_" + Math.random().toString(36).slice(2, 8);
  targetEl.innerHTML = `
    <div class="state-box" role="alert">
      <h3>Unable to load data</h3>
      <p class="muted">${escapeHtml(message)}</p>
      ${retryFn ? `<button id="${retryId}" class="btn btn-outline mt-1">Try Again</button>` : ""}
    </div>`;
  if (retryFn) {
    document.getElementById(retryId)?.addEventListener("click", retryFn);
  }
}

export function openModal(title, bodyHtml) {
  let backdrop = document.getElementById("globalModalBackdrop");
  if (!backdrop) {
    backdrop = document.createElement("div");
    backdrop.id = "globalModalBackdrop";
    backdrop.className = "modal-backdrop";
    backdrop.innerHTML = `<div class="modal-dialog" role="dialog" aria-modal="true"><div class="flex-between mb-2"><h3 id="globalModalTitle" style="margin:0;"></h3><button id="globalModalClose" class="btn btn-sm btn-outline" aria-label="Close modal">✕</button></div><div id="globalModalBody"></div></div>`;
    document.body.appendChild(backdrop);
    backdrop.addEventListener("click", (e) => {
      if (e.target === backdrop) closeModal();
    });
    document.getElementById("globalModalClose").addEventListener("click", closeModal);
  }
  document.getElementById("globalModalTitle").textContent = title;
  document.getElementById("globalModalBody").innerHTML = bodyHtml;
  backdrop.classList.add("open");
}

export function closeModal() {
  document.getElementById("globalModalBackdrop")?.classList.remove("open");
}

export function renderHeader(sessionState = null, activePage = "") {
  const headerEl = document.getElementById("appHeader");
  if (!headerEl) return;

  const user = sessionState?.profile;
  const roles = user?.roles || [];
  const dashboardLink = resolveDashboardLink(roles);

  headerEl.className = "site-header";
  headerEl.innerHTML = `
    <div class="container nav-inner">
      <a class="brand-logo" href="index.html">
        <span class="brand-badge">F</span>
        <span>FoodSpot</span>
      </a>
      <button class="mobile-toggle" id="mobileNavToggle" aria-label="Toggle menu">☰</button>
      <nav class="nav-links" id="primaryNavLinks" aria-label="Primary navigation">
        <a href="index.html" class="${activePage === "home" ? "active" : ""}">Home</a>
        <a href="restaurants.html" class="${activePage === "restaurants" ? "active" : ""}">Restaurants</a>
        <a href="cart.html" class="${activePage === "cart" ? "active" : ""}">Cart</a>
        ${user ? `<a href="orders.html" class="${activePage === "orders" ? "active" : ""}">My Orders</a>` : ""}
        ${user ? `<a href="${dashboardLink}" class="${activePage === "dashboard" ? "active" : ""}">Dashboard</a>` : ""}
      </nav>
      <div class="nav-actions">
        ${user ? `
          <a href="notifications.html" class="btn btn-sm btn-outline" title="Notifications">🔔</a>
          <a href="profile.html" class="btn btn-sm btn-secondary">${escapeHtml(user.fullName?.split(" ")[0] || "Account")}</a>
          <button id="headerLogoutBtn" class="btn btn-sm btn-outline">Logout</button>
        ` : `
          <a href="login.html" class="btn btn-sm btn-outline">Sign In</a>
          <a href="register.html" class="btn btn-sm btn-primary">Sign Up</a>
        `}
      </div>
    </div>
    ${!isFirebaseClientConfigured() ? `
      <div class="container">
        <div class="notice-banner">
          <strong>Setup Notice:</strong> Firebase web configuration in <code>frontend/js/config.js</code> still uses sample placeholders. Add your Firebase project keys to enable sign-in and live API requests.
        </div>
      </div>` : ""}
    ${sessionState?.backendOffline ? `
      <div class="container">
        <div class="notice-banner" role="alert">
          <strong>Backend Unavailable:</strong> ${escapeHtml(sessionState.backendError || `Could not reach ${CONFIG.BACKEND_API_URL}`)}
        </div>
      </div>` : ""}
  `;

  document.getElementById("mobileNavToggle")?.addEventListener("click", () => {
    document.getElementById("primaryNavLinks")?.classList.toggle("open");
  });
}

export function renderFooter() {
  const footerEl = document.getElementById("appFooter");
  if (!footerEl) return;
  footerEl.className = "site-footer";
  footerEl.innerHTML = `
    <div class="container">
      <div class="footer-grid">
        <div>
          <h3 style="color:#fff;margin-top:0;">FoodSpot</h3>
          <p class="small">Multi-restaurant food ordering, QR table dining, table reservations, and complete kitchen & delivery operations.</p>
        </div>
        <div>
          <h4 style="color:#fff;margin-top:0;">Customers</h4>
          <p class="small"><a href="restaurants.html">Browse Restaurants</a><br>
          <a href="orders.html">Track Orders</a><br>
          <a href="reservations.html">Table Reservations</a><br>
          <a href="support.html">Help & Support</a></p>
        </div>
        <div>
          <h4 style="color:#fff;margin-top:0;">Partners</h4>
          <p class="small"><a href="restaurant-registration.html">Register Restaurant</a><br>
          <a href="owner-dashboard.html">Owner Portal</a><br>
          <a href="kitchen-dashboard.html">Kitchen Display</a><br>
          <a href="delivery-dashboard.html">Delivery Partner Portal</a></p>
        </div>
        <div>
          <h4 style="color:#fff;margin-top:0;">Platform & Contact</h4>
          <p class="small"><a href="admin-dashboard.html">Admin Console</a><br>
          Support: support@foodspot.example.com<br>
          Terms & Privacy Policy</p>
        </div>
      </div>
      <div class="footer-bottom">
        <span>© ${new Date().getFullYear()} FoodSpot. All rights reserved.</span>
        <span>Built on Java Spring Boot + Firebase Spark</span>
      </div>
    </div>
  `;
}

export function renderSidebar(containerId, items, activeHref) {
  const el = document.getElementById(containerId);
  if (!el) return;
  el.className = "dashboard-sidebar";
  el.innerHTML = items.map(item => `
    <a class="sidebar-link ${item.href === activeHref ? "active" : ""}" href="${item.href}">
      <span>${item.icon || "•"}</span>
      <span>${escapeHtml(item.label)}</span>
    </a>
  `).join("");
}

export const OWNER_SIDEBAR_ITEMS = [
  { href: "owner-dashboard.html", label: "Overview", icon: "📊" },
  { href: "order-management.html", label: "Orders", icon: "🧾" },
  { href: "kitchen-dashboard.html", label: "Kitchen Display", icon: "🍳" },
  { href: "menu-management.html", label: "Menu & Categories", icon: "🍽️" },
  { href: "table-management.html", label: "Tables", icon: "🪑" },
  { href: "reservation-management.html", label: "Reservations", icon: "📅" },
  { href: "qr-management.html", label: "QR Ordering", icon: "📱" },
  { href: "google-business-setup.html", label: "Get on Google", icon: "🔍" },
  { href: "inventory-management.html", label: "Inventory", icon: "📦" },
  { href: "recipe-management.html", label: "Recipes", icon: "🥣" },
  { href: "coupon-management.html", label: "Coupons", icon: "🏷️" },
  { href: "staff-management.html", label: "Staff & Permissions", icon: "👥" },
  { href: "reports.html", label: "Analytics & Reports", icon: "📈" },
  { href: "invoices.html", label: "Invoices", icon: "📄" },
  { href: "restaurant-profile.html", label: "Restaurant Profile", icon: "🏪" },
  { href: "restaurant-registration.html", label: "Add Restaurant", icon: "➕" }
];

export function resolveDashboardLink(roles = []) {
  if (roles.includes("PLATFORM_ADMIN")) return "admin-dashboard.html";
  if (roles.includes("RESTAURANT_OWNER") || roles.includes("RESTAURANT_MANAGER")) return "owner-dashboard.html";
  if (roles.includes("KITCHEN_STAFF")) return "kitchen-dashboard.html";
  if (roles.includes("DELIVERY_PARTNER")) return "delivery-dashboard.html";
  return "customer-dashboard.html";
}
