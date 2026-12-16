/**
 * Shared Payment Selector & Gateway Launcher (Razorpay with UPI / Google Pay / PhonePe focus).
 * Never simulates payment success: uses authoritative backend /payments/verify or Sandbox mode when server-enabled.
 */
import { escapeHtml, formatCurrency, openModal, closeModal, showToast } from "./ui.js";

export function renderPaymentChannelSelector(selected = "GPAY", namePrefix = "fsPayChannel") {
  const opts = [
    {
      id: "GPAY",
      title: "Google Pay (UPI)",
      subtitle: "Instant UPI intent / QR via Razorpay",
      badge: "UPI App"
    },
    {
      id: "PHONEPE",
      title: "PhonePe (UPI)",
      subtitle: "Instant UPI intent / QR via Razorpay",
      badge: "UPI App"
    },
    {
      id: "RAZORPAY",
      title: "Razorpay (Paytm, UPI, Cards & NetBanking)",
      subtitle: "All online payment methods",
      badge: "All Methods"
    }
  ];

  return `
    <div class="payment-channel-list" role="radiogroup" aria-label="Choose Online Payment Method" style="display:flex;flex-direction:column;gap:0.5rem;">
      ${opts.map(o => `
        <label class="card" style="padding:0.65rem 0.85rem;display:flex;align-items:center;gap:0.65rem;cursor:pointer;border:1.5px solid ${selected === o.id ? "var(--primary)" : "var(--border)"};background:${selected === o.id ? "#fff7f7" : "var(--surface)"};margin:0;">
          <input type="radio" name="${escapeHtml(namePrefix)}" value="${escapeHtml(o.id)}" ${selected === o.id ? "checked" : ""}>
          <div style="flex:1;min-width:0;">
            <div style="font-weight:700;font-size:0.95rem;">${escapeHtml(o.title)}</div>
            <div class="small muted">${escapeHtml(o.subtitle)}</div>
          </div>
          <span class="badge ${o.id === "RAZORPAY" ? "badge-amber" : "badge-green"}">${escapeHtml(o.badge)}</span>
        </label>
      `).join("")}
    </div>
    <p class="small muted mt-1" style="margin-bottom:0;">Secured by Razorpay cryptographic signature verification. Orders confirm only after verified payment.</p>
  `;
}

export function bindPaymentChannelRadios(containerEl = document, namePrefix = "fsPayChannel") {
  const radios = containerEl.querySelectorAll(`input[name="${namePrefix}"]`);
  const updateStyles = () => {
    radios.forEach(r => {
      const label = r.closest("label");
      if (!label) return;
      label.style.borderColor = r.checked ? "var(--primary)" : "var(--border)";
      label.style.background = r.checked ? "#fff7f7" : "var(--surface)";
    });
  };
  radios.forEach(r => r.addEventListener("change", updateStyles));
}

export function getSelectedPaymentChannel(containerEl = document, namePrefix = "fsPayChannel") {
  return containerEl.querySelector(`input[name="${namePrefix}"]:checked`)?.value || "GPAY";
}

export function ensureRazorpayScript() {
  if (window.Razorpay) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const s = document.createElement("script");
    s.src = "https://checkout.razorpay.com/v1/checkout.js";
    s.onload = resolve;
    s.onerror = () => reject(new Error("Could not load Razorpay Checkout SDK. Check network connection."));
    document.head.appendChild(s);
  });
}

