import React from 'react';
import { Link } from 'react-router-dom';
import { Flame, MapPin, ShieldCheck } from 'lucide-react';

export function CustomerFooter({ onPastOrders, onSavedAddresses, onFavourites }) {
  return (
    <footer className="mt-16 border-t border-stone-200 bg-white">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 py-12 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-8 text-sm">
        <div className="space-y-3">
          <div className="flex items-center gap-2">
            <div className="w-8 h-8 rounded-xl bg-brand-600 text-white flex items-center justify-center">
              <Flame className="w-4 h-4" />
            </div>
            <span className="font-extrabold italic text-xl tracking-tight text-ink">
              tomato<span className="text-brand-600 not-italic">.live</span>
            </span>
          </div>
          <p className="text-xs text-stone-500 leading-relaxed max-w-xs">
            Real-time food delivery across Connaught Place, New Delhi — backed by atomic dispatch and honest live GPS tracking.
          </p>
        </div>

        <div className="space-y-2.5">
          <h4 className="text-xs font-extrabold uppercase tracking-wider text-ink">Your Account</h4>
          <ul className="space-y-2 text-xs text-stone-500">
            <li>
              <button onClick={onPastOrders} className="hover:text-brand-600 transition-colors">
                Past Orders &amp; Reorder
              </button>
            </li>
            <li>
              <button onClick={onSavedAddresses} className="hover:text-brand-600 transition-colors">
                Saved Addresses
              </button>
            </li>
            <li>
              <button onClick={onFavourites} className="hover:text-brand-600 transition-colors">
                Favourite Kitchens
              </button>
            </li>
          </ul>
        </div>

        <div className="space-y-2.5">
          <h4 className="text-xs font-extrabold uppercase tracking-wider text-ink">Other Portals</h4>
          <ul className="space-y-2 text-xs text-stone-500">
            <li><Link to="/restaurant" className="hover:text-brand-600 transition-colors">Kitchen Display (KDS)</Link></li>
            <li><Link to="/rider" className="hover:text-brand-600 transition-colors">Rider Fleet App</Link></li>
            <li><Link to="/admin" className="hover:text-brand-600 transition-colors">Ops Command Console</Link></li>
            <li><Link to="/" className="hover:text-brand-600 transition-colors">Portal Hub</Link></li>
          </ul>
        </div>

        <div className="space-y-2.5">
          <h4 className="text-xs font-extrabold uppercase tracking-wider text-ink">Service Area</h4>
          <p className="text-xs text-stone-500 flex items-start gap-1.5">
            <MapPin className="w-3.5 h-3.5 text-brand-600 shrink-0 mt-0.5" />
            Connaught Place, Inner &amp; Outer Circle, New Delhi — 110001
          </p>
          <p className="text-xs text-emerald-700 font-semibold flex items-center gap-1.5 pt-1">
            <ShieldCheck className="w-3.5 h-3.5 shrink-0" />
            HMAC-Verified Payments • Live SSE ETA
          </p>
        </div>
      </div>

      <div className="border-t border-stone-100 py-4 px-4 sm:px-6">
        <div className="max-w-7xl mx-auto flex flex-wrap items-center justify-between gap-2 text-[11px] text-stone-400">
          <span>© {new Date().getFullYear()} Tomato Live. Built for real-time reliability.</span>
          <span>Free delivery on orders above ₹199 • Promo demo codes: TOMATO50, SAVE10</span>
        </div>
      </div>
    </footer>
  );
}
