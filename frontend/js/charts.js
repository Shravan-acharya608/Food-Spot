import { escapeHtml, formatCurrency } from "./ui.js";

export function renderBarChart(containerId, entries, options = {}) {
  const el = document.getElementById(containerId);
  if (!el) return;
  if (!entries || entries.length === 0) {
    el.innerHTML = `<p class="muted small">No chart data available for this range.</p>`;
    return;
  }
  const maxVal = Math.max(...entries.map(([, v]) => Number(v) || 0), 1);
  const isCurrency = Boolean(options.currency);
  el.innerHTML = `
    <div style="display:flex;flex-direction:column;gap:0.65rem;">
      ${entries.map(([label, val]) => {
        const num = Number(val) || 0;
        const pct = Math.max(3, Math.round((num / maxVal) * 100));
        const display = isCurrency ? formatCurrency(num) : String(num);
        return `
          <div>
            <div class="flex-between small" style="margin-bottom:0.2rem;">
              <span><strong>${escapeHtml(label)}</strong></span>
              <span class="muted">${escapeHtml(display)}</span>
            </div>
            <div style="background:#efede9;border-radius:999px;height:12px;overflow:hidden;">
              <div style="width:${pct}%;height:100%;background:linear-gradient(90deg,#c83228,#e76f51);border-radius:999px;"></div>
            </div>
          </div>`;
      }).join("")}
    </div>`;
}
