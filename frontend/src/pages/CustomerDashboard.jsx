import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  MapPin,
  Clock,
  Plus,
  Minus,
  CreditCard,
  Radio,
  Sparkles,
  Search,
  Star,
  X,
  ArrowRight,
  Zap,
  Map as MapIcon,
  Leaf,
  Bike,
  SlidersHorizontal,
  ChevronDown,
  ChevronUp,
  History,
  XCircle,
  AlertTriangle,
  Heart,
  Tag,
  Smartphone,
  Wallet,
  RotateCcw,
  UtensilsCrossed,
} from 'lucide-react';
import {
  api,
  apiUrl,
  DEMO_MODE_ENABLED,
  getApiError,
  formatCurrency,
  formatEta,
  formatOrderCode,
  generateIdempotencyKey,
} from '../api/client';
import { useAuthStore } from '../store/useAuthStore';
import { useCartStore } from '../store/useCartStore';
import { useToastStore } from '../store/useToastStore';
import { CustomerShell } from '../components/shells/CustomerShell';
import { CustomerFooter } from '../components/CustomerFooter';
import { StatusBadge } from '../components/StatusBadge';
import { OrderStepper } from '../components/OrderStepper';
import { LiveMap } from '../components/LiveMap';
import { SupportChat } from '../components/SupportChat';
import { AddressPickerModal } from '../components/AddressPickerModal';
import { DishCustomizeModal } from '../components/DishCustomizeModal';
import { WrongPortalNotice } from '../components/WrongPortalNotice';
import {
  FOOD_IMAGES,
  getDishImage,
  getDishRating,
  getRestaurantMeta,
  haversineKm,
  isLikelyVeg,
  isPlaceholderMenuItem,
  isPlaceholderRestaurant,
  handleImgError,
} from '../utils/media';

const CRAVINGS = [
  { key: 'All', label: 'All', img: FOOD_IMAGES.hero },
  { key: 'Biryani', label: 'Biryani', img: FOOD_IMAGES.hyderabadiBiryani },
  { key: 'Paneer', label: 'Paneer', img: FOOD_IMAGES.paneer },
  { key: 'Curry', label: 'Curry', img: FOOD_IMAGES.curry },
  { key: 'Chicken', label: 'Chicken', img: FOOD_IMAGES.butterChicken },
  { key: 'Pizza', label: 'Pizza', img: FOOD_IMAGES.pizza },
  { key: 'Desserts', label: 'Desserts', img: FOOD_IMAGES.dessert },
];

const COUPONS = {
  TOMATO50: { label: '₹50 OFF on orders above ₹249', minSubtotal: 249, calc: () => 50 },
  SAVE10: { label: '10% OFF up to ₹75', minSubtotal: 150, calc: (sub) => Math.min(75, Math.round(sub * 0.1)) },
};

const PAYMENT_METHODS = [
  { id: 'UPI', label: 'UPI', hint: 'GPay / PhonePe / Paytm', icon: Smartphone },
  { id: 'CARD', label: 'Card', hint: 'Credit / Debit Card', icon: CreditCard },
  { id: 'COD', label: 'Cash on Delivery', hint: 'Pay at doorstep', icon: Wallet },
];

function VegMark({ veg }) {
  return (
    <span
      title={veg ? 'Vegetarian' : 'Non-Vegetarian'}
      className={`inline-flex items-center justify-center w-4 h-4 rounded-[4px] border-[1.5px] shrink-0 ${
        veg ? 'border-emerald-600' : 'border-red-600'
      }`}
    >
      <span className={`w-2 h-2 rounded-full ${veg ? 'bg-emerald-600' : 'bg-red-600'}`} />
    </span>
  );
}

