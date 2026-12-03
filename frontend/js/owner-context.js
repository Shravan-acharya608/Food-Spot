import { api } from "./api.js";
import { escapeHtml } from "./ui.js";

export async function loadManagedRestaurants(selectId, onSelect) {
  const selectEl = document.getElementById(selectId);
  const restaurants = await api.get("/owner/restaurants");
  if (!restaurants || restaurants.length === 0) {
    if (selectEl) {
      selectEl.innerHTML = `<option value="">No restaurants found — Register one first</option>`;
    }
    onSelect(null, []);
    return;
  }

  const savedId = sessionStorage.getItem("foodspot_active_restaurant_id");
  const initial = restaurants.find(r => r.id === savedId) || restaurants[0];

  if (selectEl) {
    selectEl.innerHTML = restaurants.map(r =>
      `<option value="${escapeHtml(r.id)}" ${r.id === initial.id ? "selected" : ""}>${escapeHtml(r.name)} (${escapeHtml(r.approvalStatus)})</option>`
    ).join("");
    selectEl.addEventListener("change", () => {
      const chosen = restaurants.find(r => r.id === selectEl.value) || null;
      if (chosen) sessionStorage.setItem("foodspot_active_restaurant_id", chosen.id);
      onSelect(chosen, restaurants);
    });
  }

  sessionStorage.setItem("foodspot_active_restaurant_id", initial.id);
  onSelect(initial, restaurants);
}
