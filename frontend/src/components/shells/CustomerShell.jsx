import React from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { LogOut, MapPin, ShoppingBag, ArrowLeft, ChevronDown, Heart, History, User } from 'lucide-react';
import { useAuthStore } from '../../store/useAuthStore';

export function CustomerShell({
  children,
  cartCount = 0,
  onCartClick,
  locationLabel,
  onLocationClick,
  favCount = 0,
  onShowFavourites,
  onShowOrders,
}) {
  const { user, clearSession } = useAuthStore();
  const navigate = useNavigate();

  return (
    <div className="min-h-screen flex flex-col bg-[#faf9f7]">
      <header className="sticky top-0 z-40 glass border-b border-stone-200/70">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-3">
          {/* Left: Back to Hub (logically near logo) + Brand + Location Selector */}
          <div className="flex items-center gap-2.5 sm:gap-3.5 min-w-0">
            <Link
              to="/"
              title="Back to All Portals"
              className="p-2 -ml-1 rounded-xl text-stone-500 hover:text-ink hover:bg-stone-100 transition-colors shrink-0"
            >
              <ArrowLeft className="w-4 h-4" />
            </Link>

            <Link to="/customer" className="flex items-center gap-2 group shrink-0">
              <div className="w-9 h-9 rounded-xl bg-brand-600 text-white flex items-center justify-center shadow-sm group-hover:scale-105 transition-transform">
                <span className="font-extrabold italic text-lg leading-none">T</span>
              </div>
              <span className="font-extrabold italic text-xl tracking-tight text-ink">
                tomato<span className="text-brand-600 not-italic">.</span>
              </span>
            </Link>

            {onLocationClick ? (
              <button
                type="button"
                onClick={onLocationClick}
                className="flex items-center gap-1.5 text-xs text-stone-600 bg-white hover:bg-brand-50/70 px-3 py-1.5 rounded-full border border-stone-200/90 hover:border-brand-200 shadow-sm transition-all min-w-0"
              >
                <MapPin className="w-3.5 h-3.5 text-brand-600 shrink-0" />
                <span className="font-bold text-ink truncate max-w-[120px] sm:max-w-[190px]">
                  {locationLabel || 'Connaught Place'}
                </span>
                <ChevronDown className="w-3.5 h-3.5 text-stone-400 shrink-0" />
              </button>
            ) : (
              <div className="hidden md:flex items-center gap-1.5 text-xs text-stone-600 bg-stone-100/90 px-3 py-1.5 rounded-full border border-stone-200/60">
                <MapPin className="w-3.5 h-3.5 text-brand-600 shrink-0" />
                <span className="font-semibold text-ink">Connaught Place</span>
                <span className="text-stone-400">• New Delhi</span>
              </div>
            )}
          </div>

          {/* Right: Clean quick actions + Cart (N) + Auth */}
          <div className="flex items-center gap-2">
            {onShowFavourites && (
              <button
                type="button"
                onClick={onShowFavourites}
                title="Favourites"
                className="hidden md:inline-flex items-center gap-1.5 px-3 py-2 rounded-xl text-xs font-semibold text-stone-600 hover:text-brand-600 hover:bg-brand-50 transition-colors"
              >
                <Heart className={`w-4 h-4 ${favCount > 0 ? 'fill-brand-600 text-brand-600' : ''}`} />
                <span>Saved</span>
                {favCount > 0 && <span className="font-mono text-[11px] font-bold">({favCount})</span>}
              </button>
            )}

            {onShowOrders && user?.role === 'CUSTOMER' && (
              <button
                type="button"
                onClick={onShowOrders}
                title="Past Orders"
                className="hidden lg:inline-flex items-center gap-1.5 px-3 py-2 rounded-xl text-xs font-semibold text-stone-600 hover:text-ink hover:bg-stone-100 transition-colors"
              >
                <History className="w-4 h-4" />
                <span>Orders</span>
              </button>
            )}

            {onCartClick && (
              <button
                onClick={onCartClick}
                className="relative inline-flex items-center gap-2 px-3.5 py-2 rounded-xl bg-brand-50 hover:bg-brand-100 text-brand-700 text-xs font-extrabold border border-brand-200/80 transition-all active:scale-95"
              >
                <ShoppingBag className="w-4 h-4" />
                <span>
                  Cart{cartCount > 0 ? ` (${cartCount})` : ''}
                </span>
              </button>
            )}

            {user?.role === 'CUSTOMER' ? (
              <>
                <Link
                  to="/customer/profile"
                  title="My Profile"
                  className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl text-xs font-bold text-stone-700 hover:text-brand-600 hover:bg-brand-50 transition-colors"
                >
                  <User className="w-4 h-4" />
                  <span className="hidden sm:inline">Profile</span>
                </Link>
                <button
                  onClick={() => {
                    clearSession();
                    navigate('/customer');
                  }}
                  title="Sign out"
                  className="inline-flex items-center gap-1.5 px-2.5 py-2 rounded-xl text-xs font-semibold text-stone-500 hover:text-brand-600 hover:bg-brand-50 transition-colors"
                >
                  <LogOut className="w-4 h-4" />
                </button>
              </>
            ) : (
              <Link
                to="/auth?role=CUSTOMER&redirect=/customer"
                className="px-4 py-2 rounded-xl bg-ink hover:bg-zinc-800 text-white text-xs font-bold transition-all active:scale-95"
              >
                Sign in
              </Link>
            )}
          </div>
        </div>
      </header>

      <main className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 py-6 sm:py-8">
        {children}
      </main>
    </div>
  );
}
