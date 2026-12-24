import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  RefreshCw,
  ChefHat,
  PackageCheck,
  Bike,
  Plus,
  Zap,
  X,
  Clock,
  Receipt,
  CheckCircle2,
  Sparkles,
  UtensilsCrossed,
  Pencil,
  Trash2,
  Power,
  Image as ImageIcon,
} from 'lucide-react';
import { api, DEMO_MODE_ENABLED, getApiError, formatCurrency, formatOrderCode, shortId } from '../api/client';
import { useAuthStore } from '../store/useAuthStore';
import { useToastStore } from '../store/useToastStore';
import { KitchenShell } from '../components/shells/KitchenShell';
import { StatusBadge } from '../components/StatusBadge';
import { WrongPortalNotice } from '../components/WrongPortalNotice';
import { FOOD_IMAGES, getDishImage, handleImgError } from '../utils/media';

const CATEGORIES = ['Starters', 'Mains', 'Breads', 'Rice & Biryani', 'Desserts', 'Beverages', 'Snacks'];
const PHOTO_PRESETS = [
  { label: 'Biryani', url: FOOD_IMAGES.hyderabadiBiryani },
  { label: 'Paneer', url: FOOD_IMAGES.paneer },
  { label: 'Curry', url: FOOD_IMAGES.curry },
  { label: 'Chicken', url: FOOD_IMAGES.butterChicken },
  { label: 'Pizza', url: FOOD_IMAGES.pizza },
  { label: 'Dessert', url: FOOD_IMAGES.dessert },
  { label: 'Drink', url: FOOD_IMAGES.beverage },
];

function formatElapsed(isoString) {
  if (!isoString) return 'Just now';
  const diffSec = Math.max(0, Math.floor((Date.now() - new Date(isoString).getTime()) / 1000));
  if (diffSec < 60) return `${diffSec}s ago`;
  const min = Math.floor(diffSec / 60);
  if (min < 60) return `${min}m ago`;
  const hr = Math.floor(min / 60);
  return `${hr}h ${min % 60}m ago`;
}

const EMPTY_DISH = {
  name: '',
  price: '299',
  category: 'Mains',
  description: '',
  imageUrl: '',
  available: true,
};