export async function launchGatewayCheckout({
  order,
  payInit,
  paymentChannel = "GPAY",
  verifyFn,
  onSuccess,
  onIncompleteOrFailed
}) {
  if (payInit.payment?.gateway === "RAZORPAY" && payInit.razorpayKeyId) {
    await ensureRazorpayScript();
    let completed = false;
    const isUpiFocus = paymentChannel === "GPAY" || paymentChannel === "PHONEPE";
    const options = {
      key: payInit.razorpayKeyId,
      amount: Math.round(Number(order.total || 0) * 100),
      currency: "INR",
      name: "FoodSpot",
      description: `Order ${order.orderNumber} — ${order.restaurantName}`,
      order_id: payInit.payment.gatewayOrderId,
      prefill: {
        name: payInit.customerName || order.customerName || undefined,
        email: payInit.customerEmail || undefined,
        contact: payInit.customerPhone || order.customerPhone || undefined,
        method: isUpiFocus ? "upi" : undefined
      },
      theme: { color: "#E23744" },
      handler: async (resp) => {
        completed = true;
        try {
          const verified = await verifyFn({
            paymentId: payInit.payment.id,
            gatewayOrderId: resp.razorpay_order_id,
            gatewayPaymentId: resp.razorpay_payment_id,
            gatewaySignature: resp.razorpay_signature
          });
          showToast("Payment verified! Order sent directly to the kitchen.", "success");
          if (typeof onSuccess === "function") await onSuccess(verified, resp);
        } catch (err) {
          showToast(err.message || "Payment signature verification failed.", "error");
          if (typeof onIncompleteOrFailed === "function") await onIncompleteOrFailed(err);
        }
      },
      modal: {
        ondismiss: async () => {
          if (!completed) {
            showToast("Payment was not completed yet.", "info");
            if (typeof onIncompleteOrFailed === "function") await onIncompleteOrFailed(null);
          }
        }
      }
    };

    if (isUpiFocus) {
      options.config = {
        display: {
          blocks: {
            upi_apps: {
              name: paymentChannel === "GPAY" ? "Pay with Google Pay / UPI" : "Pay with PhonePe / UPI",
              instruments: [{ method: "upi", flows: ["intent", "qr", "collect"] }]
            }
          },
          sequence: ["block.upi_apps"],
          preferences: { show_default_blocks: true }
        }
      };
    }

    const rzp = new window.Razorpay(options);
    rzp.on("payment.failed", (resp) => {
      showToast(resp?.error?.description || "Payment declined. Please retry.", "error");
    });
    rzp.open();
    return;
  }

  if (payInit.payment?.gateway === "DEMO_SANDBOX" && payInit.demoMode) {
    openModal("Admin Payment Test Mode (Sandbox)", `
      <div style="text-align:center;">
        <span class="badge badge-amber">ADMIN DEMO PAYMENT MODE • NO REAL CHARGE</span>
        <h2 style="margin:0.5rem 0;">${formatCurrency(order.total)}</h2>
        <p class="small muted">Selected option: <strong>${escapeHtml(paymentChannel)}</strong>. Admin-enabled Demo Testing Mode is active for end-to-end verification. Live Razorpay checkout runs automatically once switched back to Production Mode.</p>
        <div class="flex-row" style="justify-content:center;gap:0.6rem;margin-top:1rem;">
          <button id="fsSandboxFailBtn" type="button" class="btn btn-sm btn-danger">Simulate Failed</button>
          <button id="fsSandboxPassBtn" type="button" class="btn btn-sm btn-accent">Simulate Verified Success</button>
        </div>
      </div>
    `);
    const runVerify = async (success) => {
      try {
        const verified = await verifyFn({
          paymentId: payInit.payment.id,
          demoSuccess: success
        });
        closeModal();
        if (success) {
          showToast("Sandbox payment verified! Order confirmed.", "success");
          if (typeof onSuccess === "function") await onSuccess(verified);
        } else {
          showToast("Sandbox payment marked failed.", "error");
          if (typeof onIncompleteOrFailed === "function") await onIncompleteOrFailed(null);
        }
      } catch (err) {
        showToast(err.message, "error");
      }
    };
    document.getElementById("fsSandboxPassBtn")?.addEventListener("click", () => runVerify(true));
    document.getElementById("fsSandboxFailBtn")?.addEventListener("click", () => runVerify(false));
    return;
  }

  throw new Error("Online payment gateway (Razorpay) is not configured on the backend yet.");
}
