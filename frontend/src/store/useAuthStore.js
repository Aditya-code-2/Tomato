import { create } from 'zustand';
import { persist, createJSONStorage } from 'zustand/middleware';

const SANDBOX_KEY = 'tomato-live-sandbox';

function readSandbox() {
  try {
    const raw = localStorage.getItem(SANDBOX_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

function writeSandbox(value) {
  try {
    if (value) {
      localStorage.setItem(SANDBOX_KEY, JSON.stringify(value));
    } else {
      localStorage.removeItem(SANDBOX_KEY);
    }
  } catch {}
}

/**
 * Auth session is stored in sessionStorage (per browser tab!) so you can keep
 * Tab 1 = Customer, Tab 2 = Kitchen, Tab 3 = Rider, and Tab 4 = Admin
 * signed in simultaneously without overwriting each other's JWT.
 *
 * The optional dev sandbox actor bundle stays shared in localStorage.
 */
export const useAuthStore = create(
  persist(
    (set, get) => ({
      accessToken: null,
      refreshToken: null,
      user: null, // { userId, actorId, email, role }
      sandbox: readSandbox(),

      setSession: (authResponse) =>
        set({
          accessToken: authResponse.accessToken,
          refreshToken: authResponse.refreshToken || null,
          user: authResponse.user,
        }),

      clearSession: () =>
        set({
          accessToken: null,
          refreshToken: null,
          user: null,
        }),

      setSandbox: (sandbox) => {
        writeSandbox(sandbox);
        set({ sandbox });
      },

      updateSandboxOrderId: (lastOrderId) => {
        const current = get().sandbox || readSandbox();
        if (current) {
          const next = { ...current, lastOrderId };
          writeSandbox(next);
          set({ sandbox: next });
        }
      },

      clearSandbox: () => {
        writeSandbox(null);
        set({ sandbox: null });
      },
    }),
    {
      name: 'tomato-live-tab-session',
      storage: createJSONStorage(() => sessionStorage),
      partialize: (state) => ({
        accessToken: state.accessToken,
        refreshToken: state.refreshToken,
        user: state.user,
      }),
    }
  )
);
