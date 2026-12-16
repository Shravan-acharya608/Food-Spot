import { api, readSessionCache, writeSessionCache } from "./api.js";
import { auth } from "./firebase-init.js";
import { escapeHtml, showToast } from "./ui.js";

function renderSelectorAndNotify(selectId, restaurants, onSelect) {
  const selectEl = document.getElementById(selectId);
  if (!restaurants || restaurants.length === 0) {
    if (selectEl) {
      selectEl.innerHTML = `<option value="">No restaurants found — Register one first</option>`;
    }
    onSelect(null, null, []);
    return null;
  }

  const savedId = sessionStorage.getItem("foodspot_active_restaurant_id");
  const initial = restaurants.find(r => r.id === savedId)
    || restaurants.find(r => r.approvalStatus === "APPROVED" && r.active)
    || restaurants.find(r => r.approvalStatus === "APPROVED")
    || restaurants[0];

  if (selectEl) {
    selectEl.innerHTML = restaurants.map(r =>
      `<option value="${escapeHtml(r.id)}" ${r.id === initial.id ? "selected" : ""}>${escapeHtml(r.name)} (${escapeHtml(r.approvalStatus)})</option>`
    ).join("");
    selectEl.onchange = () => {
      const chosen = restaurants.find(r => r.id === selectEl.value) || null;
      if (chosen) sessionStorage.setItem("foodspot_active_restaurant_id", chosen.id);
      onSelect(chosen, null, restaurants);
    };
  }

  sessionStorage.setItem("foodspot_active_restaurant_id", initial.id);
  onSelect(initial, null, restaurants);
  return initial;
}

export async function loadManagedRestaurants(selectId, onSelect) {
  const uid = auth?.currentUser?.uid || "owner";
  const cacheKey = `owner_rests_${uid}`;
  const cached = readSessionCache(cacheKey, 120_000);
  const cachedJson = cached ? JSON.stringify(cached) : null;

  if (cached) {
    renderSelectorAndNotify(selectId, cached, onSelect);
  }

  let restaurants = [];
  try {
    restaurants = await api.get("/owner/restaurants");
    writeSessionCache(cacheKey, restaurants || []);
  } catch (err) {
    if (!cached) {
      showToast(err.message || "Could not load your restaurants.", "error");
      onSelect(null, err, []);
    }
    return;
  }

  if (!cached || JSON.stringify(restaurants || []) !== cachedJson) {
    renderSelectorAndNotify(selectId, restaurants, onSelect);
  }
}
