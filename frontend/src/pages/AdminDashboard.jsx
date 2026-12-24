import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Shield,
  RefreshCw,
  Activity,
  Users,
  AlertTriangle,
  Radio,
  Server,
  Database,
  Layers,
  CheckCircle2,
  XCircle,
} from 'lucide-react';
import { api, getApiError, formatCurrency, formatOrderCode, shortId } from '../api/client';
import { useAuthStore } from '../store/useAuthStore';
import { useToastStore } from '../store/useToastStore';
import { AdminShell } from '../components/shells/AdminShell';
import { StatusBadge } from '../components/StatusBadge';
import { LiveMap } from '../components/LiveMap';
import { WrongPortalNotice } from '../components/WrongPortalNotice';

export function AdminDashboard() {
  const user = useAuthStore((s) => s.user);
  const pushToast = useToastStore((s) => s.push);

  const [overview, setOverview] = useState(null);
  const [delayed, setDelayed] = useState([]);
  const [allOrders, setAllOrders] = useState([]);
  const [nearbyRiders, setNearbyRiders] = useState([]);
  const [health, setHealth] = useState(null);
  const [loading, setLoading] = useState(false);
  const [lastSyncedAt, setLastSyncedAt] = useState(null);

  async function loadAll() {
    setLoading(true);
    try {
      const h = await api.get('/actuator/health');
      setHealth(h.data);
      setLastSyncedAt(new Date().toLocaleTimeString());
    } catch {
      setHealth({ status: 'DOWN' });
    }
    if (user?.role !== 'ADMIN') {
      setLoading(false);
      return;
    }
    try {
      const [ov, del, nr, ord] = await Promise.all([
        api.get('/api/admin/overview'),
        api.get('/api/admin/delayed-orders'),
        api.get('/api/riders/nearby?lat=28.6315&lng=77.2167&radiusKm=15&limit=50'),
        api.get('/api/orders?size=50'),
      ]);
      setOverview(ov.data);
      setDelayed(del.data || []);
      setNearbyRiders(nr.data || []);
      setAllOrders(ord.data?.content || []);
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadAll();
    const timer = setInterval(loadAll, 5000);
    return () => clearInterval(timer);
  }, [user?.role]);

  const statusEntries = overview ? Object.entries(overview.orders_by_status || {}) : [];
  const totalOrders = statusEntries.reduce((s, [, v]) => s + Number(v), 0) || 1;
  const isUp = health?.status === 'UP';

  const services = [
    { name: 'Spring Boot API', icon: Server, ok: isUp },
    { name: 'MySQL / MariaDB', icon: Database, ok: health?.components?.db?.status ? health.components.db.status === 'UP' : isUp },
    { name: 'Redis 7 GEO', icon: Layers, ok: health?.components?.redis?.status ? health.components.redis.status === 'UP' : isUp },
    { name: 'RabbitMQ Broker', icon: Radio, ok: health?.components?.rabbit?.status ? health.components.rabbit.status === 'UP' : isUp },
  ];

  const barColors = {
    PLACED: 'from-amber-400 to-amber-500',
    ACCEPTED: 'from-sky-400 to-sky-500',
    READY: 'from-violet-400 to-violet-500',
    PICKED_UP: 'from-indigo-400 to-indigo-500',
    DELIVERED: 'from-emerald-400 to-emerald-500',
    CANCELLED: 'from-slate-500 to-slate-600',
  };

  return (
    <AdminShell>
      <div className="space-y-6 animate-fade-up">
        <WrongPortalNotice requiredRole="ADMIN" portalName="Admin Ops Command" dark />
        {/* Top Bar */}
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <div className="flex items-center gap-2 mb-1">
              <span className="text-[11px] font-bold uppercase tracking-[0.18em] text-sky-400">
                Operations Telemetry
              </span>
              {lastSyncedAt && (
                <span className="text-[11px] font-mono text-slate-500">
                  • Updated {lastSyncedAt}
                </span>
              )}
            </div>
            <h1 className="text-3xl font-extrabold tracking-tight text-white">Reliability Command</h1>
            <p className="text-sm text-slate-400 mt-1">
              Infrastructure health, Redis GEO fleet density, transactional outbox backlog &amp; SLA delays.
            </p>
          </div>
          <button
            onClick={loadAll}
            className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-white/[0.06] hover:bg-white/[0.1] border border-white/[0.1] text-xs font-bold text-slate-100 transition-colors"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} /> Refresh
          </button>
        </div>

        {/* Service Health Matrix */}
        <div className="rounded-2xl bg-[#0e1320]/90 border border-white/[0.08] p-5 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-3">
              <div
                className={`w-10 h-10 rounded-xl flex items-center justify-center border ${
                  isUp
                    ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/25'
                    : 'bg-rose-500/10 text-rose-400 border-rose-500/25'
                }`}
              >
                <Activity className="w-5 h-5" />
              </div>
              <div>
                <div className="text-sm font-bold text-white">Core Platform Health</div>
                <div className="text-xs text-slate-400">Live probe from /actuator/health</div>
              </div>
            </div>
            <span
              className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-[11px] font-mono font-bold border ${
                isUp
                  ? 'bg-emerald-500/10 text-emerald-300 border-emerald-500/25'
                  : 'bg-rose-500/10 text-rose-300 border-rose-500/25'
              }`}
            >
              <span className={`w-1.5 h-1.5 rounded-full ${isUp ? 'bg-emerald-400 animate-pulse' : 'bg-rose-400'}`} />
              {isUp ? 'ALL SYSTEMS OPERATIONAL' : 'DEGRADED'}
            </span>
          </div>

          <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
            {services.map((svc) => {
              const Icon = svc.icon;
              return (
                <div
                  key={svc.name}
                  className="rounded-xl bg-white/[0.03] border border-white/[0.06] px-3.5 py-2.5 flex items-center justify-between gap-2"
                >
                  <div className="flex items-center gap-2 min-w-0">
                    <Icon className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                    <span className="text-xs font-semibold text-slate-200 truncate">{svc.name}</span>
                  </div>
                  {svc.ok ? (
                    <CheckCircle2 className="w-3.5 h-3.5 text-emerald-400 shrink-0" />
                  ) : (
                    <XCircle className="w-3.5 h-3.5 text-rose-400 shrink-0" />
                  )}
                </div>
              );
            })}
          </div>
        </div>

        {user?.role !== 'ADMIN' ? (
          <div className="max-w-lg mx-auto my-8 rounded-3xl bg-[#0e1320]/95 border border-white/[0.08] p-10 text-center space-y-4 animate-scale-in">
            <div className="w-14 h-14 rounded-2xl bg-sky-500/10 border border-sky-500/25 text-sky-400 flex items-center justify-center mx-auto">
              <Shield className="w-7 h-7" />
            </div>
            <h2 className="text-xl font-extrabold text-white tracking-tight">Admin Clearance Required</h2>
            <p className="text-sm text-slate-400 leading-relaxed">
              Fleet telemetry, outbox queue lag, and delayed order monitors are strictly guarded by
              server-side <span className="font-mono text-sky-300 bg-sky-500/10 px-1.5 py-0.5 rounded">ROLE_ADMIN</span> RBAC.
            </p>
            <div className="pt-2">
              <Link
                to="/auth?role=ADMIN&redirect=/admin"
                className="inline-block px-6 py-3 rounded-xl bg-sky-500 hover:bg-sky-400 text-slate-950 text-xs font-extrabold transition-colors"
              >
                Authenticate as Admin
              </Link>
            </div>
          </div>
        ) : (
          <>
            {/* KPI Hairline Grid */}
            <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
              {[
                { label: 'Online GEO Riders', value: overview?.online_geo_riders ?? '—', hint: 'Within 15 km', icon: Users, color: 'text-emerald-400', ring: 'bg-emerald-500/10 border-emerald-500/20' },
                { label: 'Delayed Orders', value: overview?.delayed_orders_count ?? '—', hint: 'SLA threshold breach', icon: AlertTriangle, color: 'text-amber-400', ring: 'bg-amber-500/10 border-amber-500/20' },
                { label: 'Pending Outbox', value: overview?.pending_outbox_events ?? '—', hint: 'Unrelayed DB events', icon: Activity, color: 'text-sky-400', ring: 'bg-sky-500/10 border-sky-500/20' },
                { label: 'Active SSE Streams', value: overview?.active_sse_connections ?? '—', hint: 'Open live trackers', icon: Radio, color: 'text-indigo-400', ring: 'bg-indigo-500/10 border-indigo-500/20' },
              ].map((kpi) => {
                const Icon = kpi.icon;
                return (
                  <div
                    key={kpi.label}
                    className="rounded-2xl bg-[#0e1320]/90 border border-white/[0.08] p-5 hover:border-white/[0.16] transition-colors"
                  >
                    <div className="flex items-center justify-between mb-3">
                      <span className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
                        {kpi.label}
                      </span>
                      <div className={`w-8 h-8 rounded-lg border flex items-center justify-center ${kpi.ring}`}>
                        <Icon className={`w-4 h-4 ${kpi.color}`} />
                      </div>
                    </div>
                    <div className="text-3xl font-extrabold font-mono tabular text-white">{kpi.value}</div>
                    <div className="text-[11px] text-slate-500 mt-1">{kpi.hint}</div>
                  </div>
                );
              })}
            </div>

            {/* Lifecycle + Fleet Map */}
            <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
              <div className="lg:col-span-5 rounded-2xl bg-[#0e1320]/90 border border-white/[0.08] p-6 space-y-5">
                <div className="flex items-center justify-between">
                  <h2 className="text-sm font-bold text-white uppercase tracking-wider">
                    Order Lifecycle
                  </h2>
                  <span className="text-xs font-mono text-slate-400 tabular">
                    {statusEntries.reduce((s, [, v]) => s + Number(v), 0)} total
                  </span>
                </div>

                {statusEntries.length === 0 ? (
                  <p className="text-xs text-slate-500 py-8 text-center">No order telemetry recorded yet.</p>
                ) : (
                  <div className="space-y-4">
                    {statusEntries.map(([st, count]) => {
                      const pct = Math.round((Number(count) / totalOrders) * 100);
                      const gradient = barColors[st] || 'from-sky-500 to-indigo-500';
                      return (
                        <div key={st} className="space-y-1.5">
                          <div className="flex justify-between text-xs">
                            <span className="font-semibold text-slate-300">{st}</span>
                            <span className="font-mono tabular text-white">
                              {count} <span className="text-slate-500">({pct}%)</span>
                            </span>
                          </div>
                          <div className="w-full h-2 rounded-full bg-white/[0.06] overflow-hidden">
                            <div
                              className={`h-full bg-gradient-to-r ${gradient} rounded-full transition-all duration-700`}
                              style={{ width: `${Math.max(pct, Number(count) > 0 ? 4 : 0)}%` }}
                            />
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>

              <div className="lg:col-span-7 rounded-2xl bg-[#0e1320]/90 border border-white/[0.08] p-6 space-y-4">
                <div className="flex items-center justify-between">
                  <h2 className="text-sm font-bold text-white uppercase tracking-wider">
                    Live Fleet Density (Redis GEO)
                  </h2>
                  <span className="inline-flex items-center gap-1.5 text-[11px] font-mono text-emerald-300 bg-emerald-500/10 border border-emerald-500/20 px-2.5 py-0.5 rounded-full">
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" />
                    {nearbyRiders.length} online
                  </span>
                </div>
                <div className="rounded-xl overflow-hidden border border-white/[0.08]">
                  <LiveMap
                    theme="dark"
                    defaultShowRadius
                    riders={nearbyRiders.map((r) => ({
                      lat: r.lat,
                      lng: r.lng,
                      label: `Rider ${shortId(r.rider_id)} (${r.distance_km.toFixed(1)} km)`,
                    }))}
                    height="290px"
                  />
                </div>
              </div>
            </div>

            {/* Live Orders Feed Table */}
            <div className="rounded-2xl bg-[#0e1320]/90 border border-white/[0.08] overflow-hidden">
              <div className="px-6 py-4 border-b border-white/[0.06] flex items-center justify-between">
                <div>
                  <h2 className="text-sm font-bold text-white uppercase tracking-wider">
                    Live Orders Feed
                  </h2>
                  <p className="text-[11px] text-slate-400 mt-0.5">
                    Auto-refreshes every 5s across all restaurants &amp; riders
                  </p>
                </div>
                <span className="text-xs font-mono text-sky-300 bg-sky-500/10 border border-sky-500/20 px-2.5 py-0.5 rounded-full tabular">
                  {allOrders.length} orders
                </span>
              </div>

              {allOrders.length === 0 ? (
                <div className="px-6 py-8 text-center text-xs text-slate-400">
                  No orders in the system yet.
                </div>
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full text-sm">
                    <thead>
                      <tr className="text-left text-[11px] font-bold uppercase tracking-wider text-slate-400 border-b border-white/[0.06] bg-white/[0.02]">
                        <th className="py-3 pl-6 pr-4">Order</th>
                        <th className="py-3 pr-4">Restaurant</th>
                        <th className="py-3 pr-4">Total</th>
                        <th className="py-3 pr-4">Payment</th>
                        <th className="py-3 pr-4">Status</th>
                        <th className="py-3 pr-4">Rider</th>
                        <th className="py-3 pr-6">Time</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-white/[0.05]">
                      {allOrders.map((o) => (
                        <tr key={o.id} className="hover:bg-white/[0.03] transition-colors">
                          <td className="py-3 pl-6 pr-4 font-mono text-xs text-slate-200">
                            #{formatOrderCode(o.id)}
                          </td>
                          <td className="py-3 pr-4 text-xs font-semibold text-white">
                            {o.restaurant_name}
                          </td>
                          <td className="py-3 pr-4 font-mono tabular text-xs text-slate-200">
                            {formatCurrency(o.total_amount)}
                          </td>
                          <td className="py-3 pr-4">
                            <StatusBadge value={o.payment_status} />
                          </td>
                          <td className="py-3 pr-4">
                            <StatusBadge value={o.status} />
                          </td>
                          <td className="py-3 pr-4 font-mono text-xs text-slate-300">
                            {o.assigned_rider_id ? `#${shortId(o.assigned_rider_id)}` : '—'}
                          </td>
                          <td className="py-3 pr-6 font-mono text-[11px] text-slate-500">
                            {o.created_at ? new Date(o.created_at).toLocaleTimeString() : '—'}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>

            {/* SLA Delayed Orders Table */}
            <div className="rounded-2xl bg-[#0e1320]/90 border border-white/[0.08] overflow-hidden">
              <div className="px-6 py-4 border-b border-white/[0.06] flex items-center justify-between">
                <h2 className="text-sm font-bold text-white uppercase tracking-wider">
                  SLA Delayed Orders Monitor
                </h2>
                <span className="text-xs font-mono text-slate-400 tabular">
                  {delayed.length} flagged
                </span>
              </div>

              {delayed.length === 0 ? (
                <div className="px-6 py-10 text-center space-y-1">
                  <CheckCircle2 className="w-5 h-5 text-emerald-400 mx-auto" />
                  <p className="text-sm font-semibold text-slate-200">All orders inside SLA targets</p>
                  <p className="text-xs text-slate-500">Delayed orders will surface automatically for triage.</p>
                </div>
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full text-sm">
                    <thead>
                      <tr className="text-left text-[11px] font-bold uppercase tracking-wider text-slate-400 border-b border-white/[0.06] bg-white/[0.02]">
                        <th className="py-3 pl-6 pr-4">Order</th>
                        <th className="py-3 pr-4">Status</th>
                        <th className="py-3 pr-4">Category</th>
                        <th className="py-3 pr-4">Attempts</th>
                        <th className="py-3 pr-6">Reason</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-white/[0.05]">
                      {delayed.map((d) => (
                        <tr key={d.order_id} className="hover:bg-white/[0.03] transition-colors">
                          <td className="py-3.5 pl-6 pr-4 font-mono text-xs text-slate-200">
                            #{formatOrderCode(d.order_id)}
                          </td>
                          <td className="py-3.5 pr-4"><StatusBadge value={d.status} /></td>
                          <td className="py-3.5 pr-4"><StatusBadge value={d.delay_category} /></td>
                          <td className="py-3.5 pr-4 font-mono tabular text-xs text-slate-300">
                            {d.dispatch_attempts}
                          </td>
                          <td className="py-3.5 pr-6 text-xs text-slate-400">{d.reason}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </>
        )}
      </div>
    </AdminShell>
  );
}
