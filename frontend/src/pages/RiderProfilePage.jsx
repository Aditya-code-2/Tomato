import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  Bike,
  ArrowLeft,
  Mail,
  Phone,
  ShieldCheck,
  Power,
  LocateFixed,
  Save,
  LogOut,
  PackageCheck,
} from 'lucide-react';
import { api, formatOrderCode, getApiError, shortId } from '../api/client';
import { useAuthStore } from '../store/useAuthStore';
import { useToastStore } from '../store/useToastStore';
import { RiderShell } from '../components/shells/RiderShell';
import { LiveMap } from '../components/LiveMap';
import { StatusBadge } from '../components/StatusBadge';

export function RiderProfilePage() {
  const { user, clearSession } = useAuthStore();
  const pushToast = useToastStore((s) => s.push);
  const navigate = useNavigate();

  const [profile, setProfile] = useState(null);
  const [deliveries, setDeliveries] = useState([]);
  const [saving, setSaving] = useState(false);
  const [locating, setLocating] = useState(false);
  const [form, setForm] = useState({ full_name: '', phone: '', availability: 'OFFLINE' });

  useEffect(() => {
    if (user?.role !== 'RIDER') return;
    loadData();
  }, [user?.actorId]);

  async function loadData() {
    try {
      const [ordRes, locRes] = await Promise.all([
        api.get('/api/orders?size=30').catch(() => ({ data: { content: [] } })),
        api.get(`/api/riders/${user.actorId}/location`).catch(() => ({ data: null })),
      ]);
      const ordList = ordRes.data?.content || [];
      setDeliveries(ordList);

      try {
        const { data } = await api.get('/api/profile');
        setProfile(data);
        setForm({
          full_name: data.full_name || '',
          phone: data.phone || '',
          availability: data.availability || 'OFFLINE',
        });
      } catch {
        const completed = ordList.filter((o) => o.status === 'DELIVERED').length;
        const active = ordList.filter((o) => o.status === 'READY' || o.status === 'PICKED_UP').length;
        setProfile({
          email: user.email,
          role: user.role,
          full_name: user.email?.split('@')[0] || 'Rider Partner',
          capacity: locRes.data?.capacity || 2,
          availability: locRes.data?.online ? 'ONLINE' : 'OFFLINE',
          last_known_lat: locRes.data?.lat,
          last_known_lng: locRes.data?.lng,
          last_seen_at: locRes.data?.last_seen_at,
          stats: {
            total_deliveries: ordList.length,
            completed_deliveries: completed,
            active_deliveries: active,
            reserved_offers: 0,
          },
        });
        setForm({
          full_name: user.email?.split('@')[0] || 'Rider Partner',
          phone: '',
          availability: locRes.data?.online ? 'ONLINE' : 'OFFLINE',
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
        availability: form.availability,
      });
      setProfile(data);
      pushToast('Rider profile saved!', 'success');
    } catch (err) {
      if (err?.response?.status === 404 || err?.response?.status === 405) {
        await api.post(`/api/riders/${user.actorId}/availability`, { online: form.availability === 'ONLINE' });
        pushToast('Availability updated. Restart backend JAR to save name/phone.', 'info');
      } else {
        pushToast(getApiError(err), 'error');
      }
    } finally {
      setSaving(false);
    }
  }

  async function pingDeviceGps() {
    if (!navigator.geolocation) {
      pushToast('Device GPS not supported in this browser.', 'error');
      return;
    }
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      async (pos) => {
        try {
          await api.post(`/api/riders/${user.actorId}/location`, {
            lat: Number(pos.coords.latitude.toFixed(6)),
            lng: Number(pos.coords.longitude.toFixed(6)),
            timestamp: new Date().toISOString(),
            speed_kmh: 0,
          });
          pushToast('Live GPS synced with Redis GEO!', 'success');
          await loadData();
        } catch (err) {
          pushToast(getApiError(err), 'error');
        } finally {
          setLocating(false);
        }
      },
      () => {
        pushToast('Location permission denied.', 'error');
        setLocating(false);
      },
      { enableHighAccuracy: true, timeout: 8000 }
    );
  }

  if (user?.role !== 'RIDER') {
    return (
      <RiderShell>
        <div className="max-w-md mx-auto my-12 card-editorial rounded-[2rem] p-10 text-center space-y-4">
          <div className="w-14 h-14 rounded-2xl bg-emerald-50 text-emerald-700 flex items-center justify-center mx-auto">
            <Bike className="w-7 h-7" />
          </div>
          <h1 className="text-2xl font-extrabold text-ink">Rider Profile</h1>
          <p className="text-sm text-stone-500">Sign in with your rider account to view capacity, live GPS, and delivery history.</p>
          <Link to="/auth?role=RIDER&redirect=/rider/profile" className="inline-block px-6 py-3 rounded-2xl bg-emerald-700 text-white text-xs font-extrabold">
            Rider Sign In
          </Link>
        </div>
      </RiderShell>
    );
  }

  const stats = profile?.stats || {};
  const isOnline = profile?.availability === 'ONLINE';
  const capacity = profile?.capacity || 2;
  const load = (stats.active_deliveries || 0) + (stats.reserved_offers || 0);

  return (
    <RiderShell>
      <div className="space-y-6 animate-fade-up">
        <Link to="/rider" className="inline-flex items-center gap-1.5 text-xs font-bold text-emerald-800/70 hover:text-emerald-950">
          <ArrowLeft className="w-3.5 h-3.5" /> Back to Rider Cockpit
        </Link>

        {/* Hero */}
        <div className="rounded-[2rem] bg-emerald-950 text-white p-6 sm:p-8 shadow-float flex flex-wrap items-center justify-between gap-5">
          <div className="flex items-center gap-5">
            <div className="relative w-16 h-16 sm:w-20 sm:h-20 flex items-center justify-center shrink-0">
              {isOnline && <div className="absolute inset-0 rounded-full bg-emerald-400/30 radar-ring" />}
              <div className="relative w-16 h-16 sm:w-20 sm:h-20 rounded-3xl bg-emerald-500 text-emerald-950 flex items-center justify-center shadow-lg">
                <Bike className="w-8 h-8 stroke-[2.3]" />
              </div>
            </div>
            <div>
              <span className={`inline-flex items-center gap-1.5 text-[10px] font-extrabold uppercase tracking-wider px-2.5 py-0.5 rounded-full ${isOnline ? 'bg-emerald-500/20 text-emerald-300' : 'bg-white/10 text-emerald-200/70'}`}>
                <span className={`w-1.5 h-1.5 rounded-full ${isOnline ? 'bg-emerald-400 animate-pulse' : 'bg-stone-400'}`} />
                {isOnline ? 'ONLINE' : 'OFFLINE'}
              </span>
              <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight mt-1">
                {profile?.full_name || 'Rider Partner'}
              </h1>
              <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-emerald-200/80 mt-1">
                <span className="inline-flex items-center gap-1"><Mail className="w-3.5 h-3.5" /> {profile?.email || user.email}</span>
                {profile?.phone && <span className="inline-flex items-center gap-1"><Phone className="w-3.5 h-3.5" /> {profile.phone}</span>}
                <span className="font-mono">ID #{shortId(user.actorId)}</span>
              </div>
            </div>
          </div>
          <button
            onClick={() => {
              clearSession();
              navigate('/rider');
            }}
            className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-white/10 hover:bg-white/20 text-xs font-bold"
          >
            <LogOut className="w-4 h-4" /> Sign Out
          </button>
        </div>

        {/* Metrics */}
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
          {[
            { label: 'Capacity Load', value: `${load} / ${capacity}`, color: 'text-emerald-700' },
            { label: 'Active Trips', value: stats.active_deliveries ?? 0, color: 'text-ink' },
            { label: 'Completed Trips', value: stats.completed_deliveries ?? 0, color: 'text-emerald-700' },
            { label: 'Total Assigned', value: stats.total_deliveries ?? deliveries.length, color: 'text-ink' },
          ].map((k) => (
            <div key={k.label} className="card-editorial rounded-2xl p-5">
              <div className="text-[11px] font-bold uppercase tracking-wider text-stone-500">{k.label}</div>
              <div className={`text-2xl sm:text-3xl font-extrabold font-mono tabular mt-1 ${k.color}`}>{k.value}</div>
            </div>
          ))}
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
          {/* Editable Details */}
          <form onSubmit={saveProfile} className="lg:col-span-6 card-editorial rounded-3xl p-6 space-y-4">
            <h2 className="text-lg font-extrabold text-ink">Rider Details &amp; Shift</h2>
            <div>
              <label className="block text-xs font-bold text-stone-600 mb-1.5">Full Name</label>
              <input
                required
                value={form.full_name}
                onChange={(e) => setForm({ ...form, full_name: e.target.value })}
                className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm"
              />
            </div>
            <div>
              <label className="block text-xs font-bold text-stone-600 mb-1.5">Phone Number</label>
              <input
                value={form.phone}
                onChange={(e) => setForm({ ...form, phone: e.target.value })}
                placeholder="+91 98XXXXXXXX"
                className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm font-mono"
              />
            </div>
            <div>
              <label className="block text-xs font-bold text-stone-600 mb-1.5">Shift Status</label>
              <div className="grid grid-cols-2 gap-2">
                {['ONLINE', 'OFFLINE'].map((st) => (
                  <button
                    type="button"
                    key={st}
                    onClick={() => setForm({ ...form, availability: st })}
                    className={`inline-flex items-center justify-center gap-1.5 py-2.5 rounded-xl border text-xs font-extrabold ${
                      form.availability === st
                        ? st === 'ONLINE'
                          ? 'bg-emerald-600 text-white border-emerald-600'
                          : 'bg-zinc-900 text-white border-zinc-900'
                        : 'bg-white text-stone-600 border-stone-200'
                    }`}
                  >
                    <Power className="w-3.5 h-3.5" /> {st}
                  </button>
                ))}
              </div>
            </div>
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center gap-2 px-6 py-3 rounded-2xl bg-emerald-700 hover:bg-emerald-800 text-white text-xs font-extrabold active:scale-95 disabled:opacity-50"
            >
              <Save className="w-4 h-4" /> {saving ? 'Saving…' : 'Save Rider Profile'}
            </button>
            <div className="pt-2 border-t border-stone-100 flex items-center gap-2 text-xs text-stone-500">
              <ShieldCheck className="w-4 h-4 text-emerald-600" />
              Atomic capacity guard prevents exceeding {capacity} simultaneous commitments.
            </div>
          </form>

          {/* GPS Card */}
          <div className="lg:col-span-6 card-editorial rounded-3xl p-6 space-y-4">
            <div className="flex items-center justify-between gap-2">
              <div>
                <h2 className="text-lg font-extrabold text-ink">Last Known GPS</h2>
                <p className="text-xs text-stone-500">
                  {profile?.last_seen_at ? `Updated ${new Date(profile.last_seen_at).toLocaleString()}` : 'No GPS ping recorded yet'}
                </p>
              </div>
              <button
                type="button"
                onClick={pingDeviceGps}
                disabled={locating}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-emerald-50 hover:bg-emerald-100 border border-emerald-200 text-emerald-800 text-xs font-bold"
              >
                <LocateFixed className={`w-3.5 h-3.5 ${locating ? 'animate-spin' : ''}`} />
                {locating ? 'Locating…' : 'Sync GPS'}
              </button>
            </div>
            <LiveMap
              rider={
                profile?.last_known_lat != null
                  ? { lat: profile.last_known_lat, lng: profile.last_known_lng, label: 'Your GPS' }
                  : null
              }
              height="240px"
            />
          </div>
        </div>

        {/* Delivery History */}
        <div className="card-editorial rounded-3xl p-6 space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-extrabold text-ink flex items-center gap-2">
              <PackageCheck className="w-5 h-5 text-emerald-600" /> Delivery History
            </h2>
            <span className="text-xs font-mono text-stone-400 tabular">{deliveries.length} trips</span>
          </div>
          {deliveries.length === 0 ? (
            <p className="text-sm text-stone-500">No completed or assigned trips yet.</p>
          ) : (
            <div className="divide-y divide-stone-100">
              {deliveries.map((d) => (
                <div key={d.id} className="py-3.5 flex items-center justify-between gap-3">
                  <div>
                    <div className="text-sm font-bold text-ink">{d.restaurant_name}</div>
                    <div className="text-[11px] font-mono text-stone-400">#{formatOrderCode(d.id)}</div>
                  </div>
                  <StatusBadge value={d.status} />
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </RiderShell>
  );
}