export function RestaurantDashboard() {
  const { user, setSession, sandbox, setSandbox } = useAuthStore();
  const pushToast = useToastStore((s) => s.push);

  const [tab, setTab] = useState('orders'); // orders | menu
  const [kitchenName, setKitchenName] = useState('');
  const [orders, setOrders] = useState([]);
  const [menuItems, setMenuItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [menuLoading, setMenuLoading] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [editingItem, setEditingItem] = useState(null);
  const [dishForm, setDishForm] = useState(EMPTY_DISH);
  const [savingDish, setSavingDish] = useState(false);
  const [demoLoading, setDemoLoading] = useState(false);
  const [updatingId, setUpdatingId] = useState(null);
  const [lastSyncedAt, setLastSyncedAt] = useState(null);

  async function loadOrders() {
    if (user?.role !== 'RESTAURANT') return;
    setLoading(true);
    try {
      const { data } = await api.get('/api/orders?size=50');
      setOrders(data.content || []);
      setLastSyncedAt(new Date().toLocaleTimeString());
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setLoading(false);
    }
  }

  async function loadMenu() {
    if (user?.role !== 'RESTAURANT') return;
    setMenuLoading(true);
    try {
      const { data } = await api.get(`/api/restaurants/${user.actorId}/menu?includeUnavailable=true`);
      setMenuItems(data || []);
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setMenuLoading(false);
    }
  }

  useEffect(() => {
    loadOrders();
    loadMenu();
    if (user?.role === 'RESTAURANT') {
      api.get(`/api/restaurants/${user.actorId}`).then((r) => setKitchenName(r.data?.name || '')).catch(() => {});
    }
    const timer = setInterval(loadOrders, 4000);
    return () => clearInterval(timer);
  }, [user?.actorId]);

  async function startDemoKitchen() {
    setDemoLoading(true);
    try {
      let rest = sandbox?.restaurant;
      if (!rest) {
        const { data } = await api.post('/api/eval/actors', {
          riders: 2,
          restaurants: 1,
          customers: 1,
          near: { lat: 28.6315, lng: 77.2167 },
          rider_capacity: 2,
        });
        rest = data.restaurants[0];
        setSandbox({ ...sandbox, restaurant: rest, customer: data.customers[0], riders: data.riders });
      }
      setSession({
        accessToken: rest.token,
        refreshToken: null,
        user: { userId: rest.id, actorId: rest.id, email: 'kitchen@tomato.live', role: 'RESTAURANT' },
      });
      pushToast('Connected to Demo Kitchen Display!', 'success');
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setDemoLoading(false);
    }
  }

  async function updateStatus(orderId, status) {
    setUpdatingId(orderId);
    try {
      await api.post(`/api/orders/${orderId}/status`, { status });
      pushToast(
        status === 'READY'
          ? 'Marked READY — rider dispatch triggered asynchronously!'
          : `Order updated to ${status}`,
        'success'
      );
      await loadOrders();
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setUpdatingId(null);
    }
  }

  function openAddDrawer() {
    setEditingItem(null);
    setDishForm(EMPTY_DISH);
    setDrawerOpen(true);
  }

  function openEditDrawer(item) {
    setEditingItem(item);
    setDishForm({
      name: item.name || '',
      price: String(item.price ?? ''),
      category: item.category || 'Mains',
      description: item.description || '',
      imageUrl: item.image_url || '',
      available: item.is_available !== false,
    });
    setDrawerOpen(true);
  }

  async function submitDish(e) {
    e.preventDefault();
    setSavingDish(true);
    try {
      const payload = {
        name: dishForm.name.trim(),
        price: Number(dishForm.price),
        category: dishForm.category,
        description: dishForm.description.trim(),
        imageUrl: dishForm.imageUrl.trim() || null,
        available: dishForm.available,
      };
      if (editingItem) {
        await api.put(`/api/restaurants/${user.actorId}/menu/${editingItem.id}`, payload);
        pushToast('Dish updated live on Customer menu!', 'success');
      } else {
        await api.post(`/api/restaurants/${user.actorId}/menu`, payload);
        pushToast('New dish published live to Customer menu!', 'success');
      }
      setDrawerOpen(false);
      await loadMenu();
    } catch (err) {
      pushToast(getApiError(err, 'Could not save dish. If editing, restart backend JAR once.'), 'error');
    } finally {
      setSavingDish(false);
    }
  }

  async function toggleDishAvailability(item) {
    try {
      const next = !item.is_available;
      await api.patch(`/api/restaurants/${user.actorId}/menu/${item.id}/availability`, {
        available: next,
      });
      pushToast(next ? `${item.name} marked In Stock` : `${item.name} marked Sold Out`, 'info');
      await loadMenu();
    } catch (err) {
      pushToast(getApiError(err, 'Restart backend JAR to enable availability toggle.'), 'error');
    }
  }

  async function deleteDish(item) {
    try {
      const { data } = await api.delete(`/api/restaurants/${user.actorId}/menu/${item.id}`);
      pushToast(
        data?.status === 'archived_unavailable'
          ? `${item.name} has past orders — marked Sold Out.`
          : `${item.name} deleted from menu.`,
        'info'
      );
      await loadMenu();
    } catch (err) {
      pushToast(getApiError(err, 'Restart backend JAR to enable dish deletion.'), 'error');
    }
  }

  const incoming = orders.filter((o) => o.status === 'PLACED' || o.status === 'ACCEPTED');
  const ready = orders.filter((o) => o.status === 'READY');
  const dispatched = orders.filter((o) => o.status === 'PICKED_UP' || o.status === 'DELIVERED');

  const columns = [
    {
      title: 'In Kitchen',
      subtitle: 'Incoming & preparing tickets',
      icon: ChefHat,
      topStrip: 'bg-amber-500',
      iconBox: 'bg-amber-50 text-amber-700 border-amber-200/80',
      countBadge: 'bg-amber-100 text-amber-900',
      items: incoming,
      empty: 'All caught up — no pending tickets on the line.',
    },
    {
      title: 'Ready for Pickup',
      subtitle: 'Awaiting rider collection',
      icon: PackageCheck,
      topStrip: 'bg-violet-500',
      iconBox: 'bg-violet-50 text-violet-700 border-violet-200/80',
      countBadge: 'bg-violet-100 text-violet-900',
      items: ready,
      empty: 'No sealed bags waiting on the counter.',
    },
    {
      title: 'Dispatched & Done',
      subtitle: 'Picked up or delivered',
      icon: Bike,
      topStrip: 'bg-emerald-500',
      iconBox: 'bg-emerald-50 text-emerald-700 border-emerald-200/80',
      countBadge: 'bg-emerald-100 text-emerald-900',
      items: dispatched,
      empty: 'Completed pickups will appear here.',
    },
  ];

  const kpis = [
    { label: 'In Kitchen', value: incoming.length, accent: 'text-amber-600', dot: 'bg-amber-500', icon: ChefHat },
    { label: 'Ready for Pickup', value: ready.length, accent: 'text-violet-600', dot: 'bg-violet-500', icon: PackageCheck },
    { label: 'Dispatched / Done', value: dispatched.length, accent: 'text-emerald-600', dot: 'bg-emerald-500', icon: CheckCircle2 },
    { label: 'Live Menu Items', value: menuItems.filter((m) => m.is_available).length, accent: 'text-ink', dot: 'bg-zinc-900', icon: UtensilsCrossed },
  ];

  return (
    <KitchenShell>
      <WrongPortalNotice requiredRole="RESTAURANT" portalName="Kitchen Partner Portal" />
      {user?.role !== 'RESTAURANT' ? (
        <div className="max-w-4xl mx-auto my-8 card-editorial rounded-[2rem] overflow-hidden grid grid-cols-1 md:grid-cols-12 animate-scale-in">
          <div className="md:col-span-5 relative bg-zinc-950 min-h-[220px]">
            <img src={FOOD_IMAGES.butterChicken} alt="Kitchen pass" onError={handleImgError} className="w-full h-full object-cover opacity-55" />
            <div className="absolute inset-0 bg-gradient-to-t from-zinc-950 via-zinc-950/50 to-transparent" />
            <div className="absolute bottom-6 left-6 right-6 text-white space-y-1.5">
              <div className="inline-flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-[0.18em] text-amber-400">
                <Sparkles className="w-3 h-3" /> Partner KDS
              </div>
              <p className="text-lg font-extrabold leading-snug">Manage real dishes &amp; live orders.</p>
            </div>
          </div>

          <div className="md:col-span-7 p-8 sm:p-10 flex flex-col justify-center space-y-5">
            <div className="w-12 h-12 rounded-2xl bg-gradient-to-br from-amber-400 to-orange-500 text-zinc-950 flex items-center justify-center shadow-md">
              <ChefHat className="w-6 h-6" />
            </div>
            <div>
              <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight text-ink">Kitchen Display System</h1>
              <p className="text-sm text-stone-500 mt-1.5 leading-relaxed">
                Feed your own live menu items, manage stock availability, accept orders, and trigger asynchronous rider dispatch.
              </p>
            </div>
            <div className="space-y-2.5 pt-2">
              {DEMO_MODE_ENABLED && (
                <button
                  onClick={startDemoKitchen}
                  disabled={demoLoading}
                  className="w-full inline-flex items-center justify-center gap-2 py-3.5 rounded-2xl bg-zinc-950 hover:bg-zinc-800 text-amber-400 font-bold text-sm transition-all active:scale-95"
                >
                  <Zap className="w-4 h-4" />
                  {demoLoading ? 'Opening Kitchen…' : sandbox?.restaurant ? 'Enter Existing Demo Kitchen' : 'Launch Demo Kitchen'}
                </button>
              )}
              <Link
                to="/auth?role=RESTAURANT&redirect=/restaurant"
                className="block w-full text-center py-3 rounded-2xl bg-stone-100 hover:bg-stone-200 text-ink font-semibold text-sm transition-colors"
              >
                Partner Sign In / Register
              </Link>
            </div>
          </div>
        </div>
      ) : (
        <div className="space-y-6 animate-fade-up">
          {/* Header */}
          <div className="flex flex-wrap items-end justify-between gap-4">
            <div>
              <div className="flex items-center gap-2 mb-1">
                <span className="text-[11px] font-bold uppercase tracking-[0.18em] text-amber-600">
                  Partner Console
                </span>
                {lastSyncedAt && (
                  <span className="text-[11px] font-mono text-stone-400">• Synced {lastSyncedAt}</span>
                )}
              </div>
              <h1 className="text-3xl font-extrabold tracking-tight text-ink">
                {tab === 'orders' ? (kitchenName ? `${kitchenName} — Kitchen Board` : 'Kitchen Board') : (kitchenName ? `${kitchenName} — Menu Studio` : 'Menu Studio')}
              </h1>
              <p className="text-sm text-stone-500 mt-1">
                <span className="font-mono text-xs text-stone-600 bg-stone-100 px-2 py-0.5 rounded-md mr-2">{user?.email}</span>
                {tab === 'orders'
                  ? 'Auto-refreshes every 4s. Marking READY dispatches the nearest rider automatically.'
                  : 'Add, edit, toggle stock, or remove dishes — changes reflect live on Customer Portal.'}
              </p>
            </div>

            <div className="flex items-center gap-2.5">
              <div className="inline-flex bg-stone-200/70 p-1 rounded-2xl">
                <button
                  onClick={() => setTab('orders')}
                  className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-extrabold transition-all ${
                    tab === 'orders' ? 'bg-white text-ink shadow-sm' : 'text-stone-600 hover:text-ink'
                  }`}
                >
                  <Receipt className="w-3.5 h-3.5" /> Orders ({orders.length})
                </button>
                <button
                  onClick={() => {
                    setTab('menu');
                    loadMenu();
                  }}
                  className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-extrabold transition-all ${
                    tab === 'menu' ? 'bg-white text-ink shadow-sm' : 'text-stone-600 hover:text-ink'
                  }`}
                >
                  <UtensilsCrossed className="w-3.5 h-3.5" /> Menu ({menuItems.length})
                </button>
              </div>

              <button
                onClick={openAddDrawer}
                className="inline-flex items-center gap-2 px-4 py-2.5 rounded-2xl bg-zinc-950 hover:bg-zinc-800 text-amber-400 text-xs font-bold shadow-sm transition-all active:scale-95"
              >
                <Plus className="w-4 h-4" /> Add Dish
              </button>
              <button
                onClick={() => {
                  loadOrders();
                  loadMenu();
                }}
                title="Refresh"
                className="p-2.5 rounded-2xl bg-white border border-stone-200 hover:bg-stone-50 text-stone-600 transition-colors"
              >
                <RefreshCw className={`w-4 h-4 ${loading || menuLoading ? 'animate-spin' : ''}`} />
              </button>
            </div>
          </div>

          {/* KPI Strip */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            {kpis.map((k) => {
              const Icon = k.icon;
              return (
                <div key={k.label} className="card-editorial rounded-2xl p-4 sm:p-5 flex items-center justify-between gap-3">
                  <div>
                    <div className="flex items-center gap-1.5 text-[11px] font-bold uppercase tracking-wider text-stone-500">
                      <span className={`w-1.5 h-1.5 rounded-full ${k.dot}`} />
                      {k.label}
                    </div>
                    <div className={`text-3xl font-extrabold font-mono tabular mt-1 ${k.accent}`}>{k.value}</div>
                  </div>
                  <div className="w-10 h-10 rounded-xl bg-stone-100 text-stone-600 flex items-center justify-center shrink-0">
                    <Icon className="w-5 h-5" />
                  </div>
                </div>
              );
            })}
          </div>

          {tab === 'orders' ? (
            <div className="grid grid-cols-1 lg:grid-cols-3 gap-5 items-start">
              {columns.map((col, idx) => {
                const Icon = col.icon;
                return (
                  <div
                    key={col.title}
                    className={`animate-fade-up delay-${(idx + 1) * 75} rounded-3xl overflow-hidden bg-white/80 border border-stone-200/80 shadow-card min-h-[420px] flex flex-col`}
                  >
                    <div className={`h-1.5 w-full ${col.topStrip}`} />
                    <div className="p-4 border-b border-stone-100 flex items-center justify-between gap-2 bg-white">
                      <div className="flex items-center gap-2.5">
                        <div className={`w-9 h-9 rounded-xl border flex items-center justify-center ${col.iconBox}`}>
                          <Icon className="w-4 h-4" />
                        </div>
                        <div>
                          <h2 className="text-sm font-extrabold text-ink leading-tight">{col.title}</h2>
                          <p className="text-[11px] text-stone-400">{col.subtitle}</p>
                        </div>
                      </div>
                      <span className={`text-xs font-mono font-bold tabular px-2.5 py-1 rounded-full ${col.countBadge}`}>
                        {col.items.length}
                      </span>
                    </div>

                    <div className="p-3.5 space-y-3 flex-1">
                      {col.items.length === 0 ? (
                        <div className="rounded-2xl border border-dashed border-stone-200 bg-stone-50/60 p-8 text-center text-xs text-stone-400 space-y-1">
                          <div>{col.empty}</div>
                          {col.title === 'In Kitchen' && (
                            <div className="text-[11px]">Showing tickets specifically for this kitchen account.</div>
                          )}
                        </div>
                      ) : (
                        col.items.map((o) => (
                          <div key={o.id} className="bg-white rounded-2xl border border-stone-200/90 shadow-sm hover:shadow-md transition-all p-4 space-y-3 animate-scale-in">
                            <div className="flex items-start justify-between gap-2">
                              <div>
                                <div className="flex items-center gap-2">
                                  <span className="text-[11px] font-mono font-bold text-zinc-900 bg-stone-100 px-2 py-0.5 rounded-md">
                                    #{formatOrderCode(o.id)}
                                  </span>
                                  <span className="inline-flex items-center gap-1 text-[11px] text-stone-400 font-medium">
                                    <Clock className="w-3 h-3" /> {formatElapsed(o.created_at || o.updated_at)}
                                  </span>
                                </div>
                                <div className="text-xl font-extrabold font-mono tabular text-ink mt-1.5">
                                  {formatCurrency(o.total_amount)}
                                </div>
                              </div>
                              <StatusBadge value={o.status} />
                            </div>

                            <ul className="text-xs text-stone-700 space-y-2 border-t border-dashed border-stone-200 pt-3">
                              {(o.items || []).map((it) => (
                                <li key={it.id} className="flex items-center justify-between gap-2">
                                  <div className="flex items-center gap-2 min-w-0">
                                    <span className="inline-flex items-center justify-center min-w-[24px] h-5 px-1.5 rounded-md bg-zinc-950 text-amber-400 font-mono font-bold text-[11px]">
                                      {it.quantity}×
                                    </span>
                                    <span className="font-semibold truncate">{it.name}</span>
                                  </div>
                                  <span className="font-mono tabular text-stone-400 shrink-0">
                                    {formatCurrency(it.line_total)}
                                  </span>
                                </li>
                              ))}
                            </ul>

                            {o.assigned_rider_id && (
                              <div className="flex items-center gap-2 text-[11px] font-semibold text-emerald-800 bg-emerald-50 border border-emerald-200 rounded-xl px-3 py-2 font-mono">
                                <Bike className="w-3.5 h-3.5 shrink-0" />
                                Rider Assigned: #{shortId(o.assigned_rider_id)}
                              </div>
                            )}

                            {o.status === 'PLACED' && o.payment_status !== 'SUCCEEDED' && (
                              <div className="w-full py-2.5 rounded-xl bg-amber-50 border border-amber-200 text-amber-800 text-center text-xs font-bold">
                                Awaiting Customer Payment
                              </div>
                            )}
                            {o.status === 'PLACED' && o.payment_status === 'SUCCEEDED' && (
                              <button
                                disabled={updatingId === o.id}
                                onClick={() => updateStatus(o.id, 'ACCEPTED')}
                                className="w-full py-2.5 rounded-xl bg-sky-600 hover:bg-sky-700 text-white text-xs font-extrabold transition-all active:scale-95 disabled:opacity-60"
                              >
                                {updatingId === o.id ? 'Updating…' : 'Accept Ticket'}
                              </button>
                            )}
                            {o.status === 'ACCEPTED' && (
                              <button
                                disabled={updatingId === o.id}
                                onClick={() => updateStatus(o.id, 'READY')}
                                className="w-full py-2.5 rounded-xl bg-amber-500 hover:bg-amber-400 text-zinc-950 text-xs font-extrabold transition-all active:scale-95 shadow-sm disabled:opacity-60"
                              >
                                {updatingId === o.id ? 'Dispatching…' : 'Mark READY & Dispatch Rider'}
                              </button>
                            )}
                          </div>
                        ))
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          ) : (
            /* Full Real-Data Menu Studio */
            <div className="space-y-4">
              {menuItems.length === 0 ? (
                <div className="card-editorial rounded-3xl p-12 text-center space-y-3">
                  <UtensilsCrossed className="w-8 h-8 text-stone-300 mx-auto" />
                  <h3 className="text-lg font-extrabold text-ink">Your menu is empty</h3>
                  <p className="text-sm text-stone-500 max-w-sm mx-auto">
                    Click <strong>Add Dish</strong> to feed your real menu items, prices, photos, and descriptions.
                  </p>
                  <button
                    onClick={openAddDrawer}
                    className="inline-flex items-center gap-1.5 px-5 py-2.5 rounded-2xl bg-amber-500 text-zinc-950 text-xs font-extrabold"
                  >
                    <Plus className="w-4 h-4" /> Add First Dish
                  </button>
                </div>
              ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
                  {menuItems.map((item) => (
                    <div
                      key={item.id}
                      className={`card-editorial rounded-3xl overflow-hidden flex flex-col transition-all ${
                        item.is_available ? '' : 'opacity-70 grayscale-[35%]'
                      }`}
                    >
                      <div className="relative h-36 bg-stone-200">
                        <img src={getDishImage(item)} alt={item.name} onError={handleImgError} className="w-full h-full object-cover" />
                        <span
                          className={`absolute top-2.5 left-2.5 text-[10px] font-extrabold uppercase px-2.5 py-0.5 rounded-full ${
                            item.is_available ? 'bg-emerald-600 text-white' : 'bg-zinc-900 text-amber-300'
                          }`}
                        >
                          {item.is_available ? 'In Stock' : 'Sold Out'}
                        </span>
                        <span className="absolute top-2.5 right-2.5 text-[10px] font-bold bg-black/55 backdrop-blur-sm text-white px-2 py-0.5 rounded-full">
                          {item.category || 'Mains'}
                        </span>
                      </div>
                      <div className="p-4 flex-1 flex flex-col justify-between gap-3">
                        <div>
                          <div className="flex items-start justify-between gap-2">
                            <h3 className="font-extrabold text-sm text-ink">{item.name}</h3>
                            <span className="font-mono font-extrabold text-sm tabular text-ink shrink-0">
                              {formatCurrency(item.price)}
                            </span>
                          </div>
                          <p className="text-xs text-stone-500 mt-1 line-clamp-2">
                            {item.description || 'No description added yet.'}
                          </p>
                        </div>

                        <div className="grid grid-cols-3 gap-2 pt-2 border-t border-stone-100">
                          <button
                            onClick={() => toggleDishAvailability(item)}
                            className={`inline-flex items-center justify-center gap-1 py-2 rounded-xl text-[11px] font-bold border transition-colors ${
                              item.is_available
                                ? 'bg-stone-50 hover:bg-amber-50 text-stone-700 border-stone-200'
                                : 'bg-emerald-50 hover:bg-emerald-100 text-emerald-800 border-emerald-200'
                            }`}
                          >
                            <Power className="w-3 h-3" /> {item.is_available ? 'Pause' : 'Enable'}
                          </button>
                          <button
                            onClick={() => openEditDrawer(item)}
                            className="inline-flex items-center justify-center gap-1 py-2 rounded-xl bg-stone-50 hover:bg-sky-50 text-stone-700 hover:text-sky-700 border border-stone-200 text-[11px] font-bold"
                          >
                            <Pencil className="w-3 h-3" /> Edit
                          </button>
                          <button
                            onClick={() => deleteDish(item)}
                            className="inline-flex items-center justify-center gap-1 py-2 rounded-xl bg-stone-50 hover:bg-rose-50 text-stone-700 hover:text-rose-700 border border-stone-200 text-[11px] font-bold"
                          >
                            <Trash2 className="w-3 h-3" /> Delete
                          </button>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {/* Add / Edit Dish Slide-Over Drawer */}
      {drawerOpen && (
        <div className="fixed inset-0 z-50 flex justify-end bg-black/50 backdrop-blur-sm animate-fade-in">
          <div className="w-full max-w-md bg-white h-full shadow-2xl p-6 flex flex-col justify-between animate-slide-up overflow-y-auto">
            <div className="space-y-5">
              <div className="flex items-center justify-between pb-4 border-b border-stone-100">
                <div>
                  <span className="text-[10px] font-bold uppercase tracking-[0.18em] text-amber-600">
                    Menu Studio
                  </span>
                  <h2 className="text-xl font-extrabold text-ink">
                    {editingItem ? 'Edit Dish' : 'Add Real Dish'}
                  </h2>
                </div>
                <button onClick={() => setDrawerOpen(false)} className="p-2 rounded-xl hover:bg-stone-100 text-stone-500">
                  <X className="w-5 h-5" />
                </button>
              </div>

              {/* Live Photo Preview */}
              <div className="relative h-36 rounded-2xl overflow-hidden border border-stone-200 bg-stone-100">
                {dishForm.imageUrl ? (
                  <img src={dishForm.imageUrl} alt="Preview" onError={handleImgError} className="w-full h-full object-cover" />
                ) : (
                  <div className="w-full h-full flex flex-col items-center justify-center text-stone-400 gap-1 text-xs">
                    <ImageIcon className="w-6 h-6" />
                    Paste image URL or pick a preset below
                  </div>
                )}
              </div>

              <form id="dish-form" onSubmit={submitDish} className="space-y-4">
                <div>
                  <label className="block text-xs font-bold text-stone-700 mb-1.5">Dish Name</label>
                  <input
                    required
                    value={dishForm.name}
                    onChange={(e) => setDishForm({ ...dishForm, name: e.target.value })}
                    className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-amber-400/50"
                    placeholder="Smoky Paneer Tikka Masala"
                  />
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label className="block text-xs font-bold text-stone-700 mb-1.5">Price (INR)</label>
                    <input
                      required
                      type="number"
                      min="1"
                      step="0.01"
                      value={dishForm.price}
                      onChange={(e) => setDishForm({ ...dishForm, price: e.target.value })}
                      className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm font-mono tabular focus:outline-none focus:ring-2 focus:ring-amber-400/50"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-bold text-stone-700 mb-1.5">Category</label>
                    <select
                      value={dishForm.category}
                      onChange={(e) => setDishForm({ ...dishForm, category: e.target.value })}
                      className="w-full rounded-xl border border-stone-200 px-3 py-2.5 text-sm bg-white focus:outline-none focus:ring-2 focus:ring-amber-400/50"
                    >
                      {CATEGORIES.map((c) => (
                        <option key={c} value={c}>{c}</option>
                      ))}
                    </select>
                  </div>
                </div>

                <div>
                  <label className="block text-xs font-bold text-stone-700 mb-1.5">Description</label>
                  <textarea
                    rows={3}
                    value={dishForm.description}
                    onChange={(e) => setDishForm({ ...dishForm, description: e.target.value })}
                    className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm resize-none focus:outline-none focus:ring-2 focus:ring-amber-400/50"
                    placeholder="Ingredients, spice level, portion size…"
                  />
                </div>

                <div className="space-y-2">
                  <label className="block text-xs font-bold text-stone-700">Photo URL (optional)</label>
                  <input
                    value={dishForm.imageUrl}
                    onChange={(e) => setDishForm({ ...dishForm, imageUrl: e.target.value })}
                    className="w-full rounded-xl border border-stone-200 px-3.5 py-2 text-xs font-mono focus:outline-none focus:ring-2 focus:ring-amber-400/50"
                    placeholder="https://images.unsplash.com/..."
                  />
                  <div className="flex flex-wrap gap-1.5">
                    {PHOTO_PRESETS.map((p) => (
                      <button
                        key={p.label}
                        type="button"
                        onClick={() => setDishForm({ ...dishForm, imageUrl: p.url })}
                        className="px-2.5 py-1 rounded-lg bg-stone-100 hover:bg-amber-100 text-[10px] font-bold text-stone-700"
                      >
                        {p.label}
                      </button>
                    ))}
                  </div>
                </div>

                <button
                  type="button"
                  onClick={() => setDishForm({ ...dishForm, available: !dishForm.available })}
                  className={`w-full py-2.5 rounded-xl border text-xs font-extrabold ${
                    dishForm.available
                      ? 'bg-emerald-50 border-emerald-200 text-emerald-800'
                      : 'bg-stone-100 border-stone-200 text-stone-600'
                  }`}
                >
                  Availability: {dishForm.available ? 'IN STOCK (Visible to Customers)' : 'SOLD OUT (Hidden)'}
                </button>
              </form>
            </div>

            <div className="pt-4 mt-4 border-t border-stone-100 flex items-center gap-3">
              <button
                type="button"
                onClick={() => setDrawerOpen(false)}
                className="flex-1 py-3 rounded-2xl bg-stone-100 hover:bg-stone-200 text-ink text-xs font-bold"
              >
                Cancel
              </button>
              <button
                type="submit"
                form="dish-form"
                disabled={savingDish}
                className="flex-[2] py-3 rounded-2xl bg-amber-500 hover:bg-amber-400 text-zinc-950 text-xs font-extrabold active:scale-95 disabled:opacity-50"
              >
                {savingDish ? 'Saving…' : editingItem ? 'Save Changes' : 'Publish to Live Menu'}
              </button>
            </div>
          </div>
        </div>
      )}
    </KitchenShell>
  );
}
