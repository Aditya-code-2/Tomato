import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Bike,
  Radio,
  Navigation,
  CheckCircle2,
  XCircle,
  Power,
  RefreshCw,
  Zap,
  MapPin,
  Package,
  Clock,
  ShieldCheck,
  LocateFixed,
} from 'lucide-react';
import { api, DEMO_MODE_ENABLED, formatOrderCode, getApiError, shortId } from '../api/client';
import { useAuthStore } from '../store/useAuthStore';
import { useToastStore } from '../store/useToastStore';
import { RiderShell } from '../components/shells/RiderShell';
import { StatusBadge } from '../components/StatusBadge';
import { LiveMap } from '../components/LiveMap';
import { WrongPortalNotice } from '../components/WrongPortalNotice';
import { AddressPickerModal } from '../components/AddressPickerModal';
import { reverseGeocode } from '../utils/geocoding';

export function RiderDashboard() {
  const { user, setSession, sandbox, setSandbox } = useAuthStore();
  const pushToast = useToastStore((s) => s.push);

  const [online, setOnline] = useState(true);
  const [autoGps, setAutoGps] = useState(true);
  const [lat, setLat] = useState(28.6312);
  const [lng, setLng] = useState(77.2175);
  const [locationLabel, setLocationLabel] = useState('Connaught Place');
  const [locationAddress, setLocationAddress] = useState('Connaught Place, New Delhi');
  const [pickerOpen, setPickerOpen] = useState(false);
  const [offers, setOffers] = useState([]);
  const [deliveries, setDeliveries] = useState([]);
  const [lastPingAt, setLastPingAt] = useState(null);
  const [demoLoading, setDemoLoading] = useState(false);
  const [busyId, setBusyId] = useState(null);
  const [locating, setLocating] = useState(false);

  function useBrowserLiveGps() {
    if (!navigator.geolocation) {
      pushToast('Device GPS is not supported by this browser.', 'error');
      return;
    }
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      async (pos) => {
        const realLat = Number(pos.coords.latitude.toFixed(6));
        const realLng = Number(pos.coords.longitude.toFixed(6));
        await sendGpsPing(realLat, realLng, false);
        const resolved = await reverseGeocode(realLat, realLng);
        if (resolved) {
          setLocationLabel(resolved.label);
          setLocationAddress(resolved.address);
        }
        setLocating(false);
      },
      (err) => {
        pushToast(
          err.code === 1
            ? 'Location permission denied. Enable GPS permission or enter coords manually.'
            : 'Unable to get device GPS position right now.',
          'error'
        );
        setLocating(false);
      },
      { enableHighAccuracy: true, timeout: 8000 }
    );
  }

  async function refresh() {
    if (user?.role !== 'RIDER') return;
    try {
      const [offerRes, orderRes, locRes] = await Promise.all([
        api.get(`/api/riders/${user.actorId}/offers`),
        api.get('/api/orders?size=20'),
        api.get(`/api/riders/${user.actorId}/location`).catch(() => ({ data: null })),
      ]);
      setOffers(offerRes.data?.offers || []);
      setDeliveries(orderRes.data?.content || []);
      if (locRes.data?.lat != null) {
        setLat(Number(locRes.data.lat));
        setLng(Number(locRes.data.lng));
        setOnline(Boolean(locRes.data.online));
      }
    } catch {}
  }

  useEffect(() => {
    refresh();
    const timer = setInterval(refresh, 3000);
    return () => clearInterval(timer);
  }, [user?.actorId]);

  useEffect(() => {
    if (!autoGps || !online || user?.role !== 'RIDER') return;
    // Ping immediately on mount so rider registers fresh in Redis GEO right away
    sendGpsPing(lat, lng, true);
    const timer = setInterval(() => {
      const nextLat = +(lat + (Math.random() - 0.35) * 0.0012).toFixed(6);
      const nextLng = +(lng + (Math.random() - 0.35) * 0.0012).toFixed(6);
      sendGpsPing(nextLat, nextLng, true);
    }, 5000);
    return () => clearInterval(timer);
  }, [autoGps, online, user?.actorId]);

  async function startDemoRider() {
    setDemoLoading(true);
    try {
      let rider = sandbox?.riders?.[0];
      if (!rider) {
        const { data } = await api.post('/api/eval/actors', {
          riders: 2,
          restaurants: 1,
          customers: 1,
          near: { lat: 28.6139, lng: 77.209 },
          rider_capacity: 2,
        });
        rider = data.riders[0];
        setSandbox({ ...sandbox, restaurant: data.restaurants[0], customer: data.customers[0], riders: data.riders });
      }
      setSession({
        accessToken: rider.token,
        refreshToken: null,
        user: { userId: rider.id, actorId: rider.id, email: 'rider@tomato.live', role: 'RIDER' },
      });
      pushToast('Signed in as Demo Rider — ready for offers!', 'success');
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setDemoLoading(false);
    }
  }

  function selectSandboxRider(idx) {
    const r = sandbox?.riders?.[idx];
    if (!r) return;
    setSession({
      accessToken: r.token,
      refreshToken: null,
      user: { userId: r.id, actorId: r.id, email: `rider-${idx + 1}@tomato.live`, role: 'RIDER' },
    });
  }

  async function sendGpsPing(targetLat = lat, targetLng = lng, silent = false) {
    try {
      await api.post(`/api/riders/${user.actorId}/location`, {
        lat: Number(targetLat),
        lng: Number(targetLng),
        timestamp: new Date().toISOString(),
        speed_kmh: 22,
      });
      setLat(Number(targetLat));
      setLng(Number(targetLng));
      setLastPingAt(new Date().toLocaleTimeString());
      if (!silent) pushToast('GPS updated in Redis GEO & pushed live!', 'success');
    } catch (err) {
      if (!silent) pushToast(getApiError(err), 'error');
    }
  }

  async function toggleOnline() {
    try {
      const next = !online;
      await api.post(`/api/riders/${user.actorId}/availability`, { online: next });
      setOnline(next);
      pushToast(next ? 'You are now ONLINE' : 'You are now OFFLINE', 'info');
    } catch (err) {
      pushToast(getApiError(err), 'error');
    }
  }

  async function acceptOffer(offerId) {
    setBusyId(offerId);
    try {
      await api.post(`/api/riders/${user.actorId}/offers/${offerId}/accept`);
      pushToast('Offer accepted atomically! Head to pickup.', 'success');
      await refresh();
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setBusyId(null);
    }
  }

  async function rejectOffer(offerId) {
    setBusyId(offerId);
    try {
      await api.post(`/api/riders/${user.actorId}/offers/${offerId}/reject`);
      pushToast('Offer declined. Slot released for next rider.', 'info');
      await refresh();
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setBusyId(null);
    }
  }

  async function advanceOrder(orderId, status) {
    setBusyId(orderId);
    try {
      await api.post(`/api/orders/${orderId}/status`, { status });
      pushToast(status === 'DELIVERED' ? 'Order delivered! Great ride.' : 'Pickup confirmed!', 'success');
      await refresh();
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setBusyId(null);
    }
  }

  const activeTripCount = deliveries.filter((d) => d.status === 'READY' || d.status === 'PICKED_UP').length;

  return (
    <RiderShell>
      <WrongPortalNotice requiredRole="RIDER" portalName="Rider Fleet Portal" />
      {user?.role !== 'RIDER' ? (
        <div className="max-w-lg mx-auto my-10 card-editorial rounded-[2rem] border-emerald-200/70 overflow-hidden animate-scale-in">
          <div className="bg-emerald-950 text-white px-8 py-9 text-center relative overflow-hidden">
            <div className="relative w-20 h-20 mx-auto flex items-center justify-center">
              <div className="absolute inset-0 rounded-full bg-emerald-400/25 radar-ring" />
              <div className="absolute inset-0 rounded-full bg-emerald-400/15 radar-ring-delayed" />
              <div className="relative w-16 h-16 rounded-3xl bg-gradient-to-br from-emerald-400 to-teal-500 text-emerald-950 flex items-center justify-center shadow-xl">
                <Bike className="w-8 h-8 stroke-[2.3]" />
              </div>
            </div>
            <h1 className="text-2xl font-extrabold mt-4 tracking-tight">Rider Partner Cockpit</h1>
            <p className="text-sm text-emerald-200/80 mt-1.5 max-w-sm mx-auto">
              Stream live GPS every 5 seconds, claim nearby delivery offers atomically, and complete drops with confidence.
            </p>
          </div>

          <div className="p-8 space-y-4">
            <div className="grid grid-cols-2 gap-3 text-xs text-emerald-900">
              <div className="rounded-2xl bg-emerald-50 border border-emerald-100 p-3 flex items-center gap-2 font-semibold">
                <ShieldCheck className="w-4 h-4 text-emerald-600 shrink-0" /> Atomic Capacity Lock
              </div>
              <div className="rounded-2xl bg-emerald-50 border border-emerald-100 p-3 flex items-center gap-2 font-semibold">
                <Radio className="w-4 h-4 text-emerald-600 shrink-0" /> 5s Redis GEO Pings
              </div>
            </div>

            <div className="space-y-2.5 pt-1">
              {DEMO_MODE_ENABLED && (
                <button
                  onClick={startDemoRider}
                  disabled={demoLoading}
                  className="w-full inline-flex items-center justify-center gap-2 py-3.5 rounded-2xl bg-emerald-700 hover:bg-emerald-800 text-white font-bold text-sm transition-all active:scale-95"
                >
                  <Zap className="w-4 h-4" />
                  {demoLoading
                    ? 'Connecting…'
                    : sandbox?.riders?.length
                      ? 'Enter Demo Rider Fleet'
                      : 'Launch Demo Rider'}
                </button>
              )}
              <Link
                to="/auth?role=RIDER&redirect=/rider"
                className="block w-full text-center py-3 rounded-2xl bg-emerald-50 hover:bg-emerald-100 text-emerald-900 font-semibold text-sm transition-colors"
              >
                Rider Sign In / Register
              </Link>
            </div>
          </div>
        </div>
      ) : (
        <div className="space-y-6 animate-fade-up">
          {/* High-Contrast Cockpit Header */}
          <div className="rounded-[2rem] bg-emerald-950 text-white p-6 shadow-float flex flex-wrap items-center justify-between gap-4 relative overflow-hidden">
            <div className="absolute -right-20 -top-20 w-64 h-64 rounded-full bg-emerald-500/15 blur-3xl pointer-events-none" />

            <div className="relative flex items-center gap-4">
              <div className="relative w-14 h-14 flex items-center justify-center shrink-0">
                {online && (
                  <>
                    <div className="absolute inset-0 rounded-full bg-emerald-400/35 radar-ring" />
                    <div className="absolute inset-0 rounded-full bg-emerald-400/20 radar-ring-delayed" />
                  </>
                )}
                <div
                  className={`relative w-14 h-14 rounded-2xl flex items-center justify-center transition-colors ${
                    online ? 'bg-emerald-500 text-emerald-950 shadow-lg' : 'bg-white/10 text-emerald-200/60'
                  }`}
                >
                  <Bike className="w-7 h-7 stroke-[2.2]" />
                </div>
              </div>
              <div>
                <div className="flex items-center gap-2 flex-wrap">
                  <span
                    className={`inline-flex items-center gap-1.5 text-[10px] font-extrabold uppercase tracking-[0.16em] px-2 py-0.5 rounded-full ${
                      online ? 'bg-emerald-500/20 text-emerald-300' : 'bg-white/10 text-emerald-200/70'
                    }`}
                  >
                    <span className={`w-1.5 h-1.5 rounded-full ${online ? 'bg-emerald-400 animate-pulse' : 'bg-stone-400'}`} />
                    {online ? 'On Duty' : 'Off Duty'}
                  </span>
                  <span className="text-[11px] font-mono text-emerald-200/70">#{shortId(user.actorId)}</span>
                </div>
                <h1 className="text-xl sm:text-2xl font-extrabold tracking-tight mt-1">
                  {online ? 'Scanning for nearby pickups' : 'Shift paused — go online to receive offers'}
                </h1>
              </div>
            </div>

            <div className="relative flex flex-wrap items-center gap-2.5">
              {sandbox?.riders?.length > 1 && (
                <div className="flex items-center gap-1 bg-white/10 p-1 rounded-xl border border-white/10">
                  {sandbox.riders.map((r, i) => (
                    <button
                      key={r.id}
                      onClick={() => selectSandboxRider(i)}
                      className={`px-3 py-1.5 rounded-lg text-xs font-bold transition-all ${
                        user.actorId === r.id ? 'bg-white text-emerald-950 shadow-sm' : 'text-emerald-100/80 hover:text-white'
                      }`}
                    >
                      Rider {i + 1}
                    </button>
                  ))}
                </div>
              )}

              <button
                onClick={toggleOnline}
                className={`inline-flex items-center gap-1.5 px-5 py-2.5 rounded-2xl text-xs font-extrabold transition-all active:scale-95 ${
                  online
                    ? 'bg-emerald-400 hover:bg-emerald-300 text-emerald-950 shadow-md'
                    : 'bg-white/15 hover:bg-white/25 text-white border border-white/20'
                }`}
              >
                <Power className="w-3.5 h-3.5" /> {online ? 'ONLINE' : 'GO ONLINE'}
              </button>

              <button
                onClick={refresh}
                title="Refresh"
                className="p-2.5 rounded-2xl bg-white/10 hover:bg-white/20 border border-white/10 text-emerald-100 transition-colors"
              >
                <RefreshCw className="w-4 h-4" />
              </button>
            </div>
          </div>

          {/* Mini Metrics Strip */}
          <div className="grid grid-cols-3 gap-3 sm:gap-4">
            <div className="card-editorial rounded-2xl p-4">
              <div className="text-[11px] font-bold uppercase tracking-wider text-stone-500">Offers</div>
              <div className="text-2xl sm:text-3xl font-extrabold font-mono tabular text-brand-600 mt-0.5">
                {offers.length}
              </div>
            </div>
            <div className="card-editorial rounded-2xl p-4">
              <div className="text-[11px] font-bold uppercase tracking-wider text-stone-500">Active Trips</div>
              <div className="text-2xl sm:text-3xl font-extrabold font-mono tabular text-emerald-700 mt-0.5">
                {activeTripCount}
              </div>
            </div>
            <div className="card-editorial rounded-2xl p-4">
              <div className="text-[11px] font-bold uppercase tracking-wider text-stone-500">GPS Stream</div>
              <div className={`text-sm sm:text-base font-extrabold mt-2 flex items-center gap-1.5 ${autoGps ? 'text-emerald-700' : 'text-stone-600'}`}>
                <Radio className={`w-4 h-4 ${autoGps ? 'animate-pulse text-emerald-600' : 'text-stone-400'}`} />
                {autoGps ? 'Live 5s' : 'Manual'}
              </div>
            </div>
          </div>

          {/* Incoming Offers (Urgent High-Contrast Cards) */}
          <div className="card-editorial rounded-3xl p-5 sm:p-6 space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h2 className="text-lg font-extrabold text-ink">Incoming Delivery Offers</h2>
                <p className="text-xs text-stone-500">Each offer expires in 30 seconds if unanswered.</p>
              </div>
              <span
                className={`text-xs font-mono font-bold tabular px-3 py-1 rounded-full border ${
                  offers.length > 0
                    ? 'bg-brand-50 text-brand-700 border-brand-200 animate-pulse'
                    : 'bg-stone-50 text-stone-500 border-stone-200'
                }`}
              >
                {offers.length} active
              </span>
            </div>

            {offers.length === 0 ? (
              <div className="rounded-2xl border border-dashed border-emerald-200 bg-emerald-50/40 p-8 text-center space-y-1.5">
                <MapPin className="w-5 h-5 text-emerald-600/60 mx-auto" />
                <p className="text-sm font-semibold text-emerald-900">Ready for dispatch</p>
                <p className="text-xs text-emerald-800/70">
                  As soon as a kitchen marks an order READY inside 2–15 km, it will ring here.
                </p>
              </div>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                {offers.map((offer) => (
                  <div
                    key={offer.offer_id}
                    className="rounded-2xl overflow-hidden border-2 border-brand-500 bg-white shadow-md animate-scale-in"
                  >
                    <div className="bg-brand-600 text-white px-4 py-2 flex items-center justify-between text-[11px] font-extrabold uppercase tracking-wider">
                      <span>New Delivery Request</span>
                      <span className="inline-flex items-center gap-1 font-mono bg-white/20 px-2 py-0.5 rounded-full">
                        <Clock className="w-3 h-3" /> 30s TTL
                      </span>
                    </div>
                    <div className="p-4 space-y-4">
                      <div className="grid grid-cols-2 gap-2 text-xs">
                        <div className="rounded-xl bg-stone-50 border border-stone-100 p-2.5">
                          <div className="text-[10px] font-bold uppercase text-stone-400">Order ID</div>
                          <div className="font-mono font-bold text-ink mt-0.5">#{formatOrderCode(offer.order_id)}</div>
                        </div>
                        <div className="rounded-xl bg-stone-50 border border-stone-100 p-2.5">
                          <div className="text-[10px] font-bold uppercase text-stone-400">Offer ID</div>
                          <div className="font-mono font-bold text-stone-600 mt-0.5">#{shortId(offer.offer_id)}</div>
                        </div>
                      </div>

                      <div className="grid grid-cols-2 gap-2.5">
                        <button
                          disabled={busyId === offer.offer_id}
                          onClick={() => acceptOffer(offer.offer_id)}
                          className="inline-flex items-center justify-center gap-1.5 py-3 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-extrabold shadow-sm transition-all active:scale-95 disabled:opacity-60"
                        >
                          <CheckCircle2 className="w-4 h-4" /> Accept
                        </button>
                        <button
                          disabled={busyId === offer.offer_id}
                          onClick={() => rejectOffer(offer.offer_id)}
                          className="inline-flex items-center justify-center gap-1.5 py-3 rounded-xl bg-stone-100 hover:bg-stone-200 text-stone-700 text-xs font-bold transition-all active:scale-95 disabled:opacity-60"
                        >
                          <XCircle className="w-4 h-4" /> Decline
                        </button>
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
            {/* Live Map + GPS */}
            <div className="lg:col-span-7 card-editorial rounded-3xl p-5 sm:p-6 space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="text-base font-extrabold text-ink">GPS Location Stream</h2>
                  <p className="text-xs text-stone-500">Zero MySQL writes — stored directly in Redis GEO.</p>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={useBrowserLiveGps}
                    disabled={locating}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-emerald-50 hover:bg-emerald-100 border border-emerald-200 text-emerald-800 text-[11px] font-bold transition-colors disabled:opacity-60"
                  >
                    <LocateFixed className={`w-3.5 h-3.5 ${locating ? 'animate-spin' : ''}`} />
                    {locating ? 'Locating…' : 'Use Device GPS'}
                  </button>
                  {lastPingAt && (
                    <span className="text-[11px] font-mono font-semibold text-emerald-700 bg-emerald-50 border border-emerald-200 px-2.5 py-1 rounded-full">
                      Pinged {lastPingAt}
                    </span>
                  )}
                </div>
              </div>

              <div className="relative rounded-2xl overflow-hidden border border-stone-200/80">
                <LiveMap rider={{ lat, lng, label: 'Your Position' }} height="290px" />
                <div className="absolute top-3 left-3 z-[400] inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-emerald-950/90 text-white text-[10px] font-bold backdrop-blur-md">
                  <span className={`w-1.5 h-1.5 rounded-full ${autoGps ? 'bg-emerald-400 animate-pulse' : 'bg-amber-400'}`} />
                  {autoGps ? 'AUTO-STREAM 5s' : 'MANUAL PING'}
                </div>
              </div>

              <div className="rounded-2xl border border-stone-200 bg-stone-50/70 p-3.5 flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-2.5 min-w-0">
                  <div className="w-9 h-9 rounded-xl bg-emerald-100 text-emerald-700 flex items-center justify-center shrink-0">
                    <MapPin className="w-4 h-4" />
                  </div>
                  <div className="min-w-0">
                    <div className="text-xs font-extrabold text-ink truncate">{locationLabel}</div>
                    <div className="text-[11px] text-stone-500 truncate">{locationAddress}</div>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => setPickerOpen(true)}
                  className="shrink-0 px-3 py-1.5 rounded-xl bg-white hover:bg-emerald-50 border border-stone-200 text-xs font-bold text-emerald-800 transition-colors"
                >
                  Change Area
                </button>
              </div>

              <div className="grid grid-cols-2 gap-2.5">
                <button
                  onClick={() => sendGpsPing(lat, lng)}
                  className="inline-flex items-center justify-center gap-1.5 py-2.5 rounded-xl bg-emerald-950 hover:bg-emerald-900 text-white text-xs font-bold active:scale-95 transition-all"
                >
                  <Navigation className="w-3.5 h-3.5" /> Update My Location
                </button>
                <button
                  onClick={() => setAutoGps((v) => !v)}
                  className={`inline-flex items-center justify-center gap-1.5 py-2.5 rounded-xl text-xs font-bold border transition-all active:scale-95 ${
                    autoGps
                      ? 'bg-emerald-600 border-emerald-600 text-white shadow-sm'
                      : 'bg-white border-stone-200 text-stone-700 hover:bg-stone-50'
                  }`}
                >
                  <Radio className={`w-3.5 h-3.5 ${autoGps ? 'animate-pulse' : ''}`} />
                  {autoGps ? 'Live Tracking ON' : 'Start Live Tracking'}
                </button>
              </div>
            </div>

            {/* Active Deliveries */}
            <div className="lg:col-span-5 card-editorial rounded-3xl p-5 sm:p-6 space-y-4">
              <div className="flex items-center justify-between">
                <h2 className="text-base font-extrabold text-ink">Active Deliveries</h2>
                <span className="text-xs font-mono font-semibold text-stone-400 tabular">
                  {deliveries.length} total
                </span>
              </div>

              {deliveries.length === 0 ? (
                <div className="rounded-2xl border border-dashed border-stone-200 bg-stone-50/60 p-8 text-center space-y-1.5">
                  <Package className="w-5 h-5 text-stone-300 mx-auto" />
                  <p className="text-xs font-semibold text-stone-500">No deliveries assigned yet.</p>
                </div>
              ) : (
                <div className="space-y-3 max-h-[380px] overflow-y-auto pr-1">
                  {deliveries.map((d) => (
                    <div
                      key={d.id}
                      className="rounded-2xl border border-stone-200 bg-white p-4 space-y-3 hover:border-stone-300 transition-colors"
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <div className="text-sm font-extrabold text-ink truncate">
                            {d.restaurant_name}
                          </div>
                          <div className="text-[11px] font-mono text-stone-400 mt-0.5">
                            Order #{formatOrderCode(d.id)}
                          </div>
                        </div>
                        <StatusBadge value={d.status} />
                      </div>
                      {d.status === 'READY' && (
                        <button
                          disabled={busyId === d.id}
                          onClick={() => advanceOrder(d.id, 'PICKED_UP')}
                          className="w-full py-2.5 rounded-xl bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-extrabold active:scale-95 transition-all disabled:opacity-60"
                        >
                          Confirm Pickup
                        </button>
                      )}
                      {d.status === 'PICKED_UP' && (
                        <button
                          disabled={busyId === d.id}
                          onClick={() => advanceOrder(d.id, 'DELIVERED')}
                          className="w-full py-2.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-extrabold active:scale-95 transition-all disabled:opacity-60"
                        >
                          Mark Delivered
                        </button>
                      )}
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      <AddressPickerModal
        open={pickerOpen}
        title="Set Your Current Location"
        value={{ label: locationLabel, address: locationAddress, lat, lng }}
        onClose={() => setPickerOpen(false)}
        onSave={async (loc) => {
          setLocationLabel(loc.label);
          setLocationAddress(loc.address);
          await sendGpsPing(loc.lat, loc.lng, false);
        }}
      />
    </RiderShell>
  );
}
