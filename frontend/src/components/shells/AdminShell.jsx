import React from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Shield, LogOut, ArrowLeft, Activity } from 'lucide-react';
import { useAuthStore } from '../../store/useAuthStore';

export function AdminShell({ children }) {
  const { user, clearSession } = useAuthStore();
  const navigate = useNavigate();

  return (
    <div className="min-h-screen flex flex-col bg-[#080b12] text-slate-100 ops-grid">
      <header className="sticky top-0 z-40 glass-dark border-b border-white/[0.08]">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
          <Link to="/admin" className="flex items-center gap-3 group">
            <div className="w-9 h-9 rounded-2xl bg-gradient-to-br from-sky-500 to-indigo-600 text-white flex items-center justify-center shadow-sm group-hover:scale-105 transition-transform">
              <Shield className="w-4 h-4 stroke-[2.3]" />
            </div>
            <div className="leading-tight">
              <div className="font-extrabold text-sm tracking-tight text-white">
                Tomato <span className="text-sky-400">Ops Command</span>
              </div>
              <div className="text-[10px] font-medium text-slate-400 uppercase tracking-wider">
                Internal Reliability Console
              </div>
            </div>
          </Link>

          <div className="flex items-center gap-3">
            <div className="hidden sm:inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-sky-500/10 border border-sky-500/30 text-[11px] font-semibold text-sky-300">
              <Activity className="w-3.5 h-3.5" />
              Live Telemetry
            </div>

            {user?.role === 'ADMIN' && (
              <button
                onClick={() => {
                  clearSession();
                  navigate('/admin');
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-semibold text-slate-300 hover:text-white hover:bg-slate-800 transition-colors"
              >
                <LogOut className="w-4 h-4" />
                <span className="hidden sm:inline">Sign out</span>
              </button>
            )}

            <Link
              to="/"
              title="Back to Portals"
              className="p-2 rounded-xl text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
            >
              <ArrowLeft className="w-4 h-4" />
            </Link>
          </div>
        </div>
      </header>

      <main className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 py-6 sm:py-8">
        {children}
      </main>
    </div>
  );
}
