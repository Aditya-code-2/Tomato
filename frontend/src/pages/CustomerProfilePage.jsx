import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  User,
  Mail,
  Phone,
  MapPin,
  ShoppingBag,
  Heart,
  ShieldCheck,
  LogOut,
  Save,
  ArrowLeft,
  CheckCircle2,
  Trash2,
  RotateCcw,
} from 'lucide-react';
import { api, getApiError, formatCurrency, shortId } from '../api/client';
import { useAuthStore } from '../store/useAuthStore';
import { useCartStore } from '../store/useCartStore';
import { useToastStore } from '../store/useToastStore';
import { CustomerShell } from '../components/shells/CustomerShell';
import { AddressPickerModal } from '../components/AddressPickerModal';
import { StatusBadge } from '../components/StatusBadge';
import { getRestaurantMeta, handleImgError } from '../utils/media';

export function CustomerProfilePage() {
  const { user, clearSession } = useAuthStore();
  const {
    deliveryLocation,
    savedAddresses,
    favouriteIds,
    setDeliveryLocation,
    saveAddress,
    toggleFavourite,
  } = useCartStore();
  const pushToast = useToastStore((s) => s.push);
  const navigate = useNavigate();

  const [tab, setTab] = useState('details'); // details | orders | addresses | favourites | security
  const [profile, setProfile] = useState(null);
  const [orders, setOrders] = useState([]);
  const [restaurants, setRestaurants] = useState([]);
  const [saving, setSaving] = useState(false);
  const [addressModalOpen, setAddressModalOpen] = useState(false);
  const [form, setForm] = useState({
    full_name: '',
    phone: '',
    default_address: '',
    default_lat: deliveryLocation.lat,
    default_lng: deliveryLocation.lng,
  });

  useEffect(() => {
    if (user?.role !== 'CUSTOMER') return;
    loadData();
  }, [user?.actorId]);

  async function loadData() {
    try {
      const [ordRes, restRes] = await Promise.all([
        api.get('/api/orders?size=30').catch(() => ({ data: { content: [] } })),
        api.get('/api/restaurants?size=50').catch(() => ({ data: { content: [] } })),
      ]);
      const ordList = ordRes.data?.content || [];
      setOrders(ordList);
      setRestaurants(restRes.data?.content || []);

      // Try rich /api/profile endpoint; fallback gracefully to /api/auth/me + order totals
      try {
        const { data } = await api.get('/api/profile');
        setProfile(data);
        setForm({
          full_name: data.full_name || '',
          phone: data.phone || '',
          default_address: data.default_address || deliveryLocation.address,
          default_lat: data.default_lat ?? deliveryLocation.lat,
          default_lng: data.default_lng ?? deliveryLocation.lng,
        });
      } catch {
        const { data: me } = await api.get('/api/auth/me');
        const delivered = ordList.filter((o) => o.status === 'DELIVERED');
        const spent = delivered.reduce((s, o) => s + Number(o.total_amount || 0), 0);
        setProfile({
          ...me,
          full_name: me.email?.split('@')[0] || 'Customer',
          stats: {
            total_orders: ordList.length,
            delivered_orders: delivered.length,
            cancelled_orders: ordList.filter((o) => o.status === 'CANCELLED').length,
            total_spent: spent,
          },
          _fallback: true,
        });
        setForm({
          full_name: me.email?.split('@')[0] || 'Customer',
          phone: '',
          default_address: deliveryLocation.address,
          default_lat: deliveryLocation.lat,
          default_lng: deliveryLocation.lng,
        });
      }
    } catch (err) {
      pushToast(getApiError(err), 'error');
    }
  }

  async function saveProfile(e) {
    e.preventDefault();
    setSaving(true);
    try {
      const { data } = await api.patch('/api/profile', {
        full_name: form.full_name,
        phone: form.phone,
        default_address: form.default_address,
        default_lat: Number(form.default_lat),
        default_lng: Number(form.default_lng),
      });
      setProfile(data);
      saveAddress({
        label: 'Default Home',
        address: form.default_address,
        lat: Number(form.default_lat),
        lng: Number(form.default_lng),
      });
      pushToast('Profile updated successfully!', 'success');
    } catch (err) {
      if (err?.response?.status === 404 || err?.response?.status === 405) {
        saveAddress({
          label: 'Default Home',
          address: form.default_address,
          lat: Number(form.default_lat),
          lng: Number(form.default_lng),
        });
        pushToast('Address saved locally. Restart backend JAR to persist full profile.', 'info');
      } else {
        pushToast(getApiError(err), 'error');
      }
    } finally {
      setSaving(false);
    }
  }

  if (user?.role !== 'CUSTOMER') {
    return (
      <CustomerShell>
        <div className="max-w-md mx-auto my-12 card-editorial rounded-[2rem] p-10 text-center space-y-4">
          <div className="w-14 h-14 rounded-2xl bg-brand-50 text-brand-600 flex items-center justify-center mx-auto">
            <User className="w-7 h-7" />
          </div>
          <h1 className="text-2xl font-extrabold text-ink">Customer Profile</h1>
          <p className="text-sm text-stone-500">
            Sign in with your customer account to manage personal details, saved addresses, favourites, and orders.
          </p>
          <Link
            to="/auth?role=CUSTOMER&redirect=/customer/profile"
            className="inline-block px-6 py-3 rounded-2xl bg-brand-600 hover:bg-brand-700 text-white text-xs font-extrabold"
          >
            Sign in to View Profile
          </Link>
        </div>
      </CustomerShell>
    );
  }

  const displayName = profile?.full_name || form.full_name || user.email?.split('@')[0] || 'Customer';
  const initials = displayName.slice(0, 2).toUpperCase();
  const favRestaurants = restaurants.filter((r) => favouriteIds.includes(r.id));
  const stats = profile?.stats || {};

  return (
    <CustomerShell locationLabel={deliveryLocation.label} onLocationClick={() => setAddressModalOpen(true)}>
      <div className="space-y-6 animate-fade-up">
        <Link to="/customer" className="inline-flex items-center gap-1.5 text-xs font-bold text-stone-500 hover:text-ink">
          <ArrowLeft className="w-3.5 h-3.5" /> Back to Food Delivery
        </Link>

        {/* Profile Hero */}
        <div className="rounded-[2rem] bg-gradient-to-r from-[#141416] via-[#1c1917] to-[#3f1518] text-white p-6 sm:p-8 shadow-float flex flex-wrap items-center justify-between gap-6">
          <div className="flex items-center gap-5">
            <div className="w-16 h-16 sm:w-20 sm:h-20 rounded-3xl bg-brand-600 text-white text-2xl font-extrabold flex items-center justify-center shadow-lg shrink-0">
              {initials}
            </div>
            <div>
              <div className="inline-flex items-center gap-1.5 text-[10px] font-extrabold uppercase tracking-[0.18em] text-amber-300">
                <ShieldCheck className="w-3.5 h-3.5" /> Verified Customer
              </div>
              <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight mt-0.5">{displayName}</h1>
              <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-stone-300 mt-1.5">
                <span className="inline-flex items-center gap-1"><Mail className="w-3.5 h-3.5" /> {profile?.email || user.email}</span>
                {profile?.phone && <span className="inline-flex items-center gap-1"><Phone className="w-3.5 h-3.5" /> {profile.phone}</span>}
              </div>
            </div>
          </div>

          <button
            onClick={() => {
              clearSession();
              navigate('/customer');
            }}
            className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-white/10 hover:bg-white/20 border border-white/15 text-xs font-bold transition-colors"
          >
            <LogOut className="w-4 h-4" /> Sign Out
          </button>
        </div>

        {/* Real Stats Strip */}
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
          {[
            { label: 'Total Orders', value: stats.total_orders ?? orders.length, color: 'text-ink' },
            { label: 'Delivered', value: stats.delivered_orders ?? 0, color: 'text-emerald-700' },
            { label: 'Total Spent', value: formatCurrency(stats.total_spent ?? 0), color: 'text-brand-600' },
            { label: 'Saved Kitchens', value: favouriteIds.length, color: 'text-ink' },
          ].map((k) => (
            <div key={k.label} className="card-editorial rounded-2xl p-5">
              <div className="text-[11px] font-bold uppercase tracking-wider text-stone-500">{k.label}</div>
              <div className={`text-2xl sm:text-3xl font-extrabold font-mono tabular mt-1 ${k.color}`}>{k.value}</div>
            </div>
          ))}
        </div>

        {/* Tabs */}
        <div className="flex gap-2 overflow-x-auto no-scrollbar border-b border-stone-200 pb-3">
          {[
            { id: 'details', label: 'Personal Details', icon: User },
            { id: 'orders', label: 'Past Orders', icon: ShoppingBag },
            { id: 'addresses', label: 'Saved Addresses', icon: MapPin },
            { id: 'favourites', label: 'Favourites', icon: Heart },
            { id: 'security', label: 'Security', icon: ShieldCheck },
          ].map((t) => {
            const Icon = t.icon;
            return (
              <button
                key={t.id}
                onClick={() => setTab(t.id)}
                className={`inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-bold whitespace-nowrap transition-all ${
                  tab === t.id ? 'bg-brand-600 text-white shadow-sm' : 'bg-white border border-stone-200 text-stone-600 hover:border-stone-300'
                }`}
              >
                <Icon className="w-3.5 h-3.5" /> {t.label}
              </button>
            );
          })}
        </div>

        {/* Tab Content */}
        {tab === 'details' && (
          <form onSubmit={saveProfile} className="card-editorial rounded-3xl p-6 space-y-5 max-w-2xl">
            <h2 className="text-lg font-extrabold text-ink">Personal Information</h2>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <label className="block text-xs font-bold text-stone-600 mb-1.5">Full Name</label>
                <input
                  required
                  value={form.full_name}
                  onChange={(e) => setForm({ ...form, full_name: e.target.value })}
                  className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500/30"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-stone-600 mb-1.5">Phone Number</label>
                <input
                  value={form.phone}
                  onChange={(e) => setForm({ ...form, phone: e.target.value })}
                  placeholder="+91 98XXXXXXXX"
                  className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm font-mono focus:outline-none focus:ring-2 focus:ring-brand-500/30"
                />
              </div>
            </div>
            <div>
              <div className="flex items-center justify-between mb-1.5">
                <label className="text-xs font-bold text-stone-600">Default Delivery Address</label>
                <button
                  type="button"
                  onClick={() => setAddressModalOpen(true)}
                  className="text-xs font-bold text-brand-600 hover:underline"
                >
                  Pick on Map
                </button>
              </div>
              <input
                value={form.default_address}
                onChange={(e) => setForm({ ...form, default_address: e.target.value })}
                className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500/30"
              />
            </div>
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center gap-2 px-6 py-3 rounded-2xl bg-brand-600 hover:bg-brand-700 text-white text-xs font-extrabold transition-all active:scale-95 disabled:opacity-50"
            >
              <Save className="w-4 h-4" /> {saving ? 'Saving…' : 'Save Changes'}
            </button>
          </form>
        )}

        {tab === 'orders' && (
          <div className="card-editorial rounded-3xl p-6 space-y-3">
            <h2 className="text-lg font-extrabold text-ink">Order History</h2>
            {orders.length === 0 ? (
              <p className="text-sm text-stone-500">No orders placed yet.</p>
            ) : (
              <div className="divide-y divide-stone-100">
                {orders.map((o) => (
                  <div key={o.id} className="py-4 flex flex-wrap items-center justify-between gap-3">
                    <div className="flex items-center gap-3">
                      <img src={getRestaurantMeta({ name: o.restaurant_name }).image} alt="" onError={handleImgError} className="w-12 h-12 rounded-xl object-cover" />
                      <div>
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className="text-sm font-extrabold text-ink">{o.restaurant_name}</span>
                          <StatusBadge value={o.status} />
                        </div>
                        <div className="text-[11px] font-mono text-stone-400">#{shortId(o.id)} • {o.items?.length || 0} item(s)</div>
                      </div>
                    </div>
                    <div className="flex items-center gap-3">
                      <span className="font-mono font-bold text-sm tabular text-ink">{formatCurrency(o.total_amount)}</span>
                      <Link to="/customer" className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-brand-50 text-brand-700 border border-brand-200 text-xs font-bold">
                        <RotateCcw className="w-3 h-3" /> Order Again
                      </Link>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        {tab === 'addresses' && (
          <div className="card-editorial rounded-3xl p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-extrabold text-ink">Saved Delivery Addresses</h2>
              <button
                onClick={() => setAddressModalOpen(true)}
                className="px-4 py-2 rounded-xl bg-brand-600 text-white text-xs font-bold"
              >
                + Add New Pin
              </button>
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              {savedAddresses.map((addr) => {
                const active = deliveryLocation.id === addr.id;
                return (
                  <div
                    key={addr.id}
                    className={`rounded-2xl border p-4 space-y-2 ${active ? 'border-brand-500 bg-brand-50/40' : 'border-stone-200 bg-white'}`}
                  >
                    <div className="flex items-center justify-between">
                      <span className="text-sm font-extrabold text-ink flex items-center gap-1.5">
                        <MapPin className="w-4 h-4 text-brand-600" /> {addr.label}
                      </span>
                      {active && <CheckCircle2 className="w-4 h-4 text-brand-600" />}
                    </div>
                    <p className="text-xs text-stone-500">{addr.address}</p>
                    <div className="text-[11px] font-mono text-stone-400">
                      {Number(addr.lat).toFixed(4)}, {Number(addr.lng).toFixed(4)}
                    </div>
                    {!active && (
                      <button
                        onClick={() => {
                          setDeliveryLocation(addr);
                          pushToast(`Set active address to ${addr.label}`, 'success');
                        }}
                        className="text-xs font-bold text-brand-600 hover:underline"
                      >
                        Set as Active
                      </button>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        )}

        {tab === 'favourites' && (
          <div className="card-editorial rounded-3xl p-6 space-y-4">
            <h2 className="text-lg font-extrabold text-ink">Favourite Kitchens</h2>
            {favRestaurants.length === 0 ? (
              <p className="text-sm text-stone-500">Tap the heart icon on any restaurant to save it here.</p>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
                {favRestaurants.map((r, i) => {
                  const meta = getRestaurantMeta(r, i);
                  return (
                    <div key={r.id} className="rounded-2xl border border-stone-200 overflow-hidden bg-white">
                      <img src={meta.image} alt={r.name} onError={handleImgError} className="w-full h-32 object-cover" />
                      <div className="p-4 flex items-center justify-between gap-2">
                        <div className="min-w-0">
                          <div className="text-sm font-extrabold text-ink truncate">{r.name}</div>
                          <div className="text-xs text-stone-500 truncate">{meta.cuisines}</div>
                        </div>
                        <button onClick={() => toggleFavourite(r.id)} className="p-2 rounded-xl hover:bg-rose-50 text-rose-600" title="Remove">
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        )}

        {tab === 'security' && (
          <div className="card-editorial rounded-3xl p-6 space-y-4 max-w-xl">
            <h2 className="text-lg font-extrabold text-ink">Account &amp; Security</h2>
            <div className="space-y-3 text-xs">
              <div className="flex justify-between py-2 border-b border-stone-100">
                <span className="text-stone-500 font-semibold">User ID</span>
                <span className="font-mono text-ink">{shortId(user.userId)}</span>
              </div>
              <div className="flex justify-between py-2 border-b border-stone-100">
                <span className="text-stone-500 font-semibold">Role</span>
                <span className="font-mono font-bold text-brand-600">{user.role}</span>
              </div>
              <div className="flex justify-between py-2 border-b border-stone-100">
                <span className="text-stone-500 font-semibold">Session Protection</span>
                <span className="text-emerald-700 font-bold">JWT + Rotating Refresh Token</span>
              </div>
              <div className="flex justify-between py-2">
                <span className="text-stone-500 font-semibold">Account Status</span>
                <span className="text-emerald-700 font-bold">{profile?.status || 'ACTIVE'}</span>
              </div>
            </div>
          </div>
        )}
      </div>

      <AddressPickerModal
        open={addressModalOpen}
        value={deliveryLocation}
        onClose={() => setAddressModalOpen(false)}
        onSave={(loc) => {
          saveAddress(loc);
          setForm((prev) => ({
            ...prev,
            default_address: loc.address,
            default_lat: loc.lat,
            default_lng: loc.lng,
          }));
          pushToast(`Pinned address: ${loc.label}`, 'success');
        }}
      />
    </CustomerShell>
  );
}
