import React from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { UtensilsCrossed, LogOut, ArrowLeft, User } from 'lucide-react';
import { useAuthStore } from '../../store/useAuthStore';

export function KitchenShell({ children }) {
  const { user, clearSession } = useAuthStore();
  const navigate = useNavigate();

  return (
    <div className="min-h-screen flex flex-col bg-[#f8f6f2]">
      <header className="sticky top-0 z-40 bg-zinc-950 text-white border-b border-zinc-800">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
          <Link to="/restaurant" className="flex items-center gap-3 group">
            <div className="w-9 h-9 rounded-2xl bg-gradient-to-br from-amber-400 to-orange-600 text-zinc-950 flex items-center justify-center shadow-sm group-hover:rotate-3 transition-transform">
              <UtensilsCrossed className="w-4 h-4 stroke-[2.4]" />
            </div>
            <div className="leading-tight">
              <div className="font-extrabold text-sm tracking-tight">
                Tomato <span className="text-amber-400">Partner</span>
              </div>
              <div className="text-[10px] font-medium text-zinc-400 uppercase tracking-wider">
                Kitchen Display System
              </div>
            </div>
          </Link>

          <div className="flex items-center gap-3">
            <div className="hidden sm:inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-emerald-500/15 border border-emerald-500/30 text-[11px] font-semibold text-emerald-300">
              <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" />
              Accepting Orders
            </div>

            {user?.role === 'RESTAURANT' && (
              <>
                <Link
                  to="/restaurant/profile"
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-bold text-zinc-200 hover:text-white hover:bg-zinc-800 transition-colors"
                >
                  <User className="w-4 h-4" />
                  <span className="hidden sm:inline">Kitchen Profile</span>
                </Link>
                <button
                  onClick={() => {
                    clearSession();
                    navigate('/restaurant');
                  }}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-xl text-xs font-semibold text-zinc-300 hover:text-white hover:bg-zinc-800 transition-colors"
                >
                  <LogOut className="w-4 h-4" />
                </button>
              </>
            )}

            <Link
              to="/"
              title="Back to Portals"
              className="p-2 rounded-xl text-zinc-400 hover:text-white hover:bg-zinc-800 transition-colors"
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
