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
  return new Date(ms).toLocaleString("en-IN", {
    timeZone: "Asia/Kolkata",
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit"
  });
}

export function formatTimeShort(ms) {
  if (!ms) return "—";
  return new Date(ms).toLocaleTimeString("en-IN", {
    timeZone: "Asia/Kolkata",
    hour: "2-digit",
    minute: "2-digit",
    hour12: true
  });
}

const ORDER_STATUS_LABELS = {
  AWAITING_PAYMENT: "Awaiting Payment",
  PLACED: "Received",
  SCHEDULED: "Scheduled",
  CONFIRMED: "Confirmed",
  PREPARING: "Preparing",
  DELAYED: "Delayed",
  READY: "Ready",
  READY_FOR_PICKUP: "Ready",
  READY_FOR_DELIVERY: "Ready for Delivery",
  SERVED: "Served",
  PICKED_UP: "Picked Up",
  OUT_FOR_DELIVERY: "Out for Delivery",
  DELIVERED: "Delivered",
  COMPLETED: "Completed",
  CANCELLED: "Cancelled",
  REJECTED: "Rejected"
};

export function formatOrderStatus(status) {
  return ORDER_STATUS_LABELS[status] || status || "Unknown";
}

export function statusBadgeClass(status) {
  if (["READY", "READY_FOR_PICKUP", "READY_FOR_DELIVERY", "SERVED", "DELIVERED", "COMPLETED"].includes(status)) {
    return "badge-green";
  }
  if (["DELAYED", "CANCELLED", "REJECTED"].includes(status)) {
    return "badge-red";
  }
  return "badge-amber";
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

const GOOGLE_SVG = `<svg width="17" height="17" viewBox="0 0 48 48" aria-hidden="true"><path fill="#EA4335" d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z"/><path fill="#4285F4" d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z"/><path fill="#FBBC05" d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z"/><path fill="#34A853" d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z"/></svg>`;

export function renderHeader(sessionState = null, activePage = "") {
  const headerEl = document.getElementById("appHeader");
  if (!headerEl) return;

  const user = sessionState?.profile;
  const roles = user?.roles || [];
  const isAdmin = roles.includes("PLATFORM_ADMIN");
  const isOwner = roles.includes("RESTAURANT_OWNER") || roles.includes("RESTAURANT_MANAGER");
  const isKitchenOnly = !isAdmin && !isOwner && roles.includes("KITCHEN_STAFF");
  const dashboardLink = resolveDashboardLink(roles);

  let navHtml = "";
  let showCornerPortal = true;

  if (user && isAdmin) {
    navHtml = `
      <a href="admin-dashboard.html" class="active">Platform Admin Console</a>
    `;
    showCornerPortal = false;
  } else if (user && isOwner) {
    navHtml = `
      <a href="owner-dashboard.html" class="${activePage === "dashboard" ? "active" : ""}">Owner &amp; Kitchen</a>
      <a href="order-management.html">Paid Orders</a>
      <a href="menu-management.html">Menu</a>
      <a href="qr-management.html">QR Codes</a>
      <a href="kitchen-dashboard.html">Kitchen Screen</a>
    `;
    showCornerPortal = false;
  } else if (user && isKitchenOnly) {
    navHtml = `
      <a href="kitchen-dashboard.html" class="active">Kitchen Display &amp; Voice</a>
    `;
    showCornerPortal = false;
  } else {
    navHtml = `
      <a href="index.html" class="${activePage === "home" ? "active" : ""}">Home</a>
      <a href="restaurants.html" class="${activePage === "restaurants" ? "active" : ""}">Restaurants</a>
      <a href="cart.html" class="${activePage === "cart" ? "active" : ""}">Cart</a>
      ${user ? `<a href="orders.html" class="${activePage === "orders" ? "active" : ""}">My Orders &amp; Bills</a>` : ""}
    `;
  }

  const cornerPortalMenu = showCornerPortal ? `
    <details class="corner-menu" id="cornerPortalMenu">
      <summary title="Restaurant Owner, Kitchen Staff &amp; App Admin Portals">Restaurant / Admin ▾</summary>
      <div class="corner-menu-panel" role="menu">
        <div class="corner-menu-title">Restaurant &amp; Kitchen</div>
        <a href="login.html?portal=restaurant">🏪 Restaurant Owner Login</a>
        <a href="restaurant-registration.html">➕ Register Restaurant / Stall</a>
        <a href="login.html?portal=kitchen">🍳 Kitchen Staff Display</a>
        <div class="corner-menu-title" style="border-top:1px solid var(--border);margin-top:0.2rem;padding-top:0.45rem;">Administration</div>
        <a href="login.html?portal=admin">🛡️ App Admin Console</a>
      </div>
    </details>` : "";

  headerEl.className = "site-header";
  headerEl.innerHTML = `
    <div class="container nav-inner">
      <a class="brand-logo" href="${user ? dashboardLink : "index.html"}">
        <span class="brand-badge">F</span>
        <span>FoodSpot</span>
      </a>
      <button class="mobile-toggle" id="mobileNavToggle" aria-label="Toggle menu">☰</button>
      <nav class="nav-links" id="primaryNavLinks" aria-label="Primary navigation">
        ${navHtml}
      </nav>
      <div class="nav-actions">
        ${user ? `
          ${!isKitchenOnly ? `<a href="notifications.html" class="btn btn-sm btn-outline" title="Notifications">🔔</a>` : ""}
          ${!isKitchenOnly ? `<a href="profile.html" class="btn btn-sm btn-secondary">${escapeHtml(user.fullName?.split(" ")[0] || "Account")}</a>` : `<span class="badge badge-amber">${escapeHtml(user.fullName?.split(" ")[0] || "Kitchen")}</span>`}
          <button id="headerLogoutBtn" class="btn btn-sm btn-outline">Logout</button>
        ` : `
          <button id="headerGoogleBtn" type="button" class="btn btn-sm btn-google-inline" title="One-tap Customer Sign In with Google">${GOOGLE_SVG}<span>Quick Sign In</span></button>
          <a href="login.html" class="btn btn-sm btn-outline header-email-link">Email</a>
        `}
        ${cornerPortalMenu}
      </div>
    </div>
    ${!isFirebaseClientConfigured() ? `
      <div class="container">
        <div class="notice-banner">
          <strong>Setup Notice:</strong> Firebase web configuration in <code>frontend/js/config.js</code> is missing valid project keys.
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

  const cornerMenu = document.getElementById("cornerPortalMenu");
  if (cornerMenu && !window.__foodspotCornerBound) {
    window.__foodspotCornerBound = true;
    document.addEventListener("click", (e) => {
      const m = document.getElementById("cornerPortalMenu");
      if (m && m.open && !m.contains(e.target)) {
        m.open = false;
      }
    });
  }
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
          <p class="small">Discover restaurants &amp; street-food stalls — pre-order en route for today or scan the table QR to dine in &amp; pay effortlessly.</p>
        </div>
        <div>
          <h4 style="color:#fff;margin-top:0;">For Customers</h4>
          <p class="small"><a href="restaurants.html">Find Restaurants &amp; Stalls</a><br>
          <a href="index.html#tableScannerSection">Scan Table QR</a><br>
          <a href="orders.html">My Orders &amp; Bills</a><br>
          <a href="login.html">Customer Sign In</a></p>
        </div>
        <div>
          <h4 style="color:#fff;margin-top:0;">Help</h4>
          <p class="small"><a href="support.html">Customer Support</a><br>
          <a href="cart.html">Order Cart</a><br>
          Terms &amp; Privacy Policy</p>
        </div>
      </div>
      <div class="footer-bottom">
        <span>© ${new Date().getFullYear()} FoodSpot. All rights reserved.</span>
        <span class="small">
          Portals:
          <a href="login.html?portal=restaurant">Owner Login</a> ·
          <a href="restaurant-registration.html">Register Venue</a> ·
          <a href="login.html?portal=kitchen">Kitchen Staff</a> ·
          <a href="login.html?portal=admin">App Admin</a>
        </span>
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
  { href: "owner-dashboard.html", label: "Owner & Kitchen Overview", icon: "📊" },
  { href: "order-management.html", label: "Paid Orders & Status", icon: "🧾" },
  { href: "kitchen-dashboard.html", label: "Kitchen Full-Screen", icon: "🍳" },
  { href: "menu-management.html", label: "Menu (Photos & Videos)", icon: "🍽️" },
  { href: "table-management.html", label: "Table Numbers", icon: "🪑" },
  { href: "qr-management.html", label: "Public & Table QR Codes", icon: "📱" },
  { href: "staff-management.html", label: "Kitchen Staff Accounts", icon: "👥" },
  { href: "reports.html", label: "Revenue Reports", icon: "📈" },
  { href: "invoices.html", label: "Verified Bills & Payouts", icon: "📄" },
  { href: "restaurant-profile.html", label: "Venue Profile & Hours", icon: "🏪" },
  { href: "restaurant-registration.html", label: "Register Venue", icon: "➕" }
];

export function resolveDashboardLink(roles = []) {
  if (roles.includes("PLATFORM_ADMIN")) return "admin-dashboard.html";
  if (roles.includes("RESTAURANT_OWNER") || roles.includes("RESTAURANT_MANAGER")) return "owner-dashboard.html";
  if (roles.includes("KITCHEN_STAFF")) return "kitchen-dashboard.html";
  return "index.html";
}
