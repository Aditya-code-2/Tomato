import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  ChefHat,
  ArrowLeft,
  Mail,
  Phone,
  Save,
  LogOut,
  MapPin,
  UtensilsCrossed,
  Clock,
  Power,
} from 'lucide-react';
import { api, getApiError, formatCurrency } from '../api/client';
import { useAuthStore } from '../store/useAuthStore';
import { useToastStore } from '../store/useToastStore';
import { KitchenShell } from '../components/shells/KitchenShell';
import { LiveMap } from '../components/LiveMap';
import { FOOD_IMAGES, handleImgError } from '../utils/media';

export function KitchenProfilePage() {
  const { user, clearSession } = useAuthStore();
  const pushToast = useToastStore((s) => s.push);
  const navigate = useNavigate();

  const [profile, setProfile] = useState(null);
  const [menu, setMenu] = useState([]);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState({
    name: '',
    phone: '',
    address: '',
    avg_prep_minutes: 20,
    is_open: true,
  });

  useEffect(() => {
    if (user?.role !== 'RESTAURANT') return;
    loadData();
  }, [user?.actorId]);

  async function loadData() {
    try {
      const [menuRes, ordRes] = await Promise.all([
        api.get(`/api/restaurants/${user.actorId}/menu`).catch(() => ({ data: [] })),
        api.get('/api/orders?size=50').catch(() => ({ data: { content: [] } })),
      ]);
      const menuList = menuRes.data || [];
      const ordList = ordRes.data?.content || [];
      setMenu(menuList);

      try {
        const { data } = await api.get('/api/profile');
        setProfile(data);
        setForm({
          name: data.name || '',
          phone: data.phone || '',
          address: data.address || '',
          avg_prep_minutes: data.avg_prep_minutes ?? 20,
          is_open: data.is_open !== false,
        });
      } catch {
        const restRes = await api.get(`/api/restaurants/${user.actorId}`).catch(() => ({ data: {} }));
        const rest = restRes.data || {};
        const delivered = ordList.filter((o) => o.status === 'DELIVERED');
        const revenue = delivered.reduce((s, o) => s + Number(o.total_amount || 0), 0);
        setProfile({
          email: user.email,
          name: rest.name || 'Kitchen Partner',
          address: rest.address || '',
          lat: rest.lat,
          lng: rest.lng,
          avg_prep_minutes: rest.avg_prep_minutes ?? 20,
          is_open: rest.is_open !== false,
          stats: {
            total_orders: ordList.length,
            active_orders: ordList.filter((o) => ['PLACED', 'ACCEPTED', 'READY'].includes(o.status)).length,
            delivered_orders: delivered.length,
            total_revenue: revenue,
            menu_item_count: menuList.length,
          },
        });
        setForm({
          name: rest.name || 'Kitchen Partner',
          phone: '',
          address: rest.address || '',
          avg_prep_minutes: rest.avg_prep_minutes ?? 20,
          is_open: rest.is_open !== false,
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
        name: form.name,
        phone: form.phone,
        address: form.address,
        avg_prep_minutes: Number(form.avg_prep_minutes),
        is_open: form.is_open,
      });
      setProfile(data);
      pushToast('Kitchen profile updated!', 'success');
    } catch (err) {
      if (err?.response?.status === 404 || err?.response?.status === 405) {
        pushToast('Restart backend JAR to persist kitchen profile updates.', 'info');
      } else {
        pushToast(getApiError(err), 'error');
      }
    } finally {
      setSaving(false);
    }
  }

  if (user?.role !== 'RESTAURANT') {
    return (
      <KitchenShell>
        <div className="max-w-md mx-auto my-12 card-editorial rounded-[2rem] p-10 text-center space-y-4">
          <div className="w-14 h-14 rounded-2xl bg-amber-100 text-amber-700 flex items-center justify-center mx-auto">
            <ChefHat className="w-7 h-7" />
          </div>
          <h1 className="text-2xl font-extrabold text-ink">Kitchen Profile</h1>
          <p className="text-sm text-stone-500">Sign in with your restaurant partner account to manage hours, prep time, and revenue.</p>
          <Link to="/auth?role=RESTAURANT&redirect=/restaurant/profile" className="inline-block px-6 py-3 rounded-2xl bg-zinc-950 text-amber-400 text-xs font-extrabold">
            Partner Sign In
          </Link>
        </div>
      </KitchenShell>
    );
  }

  const stats = profile?.stats || {};

  return (
    <KitchenShell>
      <div className="space-y-6 animate-fade-up">
        <Link to="/restaurant" className="inline-flex items-center gap-1.5 text-xs font-bold text-stone-500 hover:text-ink">
          <ArrowLeft className="w-3.5 h-3.5" /> Back to Kitchen Display
        </Link>

        {/* Banner Hero */}
        <div className="relative rounded-[2rem] bg-zinc-950 text-white overflow-hidden shadow-float">
          <img src={FOOD_IMAGES.butterChicken} alt="" onError={handleImgError} className="absolute inset-0 w-full h-full object-cover opacity-30" />
          <div className="absolute inset-0 bg-gradient-to-r from-zinc-950 via-zinc-950/80 to-zinc-950/40" />
          <div className="relative z-10 p-6 sm:p-8 flex flex-wrap items-center justify-between gap-5">
            <div className="flex items-center gap-5">
              <div className="w-16 h-16 sm:w-20 sm:h-20 rounded-3xl bg-gradient-to-br from-amber-400 to-orange-500 text-zinc-950 flex items-center justify-center shadow-lg shrink-0">
                <ChefHat className="w-8 h-8" />
              </div>
              <div>
                <span className={`inline-flex items-center gap-1.5 text-[10px] font-extrabold uppercase tracking-wider px-2.5 py-0.5 rounded-full ${profile?.is_open !== false ? 'bg-emerald-500/20 text-emerald-300' : 'bg-rose-500/20 text-rose-300'}`}>
                  <span className={`w-1.5 h-1.5 rounded-full ${profile?.is_open !== false ? 'bg-emerald-400 animate-pulse' : 'bg-rose-400'}`} />
                  {profile?.is_open !== false ? 'ACCEPTING ORDERS' : 'CLOSED'}
                </span>
                <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight mt-1">
                  {profile?.name || 'Kitchen Partner'}
                </h1>
                <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-zinc-300 mt-1">
                  <span className="inline-flex items-center gap-1"><Mail className="w-3.5 h-3.5" /> {profile?.email || user.email}</span>
                  {profile?.phone && <span className="inline-flex items-center gap-1"><Phone className="w-3.5 h-3.5" /> {profile.phone}</span>}
                  <span className="inline-flex items-center gap-1"><Clock className="w-3.5 h-3.5" /> {profile?.avg_prep_minutes ?? 20} min avg prep</span>
                </div>
              </div>
            </div>
            <button
              onClick={() => {
                clearSession();
                navigate('/restaurant');
              }}
              className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-white/10 hover:bg-white/20 text-xs font-bold"
            >
              <LogOut className="w-4 h-4" /> Sign Out
            </button>
          </div>
        </div>

        {/* Business KPIs */}
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
          {[
            { label: 'Total Revenue', value: formatCurrency(stats.total_revenue ?? 0), color: 'text-amber-600' },
            { label: 'Total Orders', value: stats.total_orders ?? 0, color: 'text-ink' },
            { label: 'Delivered', value: stats.delivered_orders ?? 0, color: 'text-emerald-700' },
            { label: 'Live Menu Dishes', value: stats.menu_item_count ?? menu.length, color: 'text-ink' },
          ].map((k) => (
            <div key={k.label} className="card-editorial rounded-2xl p-5">
              <div className="text-[11px] font-bold uppercase tracking-wider text-stone-500">{k.label}</div>
              <div className={`text-2xl sm:text-3xl font-extrabold font-mono tabular mt-1 ${k.color}`}>{k.value}</div>
            </div>
          ))}
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
          {/* Editable Kitchen Settings */}
          <form onSubmit={saveProfile} className="lg:col-span-6 card-editorial rounded-3xl p-6 space-y-4">
            <h2 className="text-lg font-extrabold text-ink">Kitchen Settings</h2>
            <div>
              <label className="block text-xs font-bold text-stone-600 mb-1.5">Restaurant Name</label>
              <input
                required
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm"
              />
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-bold text-stone-600 mb-1.5">Contact Phone</label>
                <input
                  value={form.phone}
                  onChange={(e) => setForm({ ...form, phone: e.target.value })}
                  placeholder="+91 98XXXXXXXX"
                  className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm font-mono"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-stone-600 mb-1.5">Avg Prep Time (min)</label>
                <input
                  type="number"
                  min={5}
                  max={120}
                  value={form.avg_prep_minutes}
                  onChange={(e) => setForm({ ...form, avg_prep_minutes: Number(e.target.value) })}
                  className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm font-mono"
                />
              </div>
            </div>
            <div>
              <label className="block text-xs font-bold text-stone-600 mb-1.5">Kitchen Address</label>
              <input
                value={form.address}
                onChange={(e) => setForm({ ...form, address: e.target.value })}
                placeholder="Shop / Block, Area, City"
                className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm"
              />
            </div>
            <button
              type="button"
              onClick={() => setForm({ ...form, is_open: !form.is_open })}
              className={`w-full inline-flex items-center justify-center gap-2 py-2.5 rounded-xl border text-xs font-extrabold transition-colors ${
                form.is_open
                  ? 'bg-emerald-50 border-emerald-300 text-emerald-800'
                  : 'bg-rose-50 border-rose-300 text-rose-800'
              }`}
            >
              <Power className="w-3.5 h-3.5" />
              {form.is_open ? 'Kitchen Status: OPEN (Accepting Orders)' : 'Kitchen Status: CLOSED'}
            </button>
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center gap-2 px-6 py-3 rounded-2xl bg-zinc-950 hover:bg-zinc-800 text-amber-400 text-xs font-extrabold active:scale-95 disabled:opacity-50"
            >
              <Save className="w-4 h-4" /> {saving ? 'Saving…' : 'Save Kitchen Profile'}
            </button>
          </form>

          {/* Kitchen Map Location */}
          <div className="lg:col-span-6 card-editorial rounded-3xl p-6 space-y-3">
            <h2 className="text-lg font-extrabold text-ink flex items-center gap-2">
              <MapPin className="w-5 h-5 text-amber-600" /> Kitchen Location
            </h2>
            <LiveMap
              restaurant={
                profile?.lat != null
                  ? { lat: profile.lat, lng: profile.lng, name: profile.name }
                  : null
              }
              defaultShowRadius
              height="290px"
            />
          </div>
        </div>

        {/* Menu Overview */}
        <div className="card-editorial rounded-3xl p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-extrabold text-ink flex items-center gap-2">
              <UtensilsCrossed className="w-5 h-5 text-amber-600" /> Published Menu ({menu.length})
            </h2>
            <Link to="/restaurant" className="text-xs font-bold text-amber-700 hover:underline">
              Add Dishes in KDS →
            </Link>
          </div>
          {menu.length === 0 ? (
            <p className="text-sm text-stone-500">No menu dishes published yet.</p>
          ) : (
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
              {menu.map((item) => (
                <div key={item.id} className="rounded-2xl border border-stone-200 p-3.5 flex items-center justify-between gap-2 bg-white">
                  <div className="min-w-0">
                    <div className="text-sm font-bold text-ink truncate">{item.name}</div>
                    <div className="text-[11px] text-stone-400">{item.category || 'Mains'}</div>
                  </div>
                  <span className="font-mono font-bold text-sm tabular text-ink shrink-0">
                    {formatCurrency(item.price)}
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </KitchenShell>
  );
}