export function CustomerDashboard() {
  const { user, setSession, sandbox, setSandbox } = useAuthStore();
  const {
    restaurantId: cartRestId,
    restaurantName: cartRestName,
    items: cartItemsMap,
    deliveryLocation,
    savedAddresses,
    favouriteIds,
    setDeliveryLocation,
    saveAddress,
    toggleFavourite,
    addOrUpdateItem,
    replaceWithItem,
    clearCart,
  } = useCartStore();
  const pushToast = useToastStore((s) => s.push);

  const ordersSectionRef = useRef(null);
  const kitchensSectionRef = useRef(null);
  const menuSectionRef = useRef(null);
  const eventSourceRef = useRef(null);

  const [restaurants, setRestaurants] = useState([]);
  const [loadingRests, setLoadingRests] = useState(true);
  const [search, setSearch] = useState('');
  const [searchFocused, setSearchFocused] = useState(false);
  const [craving, setCraving] = useState('All');
  const [vegOnly, setVegOnly] = useState(false);
  const [rating45, setRating45] = useState(false);
  const [fastOnly, setFastOnly] = useState(false);
  const [favOnly, setFavOnly] = useState(false);
  const [sortBy, setSortBy] = useState('rating'); // rating | time | cost | distance
  const [showDiscoveryMap, setShowDiscoveryMap] = useState(false);
  const [activeCategory, setActiveCategory] = useState('All');
  const [selectedRest, setSelectedRest] = useState(null);
  const [menu, setMenu] = useState([]);
  const [loadingMenu, setLoadingMenu] = useState(false);

  const [cartOpen, setCartOpen] = useState(false);
  const [chatOpen, setChatOpen] = useState(false);
  const [addressOpen, setAddressOpen] = useState(false);
  const [customizeItem, setCustomizeItem] = useState(null);
  const [pendingCartConflict, setPendingCartConflict] = useState(null);
  const [checkoutIdemKey, setCheckoutIdemKey] = useState(() => generateIdempotencyKey('cust'));

  // Checkout promo & payment method
  const [couponInput, setCouponInput] = useState('');
  const [appliedCoupon, setAppliedCoupon] = useState(null);
  const [paymentMethod, setPaymentMethod] = useState('UPI');

  const [orders, setOrders] = useState([]);
  const [activeOrderId, setActiveOrderId] = useState(null);
  const [snapshot, setSnapshot] = useState(null);
  const [historyOpen, setHistoryOpen] = useState(false);
  const [orderHistory, setOrderHistory] = useState([]);
  const [confirmCancel, setConfirmCancel] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [sseConnected, setSseConnected] = useState(false);
  const [placing, setPlacing] = useState(false);
  const [paying, setPaying] = useState(false);
  const [demoLoading, setDemoLoading] = useState(false);

  useEffect(() => {
    loadRestaurants();
    if (user?.role === 'CUSTOMER') loadOrders();
  }, [user?.actorId]);

  useEffect(() => {
    if (!selectedRest) return;
    setActiveCategory('All');
    setLoadingMenu(true);
    api
      .get(`/api/restaurants/${selectedRest.id}/menu`)
      .then((res) => {
        const raw = res.data || [];
        const cleaned = raw.filter((it) => !isPlaceholderMenuItem(it));
        setMenu(cleaned.length > 0 ? cleaned : raw);
      })
      .catch(() => setMenu([]))
      .finally(() => setLoadingMenu(false));
  }, [selectedRest?.id]);

  // Live SSE tracking
  useEffect(() => {
    if (eventSourceRef.current) {
      eventSourceRef.current.close();
      eventSourceRef.current = null;
    }
    setSseConnected(false);
    if (!activeOrderId || user?.role !== 'CUSTOMER') return;

    let cancelled = false;
    async function connect() {
      try {
        const snapRes = await api.get(`/api/orders/${activeOrderId}/tracking-snapshot`);
        if (!cancelled) setSnapshot(snapRes.data);

        const ticketRes = await api.post(`/api/orders/${activeOrderId}/track-ticket`);
        if (cancelled) return;

        const es = new EventSource(apiUrl(`/api/orders/${activeOrderId}/track?ticket=${ticketRes.data.ticket}`));
        eventSourceRef.current = es;
        es.onopen = () => !cancelled && setSseConnected(true);
        es.addEventListener('snapshot', (e) => {
          try { setSnapshot(JSON.parse(e.data)); } catch {}
        });
        es.addEventListener('tracking', (e) => {
          try {
            const ev = JSON.parse(e.data);
            setSnapshot((prev) =>
              prev
                ? {
                    ...prev,
                    status: ev.status || prev.status,
                    rider_location: ev.rider_location !== undefined ? ev.rider_location : prev.rider_location,
                    eta: ev.eta || prev.eta,
                    rider: ev.rider_id
                      ? { id: ev.rider_id, name: ev.rider_name || prev.rider?.name || 'Rider' }
                      : prev.rider,
                  }
                : prev
            );
            if (ev.type === 'status' || ev.type === 'assigned') loadOrders();
          } catch {}
        });
        es.onerror = () => !cancelled && setSseConnected(false);
      } catch {
        if (!cancelled) setSseConnected(false);
      }
    }
    connect();
    const poll = setInterval(() => {
      if (!cancelled) {
        api.get(`/api/orders/${activeOrderId}/tracking-snapshot`).then((r) => setSnapshot(r.data)).catch(() => {});
      }
    }, 6000);
    return () => {
      cancelled = true;
      clearInterval(poll);
      eventSourceRef.current?.close();
    };
  }, [activeOrderId, user?.actorId]);

  useEffect(() => {
    const onKey = (e) => {
      if (e.key === 'Escape') {
        setCartOpen(false);
        setChatOpen(false);
        setSearchFocused(false);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  async function loadRestaurants() {
    setLoadingRests(true);
    try {
      const { data } = await api.get('/api/restaurants?size=50');
      const all = data.content || [];
      // Filter out duplicate Eval / lowercase placeholder restaurants so real users see a clean catalog
      const curated = all.filter((r) => !isPlaceholderRestaurant(r));
      const seenNames = new Set();
      const unique = (curated.length > 0 ? curated : all).filter((r) => {
        const key = (r.name || '').trim().toLowerCase();
        if (seenNames.has(key)) return false;
        seenNames.add(key);
        return true;
      });
      setRestaurants(unique);
      if (unique.length > 0 && !selectedRest) {
        setSelectedRest(unique[0]);
      }
    } catch {
      setRestaurants([]);
    } finally {
      setLoadingRests(false);
    }
  }

  async function loadOrders() {
    try {
      const { data } = await api.get('/api/orders?size=10');
      const list = data.content || [];
      setOrders(list);
      if (!activeOrderId && list.length > 0) setActiveOrderId(list[0].id);
    } catch {}
  }

  async function quickStartCustomer() {
    setDemoLoading(true);
    try {
      const { data } = await api.post('/api/eval/actors', {
        riders: 2,
        restaurants: 1,
        customers: 1,
        near: { lat: 28.6315, lng: 77.2167 },
        rider_capacity: 2,
      });
      setSandbox({ ...sandbox, restaurant: data.restaurants[0], customer: data.customers[0], riders: data.riders });
      setSession({
        accessToken: data.customers[0].token,
        refreshToken: null,
        user: { userId: data.customers[0].id, actorId: data.customers[0].id, email: 'demo-customer@tomato.live', role: 'CUSTOMER' },
      });
      await loadRestaurants();
      pushToast('Demo customer ready! Browse kitchens & add dishes.', 'success');
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setDemoLoading(false);
    }
  }

  function updateQty(item, delta, customization = null) {
    if (!selectedRest) return;
    const res = addOrUpdateItem(selectedRest, item, delta, customization);
    if (res.conflict) {
      setPendingCartConflict({
        restaurant: selectedRest,
        item,
        customization,
        currentRestaurantName: res.currentRestaurantName,
      });
      return;
    }
    setCheckoutIdemKey(generateIdempotencyKey('cust'));
  }

  function updateCartEntryQty(entry, delta) {
    addOrUpdateItem({ id: cartRestId, name: cartRestName }, entry, delta);
    setCheckoutIdemKey(generateIdempotencyKey('cust'));
  }

  const cartEntries = Object.values(cartItemsMap || {});
  const cartCount = cartEntries.reduce((s, i) => s + i.qty, 0);
  const cartSubtotal = cartEntries.reduce((s, i) => s + Number(i.price) * i.qty, 0);
  const freeDeliveryThreshold = 199;
  const deliveryFee = cartSubtotal === 0 || cartSubtotal >= freeDeliveryThreshold ? 0 : 29;
  const amountForFreeDelivery = Math.max(0, freeDeliveryThreshold - cartSubtotal);

  const couponDef = appliedCoupon ? COUPONS[appliedCoupon] : null;
  const discountAmount =
    couponDef && cartSubtotal >= couponDef.minSubtotal ? couponDef.calc(cartSubtotal) : 0;
  const estimatedPayable = Math.max(0, cartSubtotal + deliveryFee - discountAmount);

  function applyCoupon() {
    const code = couponInput.trim().toUpperCase();
    const def = COUPONS[code];
    if (!def) {
      pushToast('Invalid coupon. Try TOMATO50 or SAVE10.', 'error');
      return;
    }
    if (cartSubtotal < def.minSubtotal) {
      pushToast(`Add ${formatCurrency(def.minSubtotal - cartSubtotal)} more to use ${code}.`, 'error');
      return;
    }
    setAppliedCoupon(code);
    pushToast(`Coupon ${code} applied!`, 'success');
  }

  async function placeOrder() {
    if (user?.role !== 'CUSTOMER') {
      pushToast('Please sign in to place your order.', 'error');
      return;
    }
    if (cartEntries.length === 0 || !cartRestId) return;
    setPlacing(true);
    try {
      const { data } = await api.post(
        '/api/orders',
        {
          restaurant_id: cartRestId,
          items: cartEntries.map((i) => ({ menu_item_id: i.id, quantity: i.qty })),
          delivery_lat: Number(deliveryLocation.lat),
          delivery_lng: Number(deliveryLocation.lng),
          delivery_address: `${deliveryLocation.address} [Pay: ${paymentMethod}${appliedCoupon ? `, Coupon: ${appliedCoupon}` : ''}]`,
        },
        { headers: { 'Idempotency-Key': checkoutIdemKey } }
      );
      clearCart();
      setAppliedCoupon(null);
      setCouponInput('');
      setCheckoutIdemKey(generateIdempotencyKey('cust'));
      setCartOpen(false);
      setActiveOrderId(data.id);
      setHistoryOpen(false);
      setConfirmCancel(false);
      await loadOrders();
      window.scrollTo({ top: 0, behavior: 'smooth' });
      pushToast('Order placed! Tracking your order live.', 'success');
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setPlacing(false);
    }
  }

  async function reorderPastOrder(order) {
    const rest = restaurants.find((r) => r.id === order.restaurant_id);
    if (!rest) {
      pushToast('Restaurant is currently unavailable.', 'error');
      return;
    }
    try {
      const { data: menuItems } = await api.get(`/api/restaurants/${rest.id}/menu`);
      clearCart();
      setSelectedRest(rest);
      let added = 0;
      for (const it of order.items || []) {
        const match = (menuItems || []).find(
          (m) => m.id === it.menu_item_id || m.name.toLowerCase() === (it.name || '').toLowerCase()
        );
        if (match) {
          addOrUpdateItem(rest, match, it.quantity || 1);
          added++;
        }
      }
      if (added > 0) {
        setCartOpen(true);
        pushToast(`Added ${added} item(s) from your past order!`, 'success');
      } else {
        pushToast('Items from that order are no longer on the menu.', 'info');
      }
    } catch {
      pushToast('Could not reload menu for reorder.', 'error');
    }
  }

  async function cancelActiveOrder() {
    if (!activeOrderId) return;
    setCancelling(true);
    try {
      await api.post(`/api/orders/${activeOrderId}/status`, {
        status: 'CANCELLED',
        reason: 'Cancelled by customer',
      });
      setConfirmCancel(false);
      const snapRes = await api.get(`/api/orders/${activeOrderId}/tracking-snapshot`);
      setSnapshot(snapRes.data);
      await loadOrders();
      pushToast('Order cancelled.', 'info');
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setCancelling(false);
    }
  }

  async function toggleHistory() {
    const next = !historyOpen;
    setHistoryOpen(next);
    if (next && activeOrderId) {
      try {
        const { data } = await api.get(`/api/orders/${activeOrderId}/history`);
        setOrderHistory(data.history || []);
      } catch {
        setOrderHistory([]);
      }
    }
  }

  async function payNow() {
    if (!activeOrderId) return;
    setPaying(true);
    try {
      await api.post('/api/eval/mock-pay', { order_id: activeOrderId });
      const snapRes = await api.get(`/api/orders/${activeOrderId}/tracking-snapshot`);
      setSnapshot(snapRes.data);
      await loadOrders();
      pushToast('Payment verified via HMAC-SHA256! Kitchen notified.', 'success');
    } catch (err) {
      pushToast(getApiError(err), 'error');
    } finally {
      setPaying(false);
    }
  }

  // Enrich restaurants with consistent realistic metadata & live distance from user pin
  const enrichedRests = useMemo(() => {
    return restaurants.map((r, i) => {
      const meta = getRestaurantMeta(r, i);
      const distKm = haversineKm(deliveryLocation, r);
      return { ...r, meta, distKm };
    });
  }, [restaurants, deliveryLocation]);

  // Live search suggestions across restaurants
  const searchSuggestions = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return [];
    return enrichedRests
      .filter(
        (r) =>
          r.name.toLowerCase().includes(q) ||
          r.meta.cuisines.toLowerCase().includes(q)
      )
      .slice(0, 5);
  }, [enrichedRests, search]);

  // Filter + Sort restaurant grid
  const filteredRests = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = enrichedRests.filter((r) => {
      if (q && !r.name.toLowerCase().includes(q) && !r.meta.cuisines.toLowerCase().includes(q)) return false;
      if (vegOnly && !r.meta.isPureVeg) return false;
      if (rating45 && r.meta.rating < 4.5) return false;
      if (fastOnly && Number(r.avg_prep_minutes || 25) > 22) return false;
      if (favOnly && !favouriteIds.includes(r.id)) return false;
      if (craving !== 'All') {
        const hay = `${r.name} ${r.meta.cuisines}`.toLowerCase();
        if (craving === 'Biryani' && !hay.includes('biryani')) return false;
        if (craving === 'Pizza' && !hay.includes('pizza') && !hay.includes('italian')) return false;
        if (craving === 'Desserts' && !hay.includes('dessert') && !hay.includes('patisserie')) return false;
      }
      return true;
    });

    return [...list].sort((a, b) => {
      if (sortBy === 'time') return Number(a.avg_prep_minutes) - Number(b.avg_prep_minutes);
      if (sortBy === 'cost') return a.meta.priceForTwo - b.meta.priceForTwo;
      if (sortBy === 'distance') return (a.distKm ?? 99) - (b.distKm ?? 99);
      return b.meta.rating - a.meta.rating;
    });
  }, [enrichedRests, search, vegOnly, rating45, fastOnly, favOnly, favouriteIds, craving, sortBy]);

  const categories = ['All', ...new Set(menu.map((m) => m.category || 'Mains'))];
  const visibleMenu = useMemo(() => {
    const q = search.trim().toLowerCase();
    return menu.filter((m) => {
      if (activeCategory !== 'All' && (m.category || 'Mains') !== activeCategory) return false;
      if (vegOnly && !isLikelyVeg(m)) return false;
      if (craving !== 'All' && !['Pizza', 'Desserts'].includes(craving)) {
        const hay = `${m.name || ''} ${m.category || ''} ${m.description || ''}`.toLowerCase();
        if (hay.includes(craving.toLowerCase())) return true;
        // If current restaurant matches craving overall, still keep its menu browseable
        const restHay = `${selectedRest?.name || ''}`.toLowerCase();
        if (!restHay.includes(craving.toLowerCase())) return false;
      }
      if (q && menu.some((x) => x.name.toLowerCase().includes(q))) {
        return `${m.name} ${m.description || ''} ${m.category || ''}`.toLowerCase().includes(q);
      }
      return true;
    });
  }, [menu, activeCategory, vegOnly, craving, search, selectedRest?.name]);

  const activeOrder = orders.find((o) => o.id === activeOrderId);

  function selectKitchenAndScroll(r) {
    setSelectedRest(r);
    setTimeout(() => {
      menuSectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }, 80);
  }

  return (
    <CustomerShell
      cartCount={cartCount}
      onCartClick={() => setCartOpen(true)}
      locationLabel={deliveryLocation.label}
      onLocationClick={() => setAddressOpen(true)}
      favCount={favouriteIds.length}
      onShowFavourites={() => {
        setFavOnly((v) => !v);
        kitchensSectionRef.current?.scrollIntoView({ behavior: 'smooth' });
      }}
      onShowOrders={() => ordersSectionRef.current?.scrollIntoView({ behavior: 'smooth' })}
    >
      <div className="space-y-9 pb-20">
        <WrongPortalNotice requiredRole="CUSTOMER" portalName="Customer Portal" />
        {/* Hero with Live Search Suggestions */}
        <section className="relative rounded-[2rem] bg-[#141416] text-white shadow-float animate-fade-up">
          <div className="absolute inset-0 overflow-hidden rounded-[2rem]">
            <img
              src={FOOD_IMAGES.hero}
              alt="Signature dishes"
              onError={handleImgError}
              className="w-full h-full object-cover opacity-50 scale-105"
            />
            <div className="absolute inset-0 bg-gradient-to-r from-[#141416]/95 via-[#141416]/75 to-[#141416]/30" />
          </div>

          <div className="relative z-10 px-6 py-9 sm:px-11 sm:py-12 max-w-2xl space-y-5">
            <span className="inline-flex items-center gap-1.5 text-[11px] font-bold uppercase tracking-[0.18em] text-amber-300">
              <Zap className="w-3.5 h-3.5" /> Free Delivery on Orders Above ₹199
            </span>
            <h1 className="text-3xl sm:text-5xl font-extrabold tracking-tight leading-[1.05]">
              Discover the best food around <span className="text-brand-500">{deliveryLocation.label}.</span>
            </h1>

            <div className="flex flex-wrap items-center gap-3 pt-1">
              <div className="relative flex-1 min-w-[230px] max-w-md">
                <Search className="w-4 h-4 text-stone-400 absolute left-4 top-1/2 -translate-y-1/2 z-10" />
                <input
                  value={search}
                  onFocus={() => setSearchFocused(true)}
                  onBlur={() => setTimeout(() => setSearchFocused(false), 180)}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Search for biryani, pizza, Daryaganj…"
                  className="w-full pl-11 pr-9 py-3.5 rounded-2xl bg-white text-ink text-sm font-medium shadow-lg focus:outline-none focus:ring-4 focus:ring-brand-500/30"
                />
                {search && (
                  <button
                    type="button"
                    onClick={() => setSearch('')}
                    className="absolute right-3 top-1/2 -translate-y-1/2 p-1 rounded-full text-stone-400 hover:bg-stone-100 hover:text-ink"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                )}

                {searchFocused && searchSuggestions.length > 0 && (
                  <div className="absolute left-0 right-0 top-[calc(100%+8px)] bg-white text-ink rounded-2xl shadow-2xl border border-stone-200 overflow-hidden z-30">
                    {searchSuggestions.map((s) => (
                      <button
                        key={s.id}
                        type="button"
                        onMouseDown={() => {
                          setSearch(s.name);
                          setSearchFocused(false);
                          selectKitchenAndScroll(s);
                        }}
                        className="w-full px-4 py-2.5 flex items-center gap-3 hover:bg-brand-50 text-left transition-colors"
                      >
                        <img
                          src={s.meta.image}
                          alt=""
                          onError={handleImgError}
                          className="w-9 h-9 rounded-lg object-cover shrink-0"
                        />
                        <div className="min-w-0 flex-1">
                          <div className="text-xs font-extrabold truncate">{s.name}</div>
                          <div className="text-[11px] text-stone-500 truncate">{s.meta.cuisines}</div>
                        </div>
                        <span className="text-[11px] font-bold text-emerald-700 shrink-0">
                          ★ {s.meta.rating.toFixed(1)}
                        </span>
                      </button>
                    ))}
                  </div>
                )}
              </div>

              {user?.role !== 'CUSTOMER' && DEMO_MODE_ENABLED && (
                <button
                  onClick={quickStartCustomer}
                  disabled={demoLoading}
                  className="px-5 py-3.5 rounded-2xl bg-brand-600 hover:bg-brand-500 text-white text-xs font-extrabold shadow-lg shadow-brand-600/30 transition-all active:scale-95 disabled:opacity-60"
                >
                  {demoLoading ? 'Setting up…' : 'Start Instant Demo'}
                </button>
              )}
            </div>
          </div>
        </section>

        {/* Live Order Tracker */}
        {snapshot && (
          <section className="rounded-[2rem] overflow-hidden shadow-float border border-stone-200/80 bg-white animate-slide-up">
            <div className="bg-gradient-to-r from-brand-600 to-brand-700 text-white px-6 py-5 flex flex-wrap items-center justify-between gap-4">
              <div className="space-y-1">
                <div className="flex items-center gap-2 flex-wrap">
                  <span className="text-[11px] font-extrabold uppercase tracking-[0.16em] text-white/85">
                    {snapshot.status === 'DELIVERED' ? 'Order Delivered' : 'Live Order Status'}
                  </span>
                  <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[10px] font-bold bg-white/15 border border-white/20">
                    <Radio className={`w-3 h-3 ${sseConnected ? 'animate-pulse text-emerald-300' : ''}`} />
                    {sseConnected ? 'Live Stream' : 'Syncing'}
                  </span>
                </div>
                <h2 className="text-2xl font-extrabold tracking-tight">{snapshot.restaurant_name}</h2>
              </div>

              <div className="bg-white/15 backdrop-blur-md border border-white/20 rounded-2xl px-5 py-2.5 text-right">
                <div className="text-[10px] font-bold uppercase tracking-wider text-white/80">
                  Estimated Arrival
                </div>
                <div className="text-2xl font-extrabold font-mono tabular">
                  {formatEta(snapshot.eta?.eta_seconds, snapshot.eta?.eta_status)}
                </div>
              </div>
            </div>

            <div className="p-6 space-y-5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <StatusBadge value={snapshot.status} />
                <span className="text-xs font-mono font-bold text-stone-500 bg-stone-100 px-2.5 py-1 rounded-lg">
                  #{formatOrderCode(snapshot.order_id)}
                </span>
              </div>

              <OrderStepper status={snapshot.status} />

              {snapshot.status === 'PLACED' && snapshot.payment_status === 'PENDING' && (
                <div className="rounded-2xl bg-amber-50 border border-amber-200 p-4 flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <p className="text-sm font-bold text-amber-950">Complete payment to notify the kitchen</p>
                    <p className="text-xs text-amber-800/80 mt-0.5">
                      {DEMO_MODE_ENABLED
                        ? 'Dev mode: invokes the real HMAC-SHA256 webhook server-side.'
                        : 'Awaiting verified payment confirmation.'}
                    </p>
                  </div>
                  <div className="flex items-center gap-2">
                    {DEMO_MODE_ENABLED && (
                      <button
                        onClick={payNow}
                        disabled={paying}
                        className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-brand-600 hover:bg-brand-700 text-white text-xs font-extrabold shadow-sm active:scale-95 transition-all"
                      >
                        <CreditCard className="w-4 h-4" />
                        {paying ? 'Verifying…' : `Pay ${formatCurrency(activeOrder?.total_amount || 0)}`}
                      </button>
                    )}
                    {!confirmCancel ? (
                      <button
                        onClick={() => setConfirmCancel(true)}
                        className="inline-flex items-center gap-1.5 px-4 py-2.5 rounded-xl bg-white hover:bg-stone-100 border border-stone-200 text-stone-700 text-xs font-bold"
                      >
                        <XCircle className="w-3.5 h-3.5" /> Cancel
                      </button>
                    ) : (
                      <div className="inline-flex items-center gap-1.5">
                        <button
                          onClick={cancelActiveOrder}
                          disabled={cancelling}
                          className="px-3.5 py-2 rounded-xl bg-red-600 hover:bg-red-700 text-white text-xs font-bold"
                        >
                          {cancelling ? 'Cancelling…' : 'Confirm Cancel'}
                        </button>
                        <button
                          onClick={() => setConfirmCancel(false)}
                          className="px-3 py-2 rounded-xl bg-white border border-stone-200 text-xs font-semibold text-stone-600"
                        >
                          Keep
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              )}

              <LiveMap
                restaurant={{ lat: snapshot.restaurant_lat, lng: snapshot.restaurant_lng, name: snapshot.restaurant_name }}
                customer={{ lat: snapshot.delivery_lat, lng: snapshot.delivery_lng, label: deliveryLocation.label }}
                rider={
                  snapshot.rider_location
                    ? { lat: snapshot.rider_location.lat, lng: snapshot.rider_location.lng, label: snapshot.rider?.name || 'Rider' }
                    : null
                }
                orderStatus={snapshot.status}
                height="320px"
                defaultShowRadius={snapshot.status === 'READY' && !snapshot.rider_location}
              />

              <div className="rounded-2xl bg-stone-50 border border-stone-200/80 p-4 flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-3">
                  <div className="w-11 h-11 rounded-2xl bg-emerald-600 text-white flex items-center justify-center shrink-0">
                    <Bike className="w-5 h-5" />
                  </div>
                  <div>
                    <div className="text-sm font-extrabold text-ink">
                      {snapshot.rider ? snapshot.rider.name : 'Finding your delivery partner…'}
                    </div>
                    <div className="text-xs text-stone-500">
                      {snapshot.rider
                        ? snapshot.rider_location
                          ? 'Streaming live GPS every 5 seconds'
                          : 'Assigned — awaiting first live GPS ping'
                        : 'Redis GEO dispatch searches nearest riders automatically'}
                    </div>
                  </div>
                </div>
                <button
                  onClick={() => setChatOpen(true)}
                  className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-white hover:bg-brand-50 border border-stone-200 text-xs font-bold text-ink hover:text-brand-700"
                >
                  <Sparkles className="w-3.5 h-3.5 text-brand-600" /> Ask AI Help
                </button>
              </div>

              <div>
                <button
                  type="button"
                  onClick={toggleHistory}
                  className="inline-flex items-center gap-1.5 text-xs font-bold text-stone-500 hover:text-ink"
                >
                  <History className="w-3.5 h-3.5" />
                  Order Timeline
                  {historyOpen ? <ChevronUp className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
                </button>
                {historyOpen && (
                  <div className="mt-3 rounded-2xl border border-stone-200 bg-stone-50/70 p-4 space-y-2.5">
                    {orderHistory.length === 0 ? (
                      <p className="text-xs text-stone-400">No events recorded yet.</p>
                    ) : (
                      orderHistory.map((ev) => (
                        <div key={ev.id} className="flex items-center justify-between gap-2 text-xs">
                          <div className="flex items-center gap-2">
                            <span className="w-2 h-2 rounded-full bg-brand-600 shrink-0" />
                            <span className="font-bold text-ink">{ev.event_type.replace(/_/g, ' ')}</span>
                            {ev.to_status && <StatusBadge value={ev.to_status} />}
                          </div>
                          <span className="font-mono text-[11px] text-stone-400 shrink-0">
                            {new Date(ev.created_at).toLocaleTimeString()}
                          </span>
                        </div>
                      ))
                    )}
                  </div>
                )}
              </div>
            </div>
          </section>
        )}

        {/* Cravings Carousel */}
        <section className="space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-2xl font-extrabold tracking-tight text-ink">What&apos;s on your mind?</h2>
            {craving !== 'All' && (
              <button onClick={() => setCraving('All')} className="text-xs font-bold text-brand-600 hover:underline">
                Clear craving
              </button>
            )}
          </div>
          <div className="flex gap-5 overflow-x-auto no-scrollbar pb-2">
            {CRAVINGS.map((c) => {
              const active = craving === c.key;
              return (
                <button
                  key={c.key}
                  onClick={() => setCraving(c.key)}
                  className="flex flex-col items-center gap-2 shrink-0 group"
                >
                  <div
                    className={`w-20 h-20 sm:w-24 sm:h-24 rounded-full p-1 transition-all duration-300 ${
                      active ? 'ring-[3px] ring-brand-600 bg-brand-50 scale-105' : 'bg-white shadow-sm group-hover:scale-105'
                    }`}
                  >
                    <img src={c.img} alt={c.label} onError={handleImgError} className="w-full h-full object-cover rounded-full" />
                  </div>
                  <span className={`text-xs font-bold ${active ? 'text-brand-600' : 'text-stone-700'}`}>{c.label}</span>
                </button>
              );
            })}
          </div>
        </section>

        {/* Enriched Restaurant Grid + Filters + Sort + Discovery Map */}
        <section ref={kitchensSectionRef} className="space-y-5 scroll-mt-20">
          <div className="flex flex-col lg:flex-row lg:items-end justify-between gap-4">
            <div>
              <h2 className="text-2xl font-extrabold tracking-tight text-ink">
                {favOnly ? 'Your Favourite Kitchens' : `Restaurants in ${deliveryLocation.label}`}
              </h2>
              <p className="text-sm text-stone-500 mt-0.5 tabular">
                {filteredRests.length} curated kitchens open now
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              <button
                onClick={() => setVegOnly((v) => !v)}
                className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-bold border transition-all ${
                  vegOnly ? 'bg-emerald-600 text-white border-emerald-600' : 'bg-white text-stone-700 border-stone-200 hover:border-stone-300'
                }`}
              >
                <Leaf className="w-3.5 h-3.5" /> Pure Veg
              </button>
              <button
                onClick={() => setRating45((v) => !v)}
                className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-bold border transition-all ${
                  rating45 ? 'bg-ink text-white border-ink' : 'bg-white text-stone-700 border-stone-200 hover:border-stone-300'
                }`}
              >
                <Star className="w-3.5 h-3.5" /> Rating 4.5+
              </button>
              <button
                onClick={() => setFastOnly((v) => !v)}
                className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-bold border transition-all ${
                  fastOnly ? 'bg-ink text-white border-ink' : 'bg-white text-stone-700 border-stone-200 hover:border-stone-300'
                }`}
              >
                <SlidersHorizontal className="w-3.5 h-3.5" /> Fast &lt;25m
              </button>
              <button
                onClick={() => setFavOnly((v) => !v)}
                className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-bold border transition-all ${
                  favOnly ? 'bg-brand-600 text-white border-brand-600' : 'bg-white text-stone-700 border-stone-200 hover:border-stone-300'
                }`}
              >
                <Heart className={`w-3.5 h-3.5 ${favOnly ? 'fill-white' : ''}`} /> Saved
              </button>
              <button
                onClick={() => setShowDiscoveryMap((v) => !v)}
                className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-bold border transition-all ${
                  showDiscoveryMap ? 'bg-brand-600 text-white border-brand-600' : 'bg-white text-brand-600 border-brand-200 hover:bg-brand-50'
                }`}
              >
                <MapIcon className="w-3.5 h-3.5" /> Map View
              </button>

              <select
                aria-label="Sort restaurants"
                value={sortBy}
                onChange={(e) => setSortBy(e.target.value)}
                className="px-3 py-2 rounded-xl bg-white border border-stone-200 text-xs font-bold text-ink focus:outline-none focus:ring-2 focus:ring-brand-500/30"
              >
                <option value="rating">Sort: Rating</option>
                <option value="time">Sort: Delivery Time</option>
                <option value="cost">Sort: Cost Low → High</option>
                <option value="distance">Sort: Distance</option>
              </select>
            </div>
          </div>

          {showDiscoveryMap && filteredRests.length > 0 && (
            <div className="card-editorial rounded-3xl p-4 space-y-2 animate-scale-in">
              <div className="flex items-center justify-between px-1 text-xs text-stone-500">
                <span className="font-semibold text-ink flex items-center gap-1.5">
                  <MapPin className="w-3.5 h-3.5 text-brand-600" />
                  Showing {filteredRests.length} kitchens around {deliveryLocation.label}
                </span>
                <button onClick={() => setAddressOpen(true)} className="font-bold text-brand-600 hover:underline">
                  Change Drop Pin
                </button>
              </div>
              <LiveMap
                restaurants={filteredRests.map((r) => ({
                  lat: r.lat,
                  lng: r.lng,
                  name: r.name,
                  active: selectedRest?.id === r.id,
                }))}
                customer={{ lat: deliveryLocation.lat, lng: deliveryLocation.lng, label: deliveryLocation.label }}
                height="320px"
              />
            </div>
          )}

          {loadingRests ? (
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-5">
              {[0, 1, 2, 3].map((i) => (
                <div key={i} className="rounded-3xl bg-white border border-stone-200 overflow-hidden animate-pulse">
                  <div className="h-40 bg-stone-200" />
                  <div className="p-4 space-y-2.5">
                    <div className="h-4 w-2/3 bg-stone-200 rounded" />
                    <div className="h-3 w-1/2 bg-stone-100 rounded" />
                  </div>
                </div>
              ))}
            </div>
          ) : filteredRests.length === 0 ? (
            <div className="card-editorial rounded-3xl p-10 text-center space-y-2">
              <p className="text-sm font-bold text-ink">No restaurants match your current filters.</p>
              <button
                onClick={() => {
                  setSearch('');
                  setCraving('All');
                  setVegOnly(false);
                  setRating45(false);
                  setFastOnly(false);
                  setFavOnly(false);
                }}
                className="text-xs font-bold text-brand-600 hover:underline"
              >
                Reset all filters
              </button>
            </div>
          ) : (
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-5">
              {filteredRests.map((r) => {
                const active = selectedRest?.id === r.id;
                const isFav = favouriteIds.includes(r.id);
                const ratingVal = r.meta.rating;
                const ratingBadgeBg =
                  ratingVal >= 4.5 ? 'bg-emerald-600' : ratingVal >= 4.1 ? 'bg-lime-600' : 'bg-amber-600';

                return (
                  <div
                    key={r.id}
                    onClick={() => selectKitchenAndScroll(r)}
                    className={`group cursor-pointer text-left rounded-3xl overflow-hidden bg-white transition-all duration-300 hover:-translate-y-1 flex flex-col ${
                      active
                        ? 'ring-2 ring-brand-600 shadow-float'
                        : 'border border-stone-200/80 shadow-card hover:shadow-float'
                    }`}
                  >
                    <div className="relative h-40 overflow-hidden bg-stone-200">
                      <img
                        src={r.meta.image}
                        alt={r.name}
                        onError={handleImgError}
                        className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
                      />
                      <div className="absolute inset-0 bg-gradient-to-t from-black/65 via-transparent to-black/15" />

                      <button
                        type="button"
                        aria-label="Toggle favourite"
                        onClick={(e) => {
                          e.stopPropagation();
                          toggleFavourite(r.id);
                        }}
                        className="absolute top-2.5 left-2.5 p-1.5 rounded-full bg-white/90 hover:bg-white shadow-sm transition-transform active:scale-90"
                      >
                        <Heart className={`w-3.5 h-3.5 ${isFav ? 'fill-brand-600 text-brand-600' : 'text-stone-600'}`} />
                      </button>

                      <div className={`absolute top-2.5 right-2.5 inline-flex items-center gap-1 px-2 py-0.5 rounded-lg text-white text-xs font-bold shadow-sm ${ratingBadgeBg}`}>
                        {ratingVal.toFixed(1)} <Star className="w-3 h-3 fill-white" />
                      </div>

                      {r.meta.offer && (
                        <div className="absolute bottom-2.5 left-2.5 right-2.5 flex items-center justify-between gap-2">
                          <span className="text-[10px] font-extrabold uppercase tracking-wide text-white bg-brand-600/95 px-2 py-0.5 rounded-md truncate">
                            {r.meta.offer}
                          </span>
                        </div>
                      )}
                    </div>

                    <div className="p-4 flex-1 flex flex-col justify-between gap-2.5">
                      <div>
                        <div className="flex items-start justify-between gap-2">
                          <h3 className="font-extrabold text-sm text-ink leading-snug line-clamp-1">{r.name}</h3>
                          {r.meta.isPureVeg && (
                            <span className="shrink-0 inline-flex items-center gap-0.5 text-[9px] font-extrabold uppercase px-1.5 py-0.5 rounded bg-emerald-50 text-emerald-700 border border-emerald-200">
                              <Leaf className="w-2.5 h-2.5" /> Veg
                            </span>
                          )}
                        </div>
                        <p className="text-[11px] text-stone-500 truncate mt-0.5">{r.meta.cuisines}</p>
                      </div>

                      <div className="pt-2 border-t border-stone-100 flex items-center justify-between text-[11px] font-semibold text-stone-600 tabular">
                        <span className="inline-flex items-center gap-1">
                          <Clock className="w-3 h-3 text-stone-400" /> {r.meta.etaRange}
                        </span>
                        <span>{formatCurrency(r.meta.priceForTwo)} for two</span>
                      </div>

                      <div className="flex items-center justify-between text-[11px] text-stone-400">
                        <span className="inline-flex items-center gap-1">
                          <MapPin className="w-3 h-3 text-brand-500" />
                          {r.distKm != null ? `${r.distKm.toFixed(1)} km` : 'Connaught Place'}
                        </span>
                        {active && (
                          <span className="text-[10px] font-extrabold uppercase text-brand-600">Viewing Menu</span>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        {/* Rich Multi-Category Menu Section */}
        <section ref={menuSectionRef} className="space-y-5 scroll-mt-20">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-stone-200/80 pb-4">
            <div>
              <p className="text-xs font-bold uppercase tracking-wider text-brand-600">Now Ordering From</p>
              <h2 className="text-2xl font-extrabold tracking-tight text-ink mt-0.5 flex items-center gap-2">
                {selectedRest ? selectedRest.name : 'Select a kitchen'}
                {selectedRest?.meta?.isPureVeg && (
                  <span className="text-[10px] font-extrabold uppercase px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200">
                    Pure Veg
                  </span>
                )}
              </h2>
            </div>

            <div className="flex gap-2 overflow-x-auto no-scrollbar">
              {categories.map((cat) => (
                <button
                  key={cat}
                  onClick={() => setActiveCategory(cat)}
                  className={`px-4 py-1.5 rounded-full text-xs font-bold whitespace-nowrap transition-all ${
                    activeCategory === cat
                      ? 'bg-ink text-white shadow-sm'
                      : 'bg-white border border-stone-200 text-stone-600 hover:border-stone-300'
                  }`}
                >
                  {cat}
                </button>
              ))}
            </div>
          </div>

          {loadingMenu ? (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
              {[0, 1, 2, 3].map((i) => (
                <div key={i} className="h-36 rounded-3xl bg-white border border-stone-200 animate-pulse" />
              ))}
            </div>
          ) : visibleMenu.length === 0 ? (
            <div className="card-editorial rounded-3xl p-10 text-center space-y-2">
              <UtensilsCrossed className="w-6 h-6 text-stone-300 mx-auto" />
              <p className="text-sm font-bold text-ink">No dishes match your active filters.</p>
              <button
                onClick={() => {
                  setCraving('All');
                  setVegOnly(false);
                  setActiveCategory('All');
                }}
                className="text-xs font-bold text-brand-600 hover:underline"
              >
                Show full menu
              </button>
            </div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
              {visibleMenu.map((item) => {
                const qty = cartRestId === selectedRest?.id ? (cartItemsMap[item.id]?.qty || 0) : 0;
                const veg = isLikelyVeg(item);
                const dishRating = getDishRating(item);
                return (
                  <div
                    key={item.id}
                    className="card-editorial rounded-3xl p-5 flex items-center justify-between gap-5 transition-all duration-300"
                  >
                    <div className="flex-1 min-w-0 space-y-1.5">
                      <div className="flex items-center gap-2 flex-wrap">
                        <VegMark veg={veg} />
                        <span className="inline-flex items-center gap-0.5 text-[11px] font-bold text-emerald-700">
                          <Star className="w-3 h-3 fill-emerald-600 text-emerald-600" /> {dishRating}
                        </span>
                        <span className="text-[10px] font-bold uppercase tracking-wider text-stone-400">
                          {item.category || 'Mains'}
                        </span>
                      </div>
                      <h3 className="font-extrabold text-base text-ink">{item.name}</h3>
                      <div className="font-mono font-bold text-base tabular text-ink">
                        {formatCurrency(item.price)}
                      </div>
                      <p className="text-xs text-stone-500 leading-relaxed line-clamp-2">
                        {item.description || 'Prepared fresh to order with house-blended spices.'}
                      </p>
                      <button
                        type="button"
                        onClick={() => setCustomizeItem(item)}
                        className="text-[11px] font-bold text-brand-600 hover:underline pt-0.5"
                      >
                        Customize add-ons
                      </button>
                    </div>

                    <div className="relative w-32 h-28 shrink-0">
                      <img
                        src={getDishImage(item)}
                        alt={item.name}
                        onError={handleImgError}
                        className="w-full h-full object-cover rounded-2xl border border-stone-200/70"
                      />
                      <div className="absolute -bottom-2.5 left-1/2 -translate-x-1/2">
                        {qty === 0 ? (
                          <button
                            onClick={() => updateQty(item, 1)}
                            className="px-6 py-1.5 rounded-xl bg-white hover:bg-brand-50 text-brand-600 border border-stone-200 shadow-md text-xs font-extrabold tracking-wide transition-all active:scale-95"
                          >
                            ADD
                          </button>
                        ) : (
                          <div className="inline-flex items-center gap-2.5 bg-brand-600 text-white rounded-xl px-2.5 py-1.5 shadow-md animate-scale-in">
                            <button onClick={() => updateQty(item, -1)} className="hover:opacity-75">
                              <Minus className="w-3.5 h-3.5" />
                            </button>
                            <span className="text-xs font-mono font-bold w-4 text-center">{qty}</span>
                            <button onClick={() => updateQty(item, 1)} className="hover:opacity-75">
                              <Plus className="w-3.5 h-3.5" />
                            </button>
                          </div>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        {/* Past Orders with Reorder */}
        <section ref={ordersSectionRef} className="card-editorial rounded-3xl p-6 space-y-3 scroll-mt-20">
          <div className="flex items-center justify-between">
            <h3 className="text-base font-extrabold text-ink">Past Orders</h3>
            <span className="text-xs font-mono text-stone-400 tabular">{orders.length} orders</span>
          </div>
          {orders.length === 0 ? (
            <p className="text-xs text-stone-500 py-4">
              {user?.role === 'CUSTOMER'
                ? 'Your completed and live orders will appear here with one-tap reorder.'
                : 'Sign in as a customer to view your past orders and reorder favourites.'}
            </p>
          ) : (
            <div className="divide-y divide-stone-100">
              {orders.map((o) => (
                <div
                  key={o.id}
                  className="py-3.5 px-2 rounded-xl hover:bg-stone-50 flex flex-wrap items-center justify-between gap-3 transition-colors"
                >
                  <button
                    onClick={() => {
                      setActiveOrderId(o.id);
                      window.scrollTo({ top: 0, behavior: 'smooth' });
                    }}
                    className="flex items-center gap-3 text-left min-w-0"
                  >
                    <img
                      src={getRestaurantMeta({ name: o.restaurant_name }, 0).image}
                      alt=""
                      onError={handleImgError}
                      className="w-11 h-11 rounded-xl object-cover shrink-0"
                    />
                    <div>
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className="text-sm font-bold text-ink">{o.restaurant_name}</span>
                        <StatusBadge value={o.status} />
                      </div>
                      <span className="text-[11px] font-mono font-semibold text-stone-400">#{formatOrderCode(o.id)}</span>
                    </div>
                  </button>
                  <div className="flex items-center gap-3">
                    <span className="text-sm font-mono font-bold tabular text-ink">
                      {formatCurrency(o.total_amount)}
                    </span>
                    <button
                      type="button"
                      onClick={() => reorderPastOrder(o)}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-brand-50 hover:bg-brand-100 text-brand-700 border border-brand-200 text-xs font-bold"
                    >
                      <RotateCcw className="w-3 h-3" /> Reorder
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>

      {/* Footer */}
      <CustomerFooter
        onPastOrders={() => ordersSectionRef.current?.scrollIntoView({ behavior: 'smooth' })}
        onSavedAddresses={() => setAddressOpen(true)}
        onFavourites={() => {
          setFavOnly(true);
          kitchensSectionRef.current?.scrollIntoView({ behavior: 'smooth' });
        }}
      />

      {/* Floating Cart Bar */}
      {cartCount > 0 && !cartOpen && (
        <div className="fixed bottom-5 left-1/2 -translate-x-1/2 z-40 w-[92%] max-w-md animate-slide-up">
          <button
            onClick={() => setCartOpen(true)}
            className="w-full flex items-center justify-between px-5 py-3.5 rounded-2xl bg-emerald-700 hover:bg-emerald-800 text-white shadow-float transition-all active:scale-[0.98]"
          >
            <div className="text-left">
              <div className="text-xs font-extrabold">{cartCount} item{cartCount > 1 ? 's' : ''} added</div>
              <div className="text-[11px] font-mono text-emerald-100">
                {formatCurrency(cartSubtotal)} • {deliveryFee === 0 ? 'Free Delivery' : `+₹${deliveryFee} delivery`}
              </div>
            </div>
            <span className="inline-flex items-center gap-1.5 text-sm font-extrabold">
              View Cart <ArrowRight className="w-4 h-4" />
            </span>
          </button>
        </div>
      )}

      {/* Full Functional Checkout Drawer */}
      {cartOpen && (
        <div className="fixed inset-0 z-50 flex justify-end bg-black/45 backdrop-blur-sm animate-fade-in">
          <div className="w-full max-w-md bg-white h-full shadow-2xl p-6 flex flex-col justify-between animate-slide-up">
            <div className="space-y-4 overflow-y-auto pr-1">
              <div className="flex items-center justify-between pb-3 border-b border-stone-100">
                <div>
                  <h2 className="text-xl font-extrabold text-ink">Your Cart ({cartCount})</h2>
                  <p className="text-xs text-stone-500">{cartRestName || selectedRest?.name}</p>
                </div>
                <button onClick={() => setCartOpen(false)} className="p-2 rounded-xl hover:bg-stone-100">
                  <X className="w-5 h-5" />
                </button>
              </div>

              {/* Free Delivery Progress Banner */}
              {cartSubtotal > 0 && (
                <div
                  className={`rounded-xl px-3.5 py-2.5 text-xs font-bold border ${
                    deliveryFee === 0
                      ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
                      : 'bg-amber-50 text-amber-900 border-amber-200'
                  }`}
                >
                  {deliveryFee === 0
                    ? 'FREE delivery unlocked on this order!'
                    : `Add ${formatCurrency(amountForFreeDelivery)} more to unlock FREE delivery (above ₹199)`}
                </div>
              )}

              {/* Saved Address Selector + Mini-Map */}
              <div className="rounded-2xl border border-stone-200 overflow-hidden bg-stone-50">
                <LiveMap
                  customer={{ lat: deliveryLocation.lat, lng: deliveryLocation.lng, label: deliveryLocation.label }}
                  restaurant={selectedRest ? { lat: selectedRest.lat, lng: selectedRest.lng, name: selectedRest.name } : null}
                  height="115px"
                  showControls={false}
                />
                <div className="p-3 space-y-2">
                  <div className="flex items-center justify-between gap-2">
                    <div className="min-w-0">
                      <div className="text-xs font-extrabold text-ink truncate">
                        Delivering to {deliveryLocation.label}
                      </div>
                      <div className="text-[11px] text-stone-500 truncate">{deliveryLocation.address}</div>
                    </div>
                    <button onClick={() => setAddressOpen(true)} className="shrink-0 text-xs font-extrabold text-brand-600 hover:underline">
                      Pin on Map
                    </button>
                  </div>
                  {savedAddresses.length > 1 && (
                    <div className="flex gap-1.5 overflow-x-auto no-scrollbar">
                      {savedAddresses.map((addr) => (
                        <button
                          key={addr.id}
                          type="button"
                          onClick={() => setDeliveryLocation(addr)}
                          className={`px-2.5 py-1 rounded-full text-[10px] font-bold whitespace-nowrap border ${
                            deliveryLocation.id === addr.id
                              ? 'bg-ink text-white border-ink'
                              : 'bg-white text-stone-600 border-stone-200'
                          }`}
                        >
                          {addr.label}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              </div>

              {/* Cart Items */}
              <div className="divide-y divide-stone-100">
                {cartEntries.map((item) => (
                  <div key={item.id} className="py-3 flex items-center justify-between gap-3">
                    <div className="flex items-center gap-3 min-w-0">
                      <img src={getDishImage(item)} alt="" onError={handleImgError} className="w-11 h-11 rounded-xl object-cover shrink-0" />
                      <div className="min-w-0">
                        <div className="text-sm font-bold text-ink truncate">{item.name}</div>
                        <div className="text-xs font-mono text-stone-500">{formatCurrency(item.price)}</div>
                        {item.addOns?.length > 0 && (
                          <div className="text-[10px] text-stone-400 truncate">
                            {item.addOns.map((a) => a.label).join(', ')}
                          </div>
                        )}
                        {item.note && (
                          <div className="text-[10px] text-amber-700 italic truncate">Note: {item.note}</div>
                        )}
                      </div>
                    </div>
                    <div className="inline-flex items-center gap-2 bg-stone-100 rounded-xl px-2 py-1 shrink-0">
                      <button onClick={() => updateCartEntryQty(item, -1)}><Minus className="w-3.5 h-3.5" /></button>
                      <span className="text-xs font-mono font-bold w-4 text-center">{item.qty}</span>
                      <button onClick={() => updateCartEntryQty(item, 1)}><Plus className="w-3.5 h-3.5" /></button>
                    </div>
                  </div>
                ))}
              </div>

              {/* Promo Coupon Code */}
              <div className="rounded-2xl border border-stone-200 p-3 space-y-2">
                <div className="flex items-center gap-1.5 text-xs font-extrabold text-ink">
                  <Tag className="w-3.5 h-3.5 text-brand-600" /> Apply Coupon
                </div>
                <div className="flex gap-2">
                  <input
                    value={couponInput}
                    onChange={(e) => setCouponInput(e.target.value)}
                    placeholder="TOMATO50 or SAVE10"
                    className="flex-1 rounded-xl border border-stone-200 px-3 py-2 text-xs uppercase font-mono focus:outline-none focus:ring-2 focus:ring-brand-500/30"
                  />
                  {appliedCoupon ? (
                    <button
                      type="button"
                      onClick={() => {
                        setAppliedCoupon(null);
                        setCouponInput('');
                      }}
                      className="px-3.5 py-2 rounded-xl bg-stone-100 text-xs font-bold text-stone-700"
                    >
                      Remove
                    </button>
                  ) : (
                    <button
                      type="button"
                      onClick={applyCoupon}
                      className="px-4 py-2 rounded-xl bg-ink text-white text-xs font-bold"
                    >
                      Apply
                    </button>
                  )}
                </div>
                {appliedCoupon && (
                  <div className="text-[11px] font-semibold text-emerald-700">
                    {appliedCoupon} applied — saving {formatCurrency(discountAmount)} (preview)
                  </div>
                )}
              </div>

              {/* Payment Method */}
              <div className="space-y-2">
                <div className="text-xs font-extrabold text-ink">Payment Method</div>
                <div className="grid grid-cols-3 gap-2">
                  {PAYMENT_METHODS.map((pm) => {
                    const Icon = pm.icon;
                    const active = paymentMethod === pm.id;
                    return (
                      <button
                        key={pm.id}
                        type="button"
                        onClick={() => setPaymentMethod(pm.id)}
                        className={`rounded-xl border p-2.5 text-center space-y-1 transition-all ${
                          active ? 'bg-brand-50 border-brand-500 text-brand-800' : 'bg-white border-stone-200 text-stone-600'
                        }`}
                      >
                        <Icon className="w-4 h-4 mx-auto" />
                        <div className="text-[11px] font-extrabold leading-tight">{pm.label}</div>
                      </button>
                    );
                  })}
                </div>
              </div>
            </div>

            {/* Bill Summary */}
            <div className="pt-4 border-t border-stone-200 space-y-1.5">
              <div className="flex justify-between text-xs text-stone-500">
                <span>Item Total</span>
                <span className="font-mono tabular">{formatCurrency(cartSubtotal)}</span>
              </div>
              <div className="flex justify-between text-xs text-stone-500">
                <span>Delivery Fee</span>
                <span className={deliveryFee === 0 ? 'font-bold text-emerald-700' : 'font-mono tabular'}>
                  {deliveryFee === 0 ? 'FREE' : formatCurrency(deliveryFee)}
                </span>
              </div>
              {discountAmount > 0 && (
                <div className="flex justify-between text-xs text-emerald-700 font-semibold">
                  <span>Promo Discount ({appliedCoupon})</span>
                  <span className="font-mono tabular">-{formatCurrency(discountAmount)}</span>
                </div>
              )}
              <div className="flex justify-between text-lg font-extrabold text-ink pt-1.5 border-t border-stone-100">
                <span>To Pay</span>
                <span className="font-mono tabular">{formatCurrency(estimatedPayable)}</span>
              </div>
              <p className="text-[10px] text-stone-400 pb-1">
                Final invoice is calculated strictly server-side from live menu prices.
              </p>
              <button
                onClick={placeOrder}
                disabled={placing || cartEntries.length === 0}
                className="w-full py-3.5 rounded-2xl bg-brand-600 hover:bg-brand-700 text-white font-extrabold text-sm transition-all active:scale-95 disabled:opacity-50"
              >
                {placing ? 'Placing Order…' : `Place Order (${paymentMethod}) • ${formatCurrency(estimatedPayable)}`}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Dish Customization Modal */}
      <DishCustomizeModal
        open={Boolean(customizeItem)}
        item={customizeItem}
        onClose={() => setCustomizeItem(null)}
        onConfirm={(customization) => {
          updateQty(customizeItem, 1, customization);
          pushToast(`Added ${customizeItem.name} to cart`, 'success');
        }}
      />

      {/* Replace Cart Items Confirmation Modal */}
      {pendingCartConflict && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/55 backdrop-blur-sm animate-fade-in">
          <div className="max-w-sm w-full bg-white rounded-3xl shadow-2xl p-6 space-y-4 animate-scale-in">
            <div className="w-11 h-11 rounded-2xl bg-amber-50 text-amber-600 flex items-center justify-center">
              <AlertTriangle className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-lg font-extrabold text-ink">Replace cart items?</h3>
              <p className="text-xs text-stone-500 mt-1 leading-relaxed">
                Your cart already contains items from{' '}
                <strong className="text-ink">{pendingCartConflict.currentRestaurantName}</strong>.
                Clear it and add dishes from{' '}
                <strong className="text-ink">{pendingCartConflict.restaurant.name}</strong>?
              </p>
            </div>
            <div className="grid grid-cols-2 gap-2.5 pt-1">
              <button onClick={() => setPendingCartConflict(null)} className="py-2.5 rounded-xl bg-stone-100 hover:bg-stone-200 text-ink text-xs font-bold">
                No, Keep Cart
              </button>
              <button
                onClick={() => {
                  replaceWithItem(pendingCartConflict.restaurant, pendingCartConflict.item, pendingCartConflict.customization);
                  setCheckoutIdemKey(generateIdempotencyKey('cust'));
                  setPendingCartConflict(null);
                  pushToast(`Switched cart to ${pendingCartConflict.restaurant.name}`, 'info');
                }}
                className="py-2.5 rounded-xl bg-brand-600 hover:bg-brand-700 text-white text-xs font-extrabold"
              >
                Yes, Replace
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Address Pin Picker Modal */}
      <AddressPickerModal
        open={addressOpen}
        value={deliveryLocation}
        onClose={() => setAddressOpen(false)}
        onSave={(next) => {
          saveAddress(next);
          setDeliveryLocation(next);
          pushToast(`Delivery pin saved: ${next.label}`, 'success');
        }}
      />

      {/* Floating AI Concierge — always available! */}
      <button
        onClick={() => setChatOpen((v) => !v)}
        className="fixed bottom-5 right-5 z-40 w-14 h-14 rounded-full bg-gradient-to-br from-brand-500 to-brand-700 text-white shadow-float flex items-center justify-center hover:scale-110 active:scale-95 transition-all"
        title="AI Support Concierge"
      >
        {chatOpen ? <X className="w-6 h-6" /> : <Sparkles className="w-6 h-6" />}
      </button>

      {chatOpen && (
        <div className="fixed bottom-24 right-5 z-40 w-[92vw] max-w-sm h-[480px] animate-scale-in">
          <SupportChat orderId={snapshot?.order_id} />
        </div>
      )}
    </CustomerShell>
  );
}
