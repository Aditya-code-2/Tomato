import axios from 'axios';
import { useAuthStore } from '../store/useAuthStore';

const rawApiBaseUrl = (import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/$/, '');
export const API_BASE_URL =
  rawApiBaseUrl && !/^https?:\/\//i.test(rawApiBaseUrl)
    ? `https://${rawApiBaseUrl}`
    : rawApiBaseUrl;

/**
 * Controls dev/eval demo shortcuts ("Start Instant Demo", "Launch Demo Kitchen", etc.).
 * Set VITE_DEMO_MODE=false in production builds when EVAL_HOOKS_ENABLED=false on backend.
 */
export const DEMO_MODE_ENABLED = import.meta.env.VITE_DEMO_MODE !== 'false';

export function apiUrl(path) {
  return `${API_BASE_URL}${path}`;
}

export const api = axios.create({
  baseURL: API_BASE_URL,
  timeout: 15000,
  headers: {
    'Content-Type': 'application/json',
  },
});

api.interceptors.request.use((config) => {
  if (!config.headers.Authorization) {
    const token = useAuthStore.getState().accessToken;
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
  }
  return config;
});

// Deduplicate concurrent refresh calls so rotating refresh tokens NEVER trigger false reuse-revocation!
let refreshInFlight = null;

async function refreshAccessToken() {
  if (!refreshInFlight) {
    const { refreshToken, setSession, clearSession } = useAuthStore.getState();
    if (!refreshToken) {
      throw new Error('No refresh token available');
    }
    refreshInFlight = axios
      .post(apiUrl('/api/auth/refresh'), { refreshToken }, { timeout: 10000 })
      .then(({ data }) => {
        setSession(data);
        return data.accessToken;
      })
      .catch((err) => {
        clearSession();
        throw err;
      })
      .finally(() => {
        refreshInFlight = null;
      });
  }
  return refreshInFlight;
}

api.interceptors.response.use(
  (res) => res,
  async (error) => {
    const original = error.config;
    const status = error.response?.status;
    if (status === 401 && !original?._retry && !original?.url?.includes('/api/auth/')) {
      const { refreshToken } = useAuthStore.getState();
      if (refreshToken) {
        original._retry = true;
        try {
          const newAccessToken = await refreshAccessToken();
          original.headers.Authorization = `Bearer ${newAccessToken}`;
          return api(original);
        } catch {
          return Promise.reject(error);
        }
      }
    }
    return Promise.reject(error);
  }
);

export function getApiError(err, fallback = 'Something went wrong. Please try again.') {
  if (err?.code === 'ECONNABORTED') {
    return 'Request timed out. Please check your internet connection and retry.';
  }
  if (!err?.response) {
    return 'Cannot reach the server. Please verify the backend is running.';
  }
  return err?.response?.data?.message || err?.message || fallback;
}

export function formatCurrency(amount, currency = 'INR') {
  const num = Number(amount ?? 0);
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency,
    maximumFractionDigits: num % 1 === 0 ? 0 : 2,
  }).format(num);
}

export function formatEta(seconds, status) {
  if (status === 'DELIVERED') return 'Delivered';
  if (status === 'CANCELLED') return 'Cancelled';
  if (status === 'AWAITING_RIDER') return 'Awaiting rider';
  if (status === 'UNAVAILABLE_NO_FRESH_GPS') return 'GPS unavailable';
  if (seconds == null) return 'Calculating...';
  const mins = Math.max(1, Math.round(seconds / 60));
  return `${mins} min`;
}

export function shortId(id) {
  if (!id) return '—';
  return id.length > 8 ? id.slice(0, 6).toUpperCase() : id.toUpperCase();
}

const ORDER_CODE_ALPHABET = '23456789ABCDEFGHJKLMNPQRSTUVWXYZ';

/**
 * Generates the exact same short unique order code (e.g. "TMT-8K4P2M")
 * as backend OrderCodeUtil.toShortCode(orderId) — consistent across all 4 portals.
 */
export function formatOrderCode(orderId) {
  if (!orderId) return '—';
  const str = String(orderId).trim();
  if (/^TMT-[A-Z0-9]{6}$/.test(str)) return str;
  const bytes = new TextEncoder().encode(str);
  let hash = 0x811c9dc5;
  for (let i = 0; i < bytes.length; i++) {
    hash ^= bytes[i];
    hash = Math.imul(hash, 0x01000193) >>> 0;
  }
  const chars = new Array(6);
  let val = hash >>> 0;
  for (let i = 5; i >= 0; i--) {
    chars[i] = ORDER_CODE_ALPHABET[val & 31];
    val >>>= 5;
  }
  return `TMT-${chars.join('')}`;
}

export function generateIdempotencyKey(prefix = 'ord') {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}
