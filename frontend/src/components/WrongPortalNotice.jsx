import React from 'react';
import { Link } from 'react-router-dom';
import { ShieldAlert, LogOut, ArrowRight } from 'lucide-react';
import { useAuthStore } from '../store/useAuthStore';

const PORTAL_HOME = {
  CUSTOMER: { label: 'Customer App', path: '/customer' },
  RESTAURANT: { label: 'Kitchen KDS', path: '/restaurant' },
  RIDER: { label: 'Rider Cockpit', path: '/rider' },
  ADMIN: { label: 'Admin Ops', path: '/admin' },
};

export function WrongPortalNotice({ requiredRole, portalName, dark = false }) {
  const { user, clearSession } = useAuthStore();
  if (!user || user.role === requiredRole) return null;

  const currentHome = PORTAL_HOME[user.role] || { label: 'Portal Hub', path: '/' };

  return (
    <div
      className={`mb-6 rounded-2xl border p-4 flex flex-wrap items-center justify-between gap-3 ${
        dark
          ? 'bg-amber-500/10 border-amber-500/30 text-amber-100'
          : 'bg-amber-50 border-amber-200 text-amber-950'
      }`}
    >
      <div className="flex items-start gap-3">
        <ShieldAlert className={`w-5 h-5 shrink-0 mt-0.5 ${dark ? 'text-amber-400' : 'text-amber-600'}`} />
        <div className="text-xs leading-relaxed">
          <div className="font-extrabold">Wrong Portal Account</div>
          <p className={dark ? 'text-amber-200/80' : 'text-amber-900/80'}>
            You are currently signed in as <strong className="font-mono">{user.role}</strong> ({user.email}).
            Each portal requires its own separate account — sign out to log into <strong>{portalName}</strong>.
          </p>
        </div>
      </div>

      <div className="flex items-center gap-2 shrink-0">
        <Link
          to={currentHome.path}
          className={`inline-flex items-center gap-1 px-3 py-1.5 rounded-xl text-xs font-bold border transition-colors ${
            dark
              ? 'border-white/15 bg-white/10 hover:bg-white/20 text-white'
              : 'border-amber-300 bg-white hover:bg-amber-100 text-amber-950'
          }`}
        >
          Go to {currentHome.label} <ArrowRight className="w-3 h-3" />
        </Link>
        <button
          type="button"
          onClick={() => clearSession()}
          className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl text-xs font-extrabold bg-brand-600 hover:bg-brand-700 text-white transition-colors"
        >
          <LogOut className="w-3 h-3" /> Sign Out
        </button>
      </div>
    </div>
  );
}
