/**
 * Shared Live Kitchen Board & Smart Consolidated Voice Module.
 * Used inline on the Owner Dashboard (full owner + kitchen view for solo vendors)
 * and as the passive live reference + voice announcement screen on Kitchen Staff Display.
 */
import { api } from "./api.js";
import {
  escapeHtml, formatDate, formatTimeShort, formatOrderStatus,
  statusBadgeClass, renderLoading, renderEmpty, renderError, showToast
} from "./ui.js";

export function mountKitchenBoard({
  containerEl,
  voice,
  isOwnerView = false,
  getRestaurant = () => null
}) {
  if (!containerEl) return { refresh: async () => {} };

  let seenAnnouncementIds = new Set();
  let lastLoadedAnnouncements = [];

  containerEl.innerHTML = `
    <section class="card mb-2" style="border-left:5px solid var(--primary);">
      <div class="flex-between">
        <div>
          <h2 style="margin:0;font-size:1.15rem;">🔊 Smart Kitchen Voice Assistant</h2>
          <p id="kbVoiceStatusText" class="small muted" style="margin:0.2rem 0 0;">
            Voice announcements are muted. Tap <strong>Enable Voice Assistant</strong> once to automatically speak incoming paid orders and consolidated prep schedules.
          </p>
        </div>
        <div class="flex-row">
          <button id="kbToggleVoiceBtn" type="button" class="btn btn-sm btn-primary">Enable Voice Assistant</button>
          <button id="kbTestVoiceBtn" type="button" class="btn btn-sm btn-outline">Test Voice</button>
          <button id="kbEnableNotifBtn" type="button" class="btn btn-sm btn-outline">Background Alerts</button>
        </div>
      </div>
      <div class="flex-row mt-1 small">
        <label class="small">Speed:
          <select id="kbVoiceRateSel" class="form-control" style="display:inline-block;width:auto;padding:0.25rem 0.5rem;">
            <option value="0.85">0.85× (Clear)</option>
            <option value="0.98" selected>1.0× (Normal)</option>
            <option value="1.15">1.15× (Fast)</option>
          </select>
        </label>
        <label class="small"><input id="kbVoiceChimeChk" type="checkbox" checked> Play chime before speaking</label>
        <span class="muted">Passive cook monitor — announcements arrive automatically; no button clicks required while cooking.</span>
      </div>
    </section>

    ${isOwnerView ? `
      <section class="card mb-2">
        <div class="flex-between">
          <div>
            <h3 style="margin:0;font-size:1rem;">🍳 Cooking Stations &amp; Busy Buffer (Owner Setting)</h3>
            <p class="small muted" style="margin:0.15rem 0 0;">Controls parallel station scheduling and extra delay buffer across overlapping advance orders (IST).</p>
          </div>
          <form id="kbKitchenSettingsForm" class="flex-row">
            <label class="small">Stations
              <input id="kbCapacity" class="form-control" type="number" min="1" max="20" value="3" style="width:76px;display:inline-block;">
            </label>
            <label class="small">Busy +mins
              <input id="kbBusyMins" class="form-control" type="number" min="0" max="120" value="0" style="width:84px;display:inline-block;">
            </label>
            <button type="submit" class="btn btn-sm btn-secondary">Apply</button>
          </form>
        </div>
      </section>
    ` : ""}

    <div id="kbCompatBanner" class="notice-banner" style="display:none;"></div>
    <div id="kbLiveAlertBanner" class="live-alert-banner" style="display:none;"></div>

    <section class="card mb-2">
      <div class="flex-between mb-2">
        <div>
          <h2 style="margin:0;font-size:1.15rem;">🍲 Consolidated Dish Preparation Summary</h2>
          <p class="small muted" style="margin:0.15rem 0 0;">Combined active dish counts across overlapping orders and ready-by times (IST).</p>
        </div>
        <span id="kbLiveOrderCount" class="badge badge-amber">0 Active Paid</span>
      </div>
      <div id="kbConsolidatedDishesBox" class="grid grid-3"></div>
    </section>

    <section class="card mb-2">
      <div class="flex-between mb-2">
        <h2 style="margin:0;font-size:1.15rem;">📋 Live Verified Order Queue</h2>
        <span class="small muted">Auto-refreshes every 8s · Paid orders only</span>
      </div>
      <div id="kbLiveOrderTableBox"></div>
    </section>

    <section class="mb-2">
      <h2 style="margin:0 0 0.75rem;font-size:1.15rem;">⏱️ Active Order Preparation Schedules</h2>
      <div id="kbBoard" class="kds-grid"></div>
    </section>

    <section class="card">
      <div class="flex-between mb-2">
        <div>
          <h2 style="margin:0;font-size:1.15rem;">📜 Kitchen Voice Instruction Feed</h2>
          <p class="small muted" style="margin:0.15rem 0 0;">Automatic voice log for incoming orders, grouped prep batches, guest arrivals, and schedule updates.</p>
        </div>
      </div>
      <div id="kbAnnouncementsLogBox"></div>
    </section>
  `;

  const toggleVoiceBtn = containerEl.querySelector("#kbToggleVoiceBtn");
  const voiceStatusText = containerEl.querySelector("#kbVoiceStatusText");
  const voiceRateSel = containerEl.querySelector("#kbVoiceRateSel");
  const voiceChimeChk = containerEl.querySelector("#kbVoiceChimeChk");

  voice.onSpokenCallback = (announcementId) => {
    if (!announcementId || String(announcementId).startsWith("compat_") || String(announcementId).startsWith("manual_")) {
      return;
    }
    api.post(`/restaurant/kitchen/announcements/${encodeURIComponent(announcementId)}/acknowledge`, {}).catch(() => {});
  };

  voiceRateSel.value = String(voice.prefs.rate || 0.98);
  voiceChimeChk.checked = voice.prefs.chime !== false;

  voice.onStateChange = (st) => {
    if (!st.supported) {
      toggleVoiceBtn.disabled = true;
      voiceStatusText.textContent = "Browser Text-to-Speech is unavailable on this browser. Visual kitchen schedule remains live.";
      return;
    }
    if (st.enabled) {
      toggleVoiceBtn.textContent = st.speaking ? "Speaking... (Mute)" : "Mute Voice Assistant";
      toggleVoiceBtn.className = "btn btn-sm btn-accent";
      voiceStatusText.textContent = st.speaking
        ? "Speaking kitchen announcement now..."
        : `Voice Assistant active on this device. Queued: ${st.queuedCount}`;
    } else {
      toggleVoiceBtn.textContent = "Enable Voice Assistant";
      toggleVoiceBtn.className = "btn btn-sm btn-primary";
      voiceStatusText.textContent = "Voice announcements are muted. Tap Enable Voice Assistant to speak consolidated kitchen instructions automatically.";
    }
  };
  voice.notifyChange();

  toggleVoiceBtn.addEventListener("click", () => {
    if (voice.enabled) {
      voice.disable();
    } else {
      voice.enable(lastLoadedAnnouncements);
      const r = getRestaurant();
      if (r) refresh(r, true);
    }
  });

  containerEl.querySelector("#kbTestVoiceBtn").addEventListener("click", () => {
    const ok = voice.speakNow("Prepare 5 portions of Biryani. Three portions are required by 1:00 PM and two portions by 1:10 PM.");
    if (!ok) {
      showToast("Browser speech synthesis is unavailable here; visual kitchen queue remains active.", "error");
    } else {
      showToast("Playing sample consolidated kitchen announcement...", "info");
    }
  });

  containerEl.querySelector("#kbEnableNotifBtn").addEventListener("click", async () => {
    if (!("Notification" in window)) {
      showToast("Browser notifications are not supported on this device.", "error");
      return;
    }
    const perm = await Notification.requestPermission();
    showToast(perm === "granted" ? "Background notifications enabled!" : `Notification permission: ${perm}`, perm === "granted" ? "success" : "info");
  });

  voiceRateSel.addEventListener("change", () => voice.savePrefs({ rate: Number(voiceRateSel.value) }));
  voiceChimeChk.addEventListener("change", () => voice.savePrefs({ chime: voiceChimeChk.checked }));

  if (isOwnerView) {
    containerEl.querySelector("#kbKitchenSettingsForm")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      const r = getRestaurant();
      if (!r) return;
      try {
        await api.patch(`/restaurant/kitchen/settings?restaurantId=${encodeURIComponent(r.id)}`, {
          kitchenConcurrentCapacity: Number(containerEl.querySelector("#kbCapacity").value || 3),
          kitchenBusyExtraMinutes: Number(containerEl.querySelector("#kbBusyMins").value || 0)
        });
        showToast("Kitchen capacity & busy buffer saved!", "success");
        refresh(r, true);
      } catch (err) {
        showToast(err.message, "error");
      }
    });
  }

  function renderConsolidatedDishes(box, batches) {
    if (!batches || !batches.length) {
      box.innerHTML = `<p class="small muted" style="grid-column:1/-1;margin:0;">No active dish batches queued right now.</p>`;
      return;
    }
    box.innerHTML = batches.map(b => `
      <article class="card" style="background:#f8fafc;border-left:4px solid var(--primary);padding:0.9rem;">
        <div class="flex-between">
          <strong style="font-size:1.05rem;">${escapeHtml(b.dishName)}</strong>
          <span class="badge badge-red" style="font-size:0.85rem;">${b.totalQuantity} portions</span>
        </div>
        <div class="small mt-1">
          ${(b.slots || []).map(s => `
            <div class="flex-between" style="padding:0.2rem 0;border-bottom:1px dashed var(--border);">
              <span><strong>${s.quantity}×</strong> ${s.tableReference ? `Table ${escapeHtml(s.tableReference)}` : escapeHtml(s.orderNumber)}</span>
              <strong>By ${escapeHtml(s.readyBy)}</strong>
            </div>
          `).join("")}
        </div>
      </article>
    `).join("");
  }

  function updateBanner(announcements, activeOrders) {
    const banner = containerEl.querySelector("#kbLiveAlertBanner");
    if (!announcements || !announcements.length) {
      banner.style.display = "none";
      return;
    }
    const latest = announcements[0];
    const isFresh = (Date.now() - (latest.createdAt || 0)) < 15 * 60_000;
    if (!isFresh && seenAnnouncementIds.has(latest.id)) {
      banner.style.display = "none";
      return;
    }
    const match = (activeOrders || []).find(o => o.id === latest.orderId);
    const tableInfo = (latest.tableReference || match?.tableReference) ? ` • Table ${escapeHtml(latest.tableReference || match.tableReference)}` : "";

    banner.style.display = "block";
    banner.innerHTML = `
      <div class="flex-between">
        <div>
          <span class="badge badge-red">${escapeHtml(latest.type)}</span>
          <strong style="margin-left:0.4rem;">${escapeHtml(latest.message)}</strong>
          ${tableInfo ? `<span class="small muted">${tableInfo}</span>` : ""}
        </div>
        <button id="kbBannerReplayBtn" type="button" class="btn btn-sm btn-primary">🔊 Replay</button>
      </div>`;
    banner.querySelector("#kbBannerReplayBtn")?.addEventListener("click", () => voice.speakNow(latest.message, latest.id));

    if (!seenAnnouncementIds.has(latest.id)) {
      seenAnnouncementIds.add(latest.id);
      if (isFresh) showToast(latest.message, "info");
    }
  }

  function renderTable(box, orders, schedulesMap) {
    if (!orders.length) {
      renderEmpty(box, "No active verified paid orders in queue", "Only verified paid walk-in, Table QR, and en-route advance orders appear here.");
      return;
    }
    box.innerHTML = `<div class="table-wrap"><table class="data-table">
      <thead>
        <tr>
          <th>Table / Arrival</th>
          <th>Order #</th>
          <th>Dishes &amp; Qty</th>
          <th>Schedule (IST)</th>
          <th>Status</th>
        </tr>
      </thead>
      <tbody>
        ${orders.map(o => {
          const sched = schedulesMap.get(o.id);
          const resolvedPrep = resolveOrderPrepMinutes(o);
          const resolvedStartMs = sched?.scheduledPrepStartAt || o.scheduledPrepStartAt || o.createdAt;
          const resolvedReadyMs = sched?.estimatedReadyAt || sched?.tasks?.[0]?.plannedFinishAt || o.estimatedReadyAt || o.expectedArrivalAt || parseLegacyReadyTargetMs(o, resolvedPrep);
          const hasPreOrder = isScheduledPreOrder(o);
          const tableCol = o.tableReference
            ? `<strong>Table ${escapeHtml(o.tableReference)}</strong>`
            : `<span class="badge badge-amber">${escapeHtml(hasPreOrder ? "En-Route Pre-Order" : (o.orderType || "ORDER").replaceAll("_", " "))}</span>`;
          const itemsSummary = (o.itemsSnapshot || [])
            .map(i => `<div><strong>${i.quantity}×</strong> ${escapeHtml(i.itemName)} <span class="muted">(${i.preparationTimeMinutes ?? 15}m)</span></div>`).join("");
          const prepStartText = formatTimeShort(resolvedStartMs);
          const readyTargetText = resolvedReadyMs ? formatTimeShort(resolvedReadyMs) : "ASAP";
          const arrivalText = hasPreOrder
            ? `<strong>Ready By: ${readyTargetText}</strong><br><span class="muted">Start Prep: ${prepStartText} · Dish Prep: ${resolvedPrep}m</span>`
            : `<strong>Ready By: ${readyTargetText}</strong><br><span class="muted">Start Prep: ${prepStartText} · Dish Prep: ~${resolvedPrep}m</span>`;
          return `
            <tr>
              <td>${tableCol}${o.arrivalConfirmed ? `<div><span class="badge badge-green">Guest Seated</span></div>` : ""}</td>
              <td><strong>${escapeHtml(o.orderNumber)}</strong><div><span class="badge badge-green">PAID VERIFIED</span></div></td>
              <td>${itemsSummary}</td>
              <td class="small">${arrivalText}</td>
              <td><span class="badge ${statusBadgeClass(o.status)}">${escapeHtml(formatOrderStatus(o.status))}</span></td>
            </tr>`;
        }).join("")}
      </tbody>
    </table></div>`;
  }

  function renderTickets(board, orders, schedulesMap) {
    if (!orders.length) {
      renderEmpty(board, "Kitchen schedule is clear", "Confirmed paid orders and scheduled en-route orders appear automatically.");
      return;
    }
    board.innerHTML = orders.map(o => {
      const sched = schedulesMap.get(o.id);
      const cls = o.status === "PREPARING" ? "preparing"
        : (["READY", "READY_FOR_PICKUP", "READY_FOR_DELIVERY", "SERVED"].includes(o.status) ? "ready" : "");
      const tasks = sched?.tasks || [];
      const resolvedPrep = resolveOrderPrepMinutes(o);
      const resolvedStartMs = sched?.scheduledPrepStartAt || o.scheduledPrepStartAt || o.createdAt;
      const resolvedReadyMs = sched?.estimatedReadyAt || tasks?.[0]?.plannedFinishAt || o.estimatedReadyAt || o.expectedArrivalAt || parseLegacyReadyTargetMs(o, resolvedPrep);
      const hasPreOrder = isScheduledPreOrder(o);
      return `
        <article class="card kds-ticket ${cls}">
          <div class="flex-between">
            <strong>${escapeHtml(o.orderNumber)} ${o.tableReference ? `• Table ${escapeHtml(o.tableReference)}` : ""}</strong>
            <span class="badge ${statusBadgeClass(o.status)}">${escapeHtml(formatOrderStatus(o.status))}</span>
          </div>
          <div class="flex-row mt-1">
            <span class="badge badge-green">PAID VERIFIED</span>
            <strong>Ready Target: ${resolvedReadyMs ? formatTimeShort(resolvedReadyMs) : `~${resolvedPrep}m`}</strong>
          </div>
          <p class="small muted" style="margin:0.2rem 0;">
            ${escapeHtml(hasPreOrder ? "ADVANCE / PICKUP" : (o.orderType || "ORDER").replaceAll("_", " "))} • Dish Prep ${resolvedPrep} mins
            ${o.delayMinutes > 0 ? `• +${o.delayMinutes}m delay` : ""}
          </p>
          ${o.customerArrivalMessage ? `<p class="small" style="margin:0.2rem 0;"><strong>Guest Note:</strong> ${escapeHtml(o.customerArrivalMessage)}</p>` : ""}
          ${hasPreOrder ? `
            <div class="small" style="background:var(--secondary);padding:0.45rem 0.6rem;border-radius:6px;margin:0.35rem 0;">
              <strong>Scheduled Pre-Order:</strong> Arrival ${resolvedReadyMs ? formatTimeShort(resolvedReadyMs) : escapeHtml(o.pickupTime || o.expectedArrivalDisplay || "—")}
              • Start Prep: <strong>${formatTimeShort(resolvedStartMs)}</strong>
              • Ready Target: <strong>${formatTimeShort(resolvedReadyMs)}</strong>
              ${o.arrivalConfirmed ? ` • <span class="badge badge-green">Seated Table ${escapeHtml(o.tableReference || "")}</span>` : (o.orderType === "ADVANCE_DINE_IN" ? " • Awaiting Table QR Scan" : "")}
            </div>` : ""}
          <ul style="margin:0.4rem 0 0;padding-left:1.1rem;">
            ${(o.itemsSnapshot || []).map(i => `
              <li class="small" style="margin-bottom:0.25rem;">
                <strong>${i.quantity}× ${escapeHtml(i.itemName)}</strong> (${i.preparationTimeMinutes ?? 15}m)
                ${i.spiceLevel ? `<span class="badge badge-red">${escapeHtml(i.spiceLevel)}</span>` : ""}
                ${(i.customizationsSummary || []).length ? `<div class="muted">${escapeHtml(i.customizationsSummary.join(", "))}</div>` : ""}
                ${i.instructions ? `<div class="muted">Note: ${escapeHtml(i.instructions)}</div>` : ""}
              </li>`).join("")}
          </ul>
          ${tasks.length ? `
            <div class="small muted mt-1" style="border-top:1px dashed var(--border);padding-top:0.35rem;">
              <strong>Station Plan (${sched.kitchenCapacityUsed || 3} stations):</strong>
              ${tasks.map(t => `Stn ${t.stationIndex}: ${t.quantity}× ${escapeHtml(t.itemName)} (${formatTimeShort(t.plannedStartAt)}–${formatTimeShort(t.plannedFinishAt)})`).join(" | ")}
            </div>` : ""}
          ${o.kitchenDelayNote ? `<p class="small" style="color:var(--primary);margin:0.4rem 0 0;">Update: ${escapeHtml(o.kitchenDelayNote)}</p>` : ""}
        </article>`;
    }).join("");
  }

  function renderAnnouncements(box, list) {
    if (!list.length) {
      renderEmpty(box, "No voice announcements yet", "Announcements appear here automatically when paid orders arrive or prep times fall due.");
      return;
    }
    box.innerHTML = list.map(a => `
      <div class="flex-between small" style="padding:0.6rem 0;border-bottom:1px solid var(--border);">
        <div style="flex:1;min-width:220px;">
          <span class="badge badge-gray">${escapeHtml(a.type)}</span>
          <strong style="margin-left:0.35rem;">${escapeHtml(a.message)}</strong>
          <div class="muted">${formatDate(a.createdAt)} ${a.tableReference ? `• Table ${escapeHtml(a.tableReference)}` : ""}</div>
        </div>
        <button type="button" class="btn btn-sm btn-outline kb-replay-btn" data-msg="${escapeHtml(a.message)}" data-id="${escapeHtml(a.id)}">🔊 Replay</button>
      </div>
    `).join("");

    box.querySelectorAll(".kb-replay-btn").forEach(b => {
      b.addEventListener("click", () => voice.speakNow(b.dataset.msg, b.dataset.id));
    });
  }

  function istDateStrFromMs(ms) {
    return new Date(Number(ms || Date.now()) + 5.5 * 3600_000).toISOString().slice(0, 10);
  }

  function isScheduledPreOrder(o) {
    if (!o) return false;
    return Boolean(
      o.advanceOrder
      || o.expectedArrivalAt
      || o.expectedArrivalDisplay
      || (o.pickupTime && String(o.pickupTime).trim())
      || o.orderType === "ADVANCE_DINE_IN"
    );
  }

  function resolveOrderPrepMinutes(o) {
    const itemPreps = (o?.itemsSnapshot || [])
      .map(i => Number(i.preparationTimeMinutes ?? -1))
      .filter(m => m >= 0);
    if (itemPreps.length > 0) {
      return Math.max(...itemPreps);
    }
    return Math.max(0, Number(o?.estimatedPreparationTimeMinutes ?? 15));
  }

  function parseLegacyReadyTargetMs(o, prepMins) {
    if (o.estimatedReadyAt) return Number(o.estimatedReadyAt);
    if (o.expectedArrivalAt) return Number(o.expectedArrivalAt);
    const raw = String(o.pickupTime || o.expectedArrivalDisplay || "").trim();
    if (raw) {
      const parsedIso = Date.parse(raw);
      if (!Number.isNaN(parsedIso) && raw.includes("-")) return parsedIso;

      const baseDate = istDateStrFromMs(o.createdAt || Date.now());
      const m24 = raw.match(/^(\d{1,2}):(\d{2})$/);
      if (m24) {
        const hh = String(Math.min(23, Number(m24[1]))).padStart(2, "0");
        const mm = String(Math.min(59, Number(m24[2]))).padStart(2, "0");
        return Date.parse(`${baseDate}T${hh}:${mm}:00+05:30`);
      }
      const m12 = raw.match(/^(\d{1,2}):(\d{2})\s*(am|pm)$/i);
      if (m12) {
        let hhNum = Number(m12[1]) % 12;
        if (m12[3].toLowerCase() === "pm") hhNum += 12;
        const hh = String(hhNum).padStart(2, "0");
        const mm = String(Math.min(59, Number(m12[2]))).padStart(2, "0");
        return Date.parse(`${baseDate}T${hh}:${mm}:00+05:30`);
      }
    }
    return Number(o.createdAt || Date.now()) + prepMins * 60_000;
  }

  function computeCompatOrderTimings(o, busyExtraMins = 0, fallbackNow = Date.now()) {
    const prepMins = resolveOrderPrepMinutes(o);
    const createdMs = Number(o.createdAt || fallbackNow);
    const requestedReadyMs = parseLegacyReadyTargetMs(o, prepMins);
    const scheduledPre = isScheduledPreOrder(o);

    if (scheduledPre) {
      const idealStart = requestedReadyMs - (prepMins + busyExtraMins) * 60_000;
      if (idealStart <= createdMs) {
        return {
          scheduledPre: true,
          prepMins,
          createdMs,
          prepStartMs: createdMs,
          readyMs: Math.max(requestedReadyMs, createdMs + (prepMins + busyExtraMins) * 60_000)
        };
      }
      return {
        scheduledPre: true,
        prepMins,
        createdMs,
        prepStartMs: idealStart,
        readyMs: requestedReadyMs
      };
    }

    return {
      scheduledPre: false,
      prepMins,
      createdMs,
      prepStartMs: createdMs,
      readyMs: createdMs + (prepMins + busyExtraMins) * 60_000
    };
  }

  function buildClientConsolidatedDishes(activeOrders, busyExtraMins = 0) {
    const byDish = new Map();
    for (const o of activeOrders) {
      const timing = computeCompatOrderTimings(o, busyExtraMins);
      const readyStr = formatTimeShort(timing.readyMs) || o.expectedArrivalDisplay || o.pickupTime || "ASAP";
      for (const item of (o.itemsSnapshot || [])) {
        const name = (item.itemName || "Dish").trim();
        const dishPrep = Math.max(0, Number(item.preparationTimeMinutes ?? timing.prepMins));
        const dishStart = timing.scheduledPre
          ? Math.max(timing.createdMs, timing.readyMs - (dishPrep + busyExtraMins) * 60_000)
          : timing.createdMs;
        if (!byDish.has(name)) byDish.set(name, []);
        byDish.get(name).push({
          orderNumber: o.orderNumber || "",
          tableReference: o.tableReference || "",
          quantity: Number(item.quantity || 1),
          readyMs: timing.readyMs,
          readyBy: readyStr,
          prepStartAt: dishStart
        });
      }
    }
    const batches = [];
    for (const [dishName, slots] of byDish.entries()) {
      slots.sort((a, b) => a.readyMs - b.readyMs);
      const totalQuantity = slots.reduce((sum, s) => sum + Number(s.quantity || 0), 0);
      batches.push({ dishName, totalQuantity, slots });
    }
    return batches;
  }

  function buildCompatKitchenBoardData(restaurant, rawOrders) {
    const paidOrders = (Array.isArray(rawOrders) ? rawOrders : []).filter(o =>
      o && o.status !== "AWAITING_PAYMENT"
      && (!o.paymentStatus || o.paymentStatus === "SUCCESS" || o.paymentStatus === "PARTIALLY_REFUNDED")
    );
    const activeOrders = paidOrders.filter(o =>
      !["COMPLETED", "CANCELLED", "REJECTED", "DELIVERED", "AWAITING_PAYMENT"].includes(o.status)
    );
    const now = Date.now();
    const schedules = [];
    const announcements = [];
    const cap = Number(restaurant?.kitchenConcurrentCapacity || 3);

    const DUE_TOLERANCE_MS = 60_000;
    const LOOKAHEAD_MS = 15 * 60_000;
    const READY_SPAN_MS = 15 * 60_000;
    const busyExtraMins = Math.max(0, Number(restaurant?.kitchenBusyExtraMinutes || 0));
    const batches = buildClientConsolidatedDishes(activeOrders, busyExtraMins);

    const demandsByDish = new Map();
    const orderMeta = new Map();

    for (const o of activeOrders) {
      const timing = computeCompatOrderTimings(o, busyExtraMins, now);
      const tasks = (o.itemsSnapshot || []).map((it, idx) => {
        const dishCookMins = Math.max(0, Number(it.preparationTimeMinutes ?? timing.prepMins));
        const taskStart = timing.scheduledPre
          ? Math.max(timing.createdMs, timing.readyMs - (dishCookMins + busyExtraMins) * 60_000)
          : timing.createdMs;
        return {
          stationIndex: (idx % Math.max(1, cap)) + 1,
          quantity: Number(it.quantity || 1),
          itemName: it.itemName || "Dish",
          plannedStartAt: taskStart,
          plannedFinishAt: timing.readyMs
        };
      });
      schedules.push({
        orderId: o.id,
        scheduledPrepStartAt: timing.prepStartMs,
        estimatedReadyAt: timing.readyMs,
        kitchenCapacityUsed: cap,
        tasks
      });
      orderMeta.set(o.id, {
        scheduledPre: timing.scheduledPre,
        prepMins: timing.prepMins,
        createdMs: timing.createdMs,
        readyAt: timing.readyMs,
        orderPrepStart: timing.prepStartMs
      });

      const items = o.itemsSnapshot || [];
      for (const it of items) {
        const dishName = String(it.itemName || "Dish").trim();
        const dishKey = dishName.toLowerCase();
        const dishCookMins = Math.max(0, Number(it.preparationTimeMinutes ?? timing.prepMins));
        const dishPrepStart = timing.scheduledPre
          ? Math.max(timing.createdMs, timing.readyMs - (dishCookMins + busyExtraMins) * 60_000)
          : timing.createdMs;
        if (!demandsByDish.has(dishKey)) demandsByDish.set(dishKey, []);
        demandsByDish.get(dishKey).push({
          order: o,
          scheduledPre: timing.scheduledPre,
          item: it,
          dishKey,
          dishName,
          qty: Math.max(1, Number(it.quantity || 1)),
          readyAt: timing.readyMs,
          dishPrepStart,
          orderDishKey: `${o.id}::${dishKey}`
        });
      }
    }

    const handledOrderDishes = new Set();

    // Cluster nearby due advance/active dish demands (>= 2 orders within 15 min ready window)
    for (const [, rawDemands] of demandsByDish.entries()) {
      const demands = rawDemands
        .filter(d => !d.scheduledPre || d.dishPrepStart <= now + LOOKAHEAD_MS)
        .sort((a, b) => a.readyAt - b.readyAt);
      for (let i = 0; i < demands.length; ) {
        const anchor = demands[i];
        const anchorDue = !anchor.scheduledPre || anchor.dishPrepStart <= now + DUE_TOLERANCE_MS;
        if (!anchorDue) {
          i++;
          continue;
        }
        const cluster = [anchor];
        let j = i + 1;
        while (j < demands.length && (demands[j].readyAt - anchor.readyAt) <= READY_SPAN_MS) {
          cluster.push(demands[j]);
          j++;
        }
        const distinctOrders = new Set(cluster.map(d => d.order.id));
        if (distinctOrders.size >= 2) {
          const totalQty = cluster.reduce((sum, d) => sum + d.qty, 0);
          const qtyByTime = new Map();
          for (const d of cluster) {
            const label = formatTimeShort(d.readyAt) || d.order.expectedArrivalDisplay || d.order.pickupTime || "ASAP";
            qtyByTime.set(label, (qtyByTime.get(label) || 0) + d.qty);
            handledOrderDishes.add(d.orderDishKey);
          }
          const timeParts = Array.from(qtyByTime.entries()).map(([timeLabel, qty]) =>
            `${qty} ${qty === 1 ? "portion is" : "portions are"} required by ${timeLabel}`
          );
          announcements.push({
            id: `compat_batch_${anchor.dishKey}_${Array.from(distinctOrders).sort().join("_")}`,
            type: "PREP_START_DUE",
            message: `Prepare ${totalQty} ${totalQty === 1 ? "portion" : "portions"} of ${anchor.dishName}. ${timeParts.join(" and ")}.`,
            createdAt: anchor.dishPrepStart,
            triggerAfter: anchor.dishPrepStart,
            acknowledged: false,
            tableReference: ""
          });
          i = j;
        } else {
          i++;
        }
      }
    }

    for (const o of activeOrders) {
      const meta = orderMeta.get(o.id);
      const prepMins = meta.prepMins;
      const readyAt = meta.readyAt;
      const prepStart = meta.orderPrepStart;
      const dest = o.tableReference ? `Table ${o.tableReference}` : `Order ${o.orderNumber}`;
      const items = o.itemsSnapshot || [];
      const itemPhrase = items.map(i => `${i.quantity} ${i.itemName}`).join(", ");
      const unbatchedItems = items.filter(it =>
        !handledOrderDishes.has(`${o.id}::${String(it.itemName || "Dish").trim().toLowerCase()}`)
      );

      if (meta.scheduledPre) {
        if (prepStart <= now + DUE_TOLERANCE_MS) {
          if (unbatchedItems.length > 0 || items.length === 0) {
            const phrase = unbatchedItems.map(i => `${i.quantity} ${i.itemName}`).join(", ") || itemPhrase || "order";
            announcements.push({
              id: `compat_prep_due_${o.id}_${prepStart}`,
              orderId: o.id,
              tableReference: o.tableReference || "",
              type: "PREP_START_DUE",
              message: `Start preparing ${phrase} for ${dest}. Required by ${formatTimeShort(readyAt)}. Prep time ${prepMins} mins.`,
              createdAt: prepStart,
              triggerAfter: prepStart,
              acknowledged: false
            });
          }
        } else {
          // Visual-only entry in log until computed prepStart falls due
          announcements.push({
            id: `compat_sched_${o.id}_${prepStart}`,
            orderId: o.id,
            tableReference: o.tableReference || "",
            type: "ADVANCE_ORDER_SCHEDULED",
            message: `Scheduled silently until ${formatTimeShort(prepStart)}: ${itemPhrase || "order"} for ${dest} (Required by ${formatTimeShort(readyAt)}, Dish prep ${prepMins}m).`,
            createdAt: Number(o.updatedAt || o.createdAt || now),
            triggerAfter: prepStart,
            acknowledged: false
          });
        }
      } else if (unbatchedItems.length > 0 || items.length === 0) {
        const phrase = unbatchedItems.map(i => `${i.quantity} ${i.itemName}`).join(", ") || itemPhrase || "order";
        announcements.push({
          id: `compat_ord_${o.id}`,
          orderId: o.id,
          tableReference: o.tableReference || "",
          type: "NEW_ORDER",
          message: `New order! Prepare ${phrase} for ${dest}. Required by ${formatTimeShort(readyAt)}. Prep time ${prepMins} mins.`,
          createdAt: Number(o.updatedAt || o.createdAt || now),
          triggerAfter: now,
          acknowledged: false
        });
      }
    }

    announcements.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
    return {
      restaurant,
      kitchenConcurrentCapacity: cap,
      kitchenBusyExtraMinutes: Number(restaurant?.kitchenBusyExtraMinutes || 0),
      orders: paidOrders,
      schedules,
      consolidatedDishes: batches,
      announcements: announcements.slice(0, 50),
      compatFallback: true
    };
  }

  async function refresh(restaurant, silent = false) {
    const compatBanner = containerEl.querySelector("#kbCompatBanner");
    const liveBanner = containerEl.querySelector("#kbLiveAlertBanner");
    const tableBox = containerEl.querySelector("#kbLiveOrderTableBox");
    const board = containerEl.querySelector("#kbBoard");
    const dishesBox = containerEl.querySelector("#kbConsolidatedDishesBox");
    const logBox = containerEl.querySelector("#kbAnnouncementsLogBox");

    if (!restaurant) {
      if (compatBanner) compatBanner.style.display = "none";
      if (liveBanner) liveBanner.style.display = "none";
      renderEmpty(board, "No restaurant selected");
      tableBox.innerHTML = "";
      dishesBox.innerHTML = "";
      logBox.innerHTML = "";
      return;
    }
    if (!silent && !board.innerHTML) {
      renderLoading(board, "Loading live kitchen schedule...");
    }

    try {
      let data;
      try {
        data = await api.get(`/restaurant/kitchen/board?restaurantId=${encodeURIComponent(restaurant.id)}`);
        if (compatBanner) compatBanner.style.display = "none";
      } catch (boardErr) {
        const rawOrders = await api.get(`/restaurant/orders?restaurantId=${encodeURIComponent(restaurant.id)}`);
        data = buildCompatKitchenBoardData(restaurant, rawOrders);
        if (compatBanner) {
          compatBanner.style.display = "block";
          compatBanner.innerHTML = "<strong>Compatibility Monitor Active:</strong> Live verified orders are loaded from <code>/api/restaurant/orders</code>. Redeploy <code>foodspot-web/backend</code> on Render when ready for server-side <code>KitchenController</code> alerts.";
        }
      }

      if (isOwnerView) {
        const capEl = containerEl.querySelector("#kbCapacity");
        const busyEl = containerEl.querySelector("#kbBusyMins");
        if (capEl && document.activeElement !== capEl) capEl.value = data.kitchenConcurrentCapacity || 3;
        if (busyEl && document.activeElement !== busyEl) busyEl.value = data.kitchenBusyExtraMinutes || 0;
      }

      const allOrders = data.orders || [];
      const schedulesMap = new Map((data.schedules || []).map(s => [s.orderId, s]));
      const announcements = data.announcements || [];
      lastLoadedAnnouncements = announcements;

      voice.enqueueAnnouncements(announcements);

      const activeOrders = allOrders.filter(o =>
        !["COMPLETED", "CANCELLED", "REJECTED", "DELIVERED", "AWAITING_PAYMENT"].includes(o.status)
      );
      containerEl.querySelector("#kbLiveOrderCount").textContent = `${activeOrders.length} Active Paid`;

      updateBanner(announcements, activeOrders);
      renderConsolidatedDishes(dishesBox, data.consolidatedDishes || []);
      renderTable(tableBox, activeOrders, schedulesMap);
      renderTickets(board, activeOrders, schedulesMap);
      renderAnnouncements(logBox, announcements);
    } catch (err) {
      if (!silent) {
        if (compatBanner) compatBanner.style.display = "none";
        renderError(board, err.message || "Unable to load kitchen schedule right now.", () => refresh(restaurant, false));
        renderEmpty(tableBox, "Kitchen queue unavailable", err.message || "Retry once backend connection recovers.");
        dishesBox.innerHTML = `<p class="small muted" style="grid-column:1/-1;margin:0;">Unable to load consolidated dish summary.</p>`;
        renderEmpty(logBox, "Voice instruction log unavailable");
        showToast(err.message || "Failed to load kitchen monitor", "error");
      }
    }
  }

  return { refresh };
}
