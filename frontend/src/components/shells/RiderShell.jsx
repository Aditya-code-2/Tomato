import React from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Bike, LogOut, ArrowLeft, User } from 'lucide-react';
import { useAuthStore } from '../../store/useAuthStore';

export function RiderShell({ children }) {
  const { user, clearSession } = useAuthStore();
  const navigate = useNavigate();

  return (
    <div className="min-h-screen flex flex-col bg-[#f2f7f4]">
      <header className="sticky top-0 z-40 bg-emerald-950 text-white border-b border-emerald-900">
        <div className="max-w-5xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
          <Link to="/rider" className="flex items-center gap-3 group">
            <div className="w-9 h-9 rounded-2xl bg-gradient-to-br from-emerald-400 to-teal-500 text-emerald-950 flex items-center justify-center shadow-sm group-hover:translate-x-0.5 transition-transform">
              <Bike className="w-5 h-5 stroke-[2.3]" />
            </div>
            <div className="leading-tight">
              <div className="font-extrabold text-sm tracking-tight">
                Tomato <span className="text-emerald-400">Fleet</span>
              </div>
              <div className="text-[10px] font-medium text-emerald-300/70 uppercase tracking-wider">
                Delivery Partner App
              </div>
            </div>
          </Link>

          <div className="flex items-center gap-2.5">
            {user?.role === 'RIDER' && (
              <>
                <Link
                  to="/rider/profile"
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-bold text-emerald-100 hover:text-white hover:bg-emerald-900 transition-colors"
                >
                  <User className="w-4 h-4" />
                  <span className="hidden sm:inline">Profile</span>
                </Link>
                <button
                  onClick={() => {
                    clearSession();
                    navigate('/rider');
                  }}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-xl text-xs font-semibold text-emerald-200 hover:text-white hover:bg-emerald-900 transition-colors"
                >
                  <LogOut className="w-4 h-4" />
                </button>
              </>
            )}

            <Link
              to="/"
              title="Back to Portals"
              className="p-2 rounded-xl text-emerald-300/70 hover:text-white hover:bg-emerald-900 transition-colors"
            >
              <ArrowLeft className="w-4 h-4" />
            </Link>
          </div>
        </div>
      </header>

      <main className="flex-1 max-w-5xl w-full mx-auto px-4 sm:px-6 py-6 sm:py-8">
        {children}
      </main>
    </div>
  );
}
