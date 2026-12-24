import React, { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { ArrowLeft, Flame, ShieldCheck, Radio, Sparkles, Lock, MapPin } from 'lucide-react';
import { api, getApiError } from '../api/client';
import { useAuthStore } from '../store/useAuthStore';
import { useToastStore } from '../store/useToastStore';
import { AddressPickerModal } from '../components/AddressPickerModal';
import { FOOD_IMAGES, handleImgError } from '../utils/media';

const PORTAL_META = {
  CUSTOMER: {
    label: 'Customer Portal',
    badge: 'Food Ordering Account',
    accent: 'bg-brand-600 hover:bg-brand-700 text-white',
    pill: 'bg-brand-50 text-brand-700 border-brand-200',
    allowSignup: true,
    home: '/customer',
  },
  RESTAURANT: {
    label: 'Kitchen Partner Portal',
    badge: 'Restaurant Account Only',
    accent: 'bg-zinc-950 hover:bg-zinc-800 text-amber-400',
    pill: 'bg-amber-50 text-amber-800 border-amber-200',
    allowSignup: true,
    home: '/restaurant',
  },
  RIDER: {
    label: 'Rider Fleet Portal',
    badge: 'Delivery Partner Only',
    accent: 'bg-emerald-700 hover:bg-emerald-800 text-white',
    pill: 'bg-emerald-50 text-emerald-800 border-emerald-200',
    allowSignup: true,
    home: '/rider',
  },
  ADMIN: {
    label: 'Admin Ops Command',
    badge: 'Restricted Admin Account',
    accent: 'bg-sky-600 hover:bg-sky-700 text-white',
    pill: 'bg-sky-50 text-sky-800 border-sky-200',
    allowSignup: false,
    home: '/admin',
  },
};

export function AuthPage() {
  const [params] = useSearchParams();
  const rawRole = (params.get('role') || 'CUSTOMER').toUpperCase();
  const portalRole = PORTAL_META[rawRole] ? rawRole : 'CUSTOMER';
  const meta = PORTAL_META[portalRole];
  const redirectParam = params.get('redirect');

  const [mode, setMode] = useState('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [fullName, setFullName] = useState('');
  const [phone, setPhone] = useState('');
  const [restaurantName, setRestaurantName] = useState('');
  const [locationPickerOpen, setLocationPickerOpen] = useState(false);
  const [restaurantLocation, setRestaurantLocation] = useState({
    label: 'Connaught Place',
    address: 'Connaught Place, New Delhi',
    lat: 28.6315,
    lng: 77.2167,
  });
  const [errorMsg, setErrorMsg] = useState('');
  const [loading, setLoading] = useState(false);

  const setSession = useAuthStore((s) => s.setSession);
  const clearSandbox = useAuthStore((s) => s.clearSandbox);
  const pushToast = useToastStore((s) => s.push);
  const navigate = useNavigate();

  function routeForPortal() {
    if (redirectParam && redirectParam.startsWith(meta.home)) return redirectParam;
    return meta.home;
  }

  async function handleSubmit(e) {
    e.preventDefault();
    setErrorMsg('');
    setLoading(true);
    try {
      let data;
      if (mode === 'login') {
        // Send expectedRole so backend STRICTLY blocks cross-portal login with 403 before issuing JWT!
        ({ data } = await api.post('/api/auth/login', {
          email,
          password,
          expectedRole: portalRole,
        }));
      } else {
        if (!meta.allowSignup) {
          throw new Error('Admin accounts cannot be self-registered.');
        }
        const payload = {
          email,
          password,
          fullName,
          phone: phone.trim() || undefined,
          role: portalRole,
        };
        if (portalRole === 'RESTAURANT') {
          payload.restaurantName = restaurantName || fullName;
          payload.address = restaurantLocation.address;
          payload.lat = Number(restaurantLocation.lat);
          payload.lng = Number(restaurantLocation.lng);
        }
        if (portalRole === 'RIDER') {
          payload.capacity = 2;
        }
        ({ data } = await api.post('/api/auth/register', payload));
      }

      // Defense-in-depth client role guard (even if talking to an older backend binary)
      if (data?.user?.role !== portalRole) {
        const mismatchMsg = `This account is registered as ${data?.user?.role || 'another role'} and cannot sign in to the ${meta.label}.`;
        setErrorMsg(mismatchMsg);
        pushToast(mismatchMsg, 'error');
        return;
      }

      clearSandbox();
      setSession(data);
      pushToast(`Signed in to ${meta.label}`, 'success');
      navigate(routeForPortal());
    } catch (err) {
      const msg = getApiError(err);
      setErrorMsg(msg);
      pushToast(msg, 'error');
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="min-h-screen bg-[#f8f7f4] grid grid-cols-1 lg:grid-cols-12">
      {/* Left Editorial Visual Panel */}
      <div className="hidden lg:flex lg:col-span-5 relative bg-[#0f0e0d] text-white flex-col justify-between p-12 overflow-hidden">
        <img
          src={FOOD_IMAGES.hyderabadiBiryani}
          alt="Signature dish"
          onError={handleImgError}
          className="absolute inset-0 w-full h-full object-cover opacity-40 scale-105"
        />
        <div className="absolute inset-0 bg-gradient-to-t from-[#0f0e0d] via-[#0f0e0d]/70 to-[#0f0e0d]/60" />

        <div className="relative z-10 flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-xl bg-brand-600 text-white flex items-center justify-center shadow-lg">
            <Flame className="w-5 h-5" />
          </div>
          <span className="font-extrabold italic text-xl tracking-tight">
            tomato<span className="text-brand-500 not-italic">.live</span>
          </span>
        </div>

        <div className="relative z-10 space-y-6">
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-white/10 border border-white/15 text-[11px] font-bold uppercase tracking-wider text-amber-300">
            <Lock className="w-3 h-3" /> Strictly Role-Isolated
          </div>
          <h2 className="text-4xl font-extrabold tracking-tight leading-[1.08]">
            Separate credentials for <span className="text-brand-500">every portal.</span>
          </h2>
          <p className="text-sm text-stone-300 leading-relaxed max-w-sm">
            A Customer, Kitchen, Rider, or Admin account can only sign in to its own dedicated portal. Cross-portal logins are blocked by the server before issuing tokens.
          </p>

          <div className="space-y-2.5 pt-2 text-xs text-stone-300">
            <div className="flex items-center gap-2.5">
              <ShieldCheck className="w-4 h-4 text-emerald-400 shrink-0" />
              Server-enforced RBAC + unique email per account
            </div>
            <div className="flex items-center gap-2.5">
              <Radio className="w-4 h-4 text-sky-400 shrink-0" />
              Real-time SSE tracking &amp; Redis GEO fleet
            </div>
            <div className="flex items-center gap-2.5">
              <Sparkles className="w-4 h-4 text-amber-400 shrink-0" />
              Grounded AI support backed by live DB state
            </div>
          </div>
        </div>
      </div>

      {/* Right Portal-Locked Auth Form */}
      <div className="lg:col-span-7 flex flex-col items-center justify-center px-5 py-10">
        <div className="w-full max-w-md animate-scale-in">
          <Link
            to={meta.home}
            className="inline-flex items-center gap-1.5 text-xs font-semibold text-stone-500 hover:text-ink mb-6 transition-colors"
          >
            <ArrowLeft className="w-3.5 h-3.5" /> Back to {meta.label}
          </Link>

          <div className="card-editorial rounded-[2rem] p-8 sm:p-9 space-y-6">
            <div className="space-y-2">
              <span className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-[11px] font-extrabold border ${meta.pill}`}>
                <Lock className="w-3 h-3" /> {meta.badge}
              </span>
              <h1 className="text-2xl font-extrabold tracking-tight text-ink">
                {mode === 'login' ? `${meta.label} Sign In` : `Register ${meta.label}`}
              </h1>
              <p className="text-xs text-stone-500">
                {portalRole === 'ADMIN'
                  ? 'Admin access requires a pre-provisioned administrator account.'
                  : `This form only accepts ${portalRole} accounts. Other role credentials are rejected.`}
              </p>
            </div>

            {meta.allowSignup && (
              <div className="grid grid-cols-2 bg-stone-100 p-1 rounded-2xl">
                {['login', 'register'].map((m) => (
                  <button
                    key={m}
                    type="button"
                    onClick={() => {
                      setMode(m);
                      setErrorMsg('');
                    }}
                    className={`py-2.5 rounded-xl text-xs font-bold transition-all ${
                      mode === m ? 'bg-white text-ink shadow-sm' : 'text-stone-500 hover:text-ink'
                    }`}
                  >
                    {m === 'login' ? 'Sign In' : 'Register'}
                  </button>
                ))}
              </div>
            )}

            {errorMsg && (
              <div className="rounded-xl bg-rose-50 border border-rose-200 px-3.5 py-2.5 text-xs font-semibold text-rose-800">
                {errorMsg}
              </div>
            )}

            <form onSubmit={handleSubmit} className="space-y-4">
              {mode === 'register' && meta.allowSignup && (
                <>
                  <div>
                    <label className="block text-xs font-bold text-stone-700 mb-1">Full Name</label>
                    <input
                      required
                      value={fullName}
                      onChange={(e) => setFullName(e.target.value)}
                      className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500/30"
                      placeholder="Aarav Sharma"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-stone-700 mb-1">Phone (optional)</label>
                    <input
                      value={phone}
                      onChange={(e) => setPhone(e.target.value)}
                      className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm font-mono focus:outline-none focus:ring-2 focus:ring-brand-500/30"
                      placeholder="+91 98XXXXXXXX"
                    />
                  </div>

                  {portalRole === 'RESTAURANT' && (
                    <>
                      <div>
                        <label className="block text-xs font-bold text-stone-700 mb-1">Restaurant Name</label>
                        <input
                          value={restaurantName}
                          onChange={(e) => setRestaurantName(e.target.value)}
                          className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm"
                          placeholder="Spice Route Kitchen"
                        />
                      </div>
                      <div>
                        <label className="block text-xs font-bold text-stone-700 mb-1.5">Restaurant Location</label>
                        <button
                          type="button"
                          onClick={() => setLocationPickerOpen(true)}
                          className="w-full rounded-xl border border-stone-200 hover:border-brand-400 bg-stone-50/70 hover:bg-brand-50/40 px-3.5 py-2.5 text-left flex items-center justify-between gap-2 transition-colors"
                        >
                          <div className="flex items-center gap-2 min-w-0">
                            <MapPin className="w-4 h-4 text-brand-600 shrink-0" />
                            <div className="min-w-0">
                              <div className="text-xs font-extrabold text-ink truncate">{restaurantLocation.label}</div>
                              <div className="text-[11px] text-stone-500 truncate">{restaurantLocation.address}</div>
                            </div>
                          </div>
                          <span className="text-xs font-bold text-brand-600 shrink-0">Change</span>
                        </button>
                      </div>
                    </>
                  )}
                </>
              )}

              <div>
                <label className="block text-xs font-bold text-stone-700 mb-1">Email</label>
                <input
                  type="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500/30"
                  placeholder="you@example.com"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-stone-700 mb-1">Password</label>
                <input
                  type="password"
                  required
                  minLength={8}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500/30"
                  placeholder="Minimum 8 characters"
                />
              </div>

              <button
                type="submit"
                disabled={loading}
                className={`w-full py-3.5 rounded-2xl font-extrabold text-sm transition-all active:scale-95 disabled:opacity-50 shadow-sm ${meta.accent}`}
              >
                {loading
                  ? 'Verifying role…'
                  : mode === 'login'
                    ? `Sign In to ${meta.label}`
                    : `Create ${portalRole} Account`}
              </button>
            </form>
          </div>
        </div>
      </div>

      <AddressPickerModal
        open={locationPickerOpen}
        title="Select Restaurant Location"
        value={restaurantLocation}
        onClose={() => setLocationPickerOpen(false)}
        onSave={(loc) => setRestaurantLocation(loc)}
      />
    </div>
  );
}
