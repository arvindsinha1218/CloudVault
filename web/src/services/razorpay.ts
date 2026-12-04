declare global {
  interface Window {
    Razorpay?: new (opts: Record<string, unknown>) => { open: () => void };
  }
}

function loadScript(): Promise<void> {
  if (window.Razorpay) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const s = document.createElement('script');
    s.src = 'https://checkout.razorpay.com/v1/checkout.js';
    s.onload = () => resolve();
    s.onerror = () => reject(new Error('Could not load Razorpay checkout'));
    document.body.appendChild(s);
  });
}

/** Opens Razorpay Checkout. Activation happens only from the verified server-side webhook. */
export async function openRazorpay(keyId: string, orderId: string, amount: number, description: string) {
  await loadScript();
  return new Promise<void>((resolve) => {
    const rz = new window.Razorpay!({
      key: keyId,
      order_id: orderId,
      amount,
      currency: 'INR',
      name: 'CloudVault',
      description,
      handler: () => resolve(),
      modal: { ondismiss: () => resolve() },
      theme: { color: '#0d9488' },
    });
    rz.open();
  });
}
