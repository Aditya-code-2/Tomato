import React, { useEffect, useMemo, useRef, useState } from 'react';
import L from 'leaflet';
import { Crosshair, Radar } from 'lucide-react';
import { fetchRoadRoute } from '../utils/routing';

function haversineKm(a, b) {
  if (!a || !b) return null;
  const toRad = (deg) => (deg * Math.PI) / 180;
  const R = 6371;
  const dLat = toRad(b.lat - a.lat);
  const dLng = toRad(b.lng - a.lng);
  const sinLat = Math.sin(dLat / 2);
  const sinLng = Math.sin(dLng / 2);
  const h =
    sinLat * sinLat +
    Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * sinLng * sinLng;
  return R * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
}

function createPin(bg, svgInner, pulse = false, label = '') {
  const pill = label
    ? `<div style="position:absolute;bottom:42px;left:50%;transform:translateX(-50%);white-space:nowrap;background:#18181b;color:#fff;font-size:10px;font-weight:700;padding:2px 8px;border-radius:9999px;box-shadow:0 4px 10px rgba(0,0,0,0.22);border:1px solid rgba(255,255,255,0.18);">${label}</div>`
    : '';
  return L.divIcon({
    className: '',
    html: `
      <div style="position:relative;width:38px;height:38px;display:flex;align-items:center;justify-content:center;">
        ${pill}
        ${pulse ? `<div class="rider-pulse-ring" style="position:absolute;inset:0;border-radius:9999px;background:${bg};"></div>` : ''}
        <div style="position:relative;width:34px;height:34px;border-radius:9999px;background:${bg};border:3px solid #fff;box-shadow:0 6px 16px rgba(24,24,27,0.3);display:flex;align-items:center;justify-content:center;color:#fff;">
          ${svgInner}
        </div>
      </div>
    `,
    iconSize: [38, 38],
    iconAnchor: [19, 19],
  });
}

const KITCHEN_SVG =
  '<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 2v7c0 1.1.9 2 2 2h4a2 2 0 0 0 2-2V2"/><path d="M7 2v20"/><path d="M21 15V2a5 5 0 0 0-5 5v6c0 1.1.9 2 2 2h3Zm0 0v7"/></svg>';
const HOME_SVG =
  '<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z"/><circle cx="12" cy="10" r="3"/></svg>';
const RIDER_SVG =
  '<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round"><circle cx="18.5" cy="17.5" r="3.5"/><circle cx="5.5" cy="17.5" r="3.5"/><circle cx="15" cy="5" r="1"/><path d="M12 17.5V14l-3-3 4-3 2 3h2"/></svg>';

const OSM_URL = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
const ARCGIS_FALLBACK_URL =
  'https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}';

export function LiveMap({
  restaurant,
  restaurants = [],
  customer,
  rider,
  riders = [],
  orderStatus,
  height = '360px',
  theme = 'light',
  showControls = true,
  defaultShowRadius = false,
  selectable = false,
  selectedLocation,
  onSelectLocation,
}) {
  const containerRef = useRef(null);
  const mapRef = useRef(null);
  const tileRef = useRef(null);
  const layerRef = useRef(null);
  const boundsRef = useRef([]);
  const fallbackUsedRef = useRef(false);
  const [showRadius, setShowRadius] = useState(defaultShowRadius);
  const [baseRoadRoute, setBaseRoadRoute] = useState(null);
  const [riderRoadRoute, setRiderRoadRoute] = useState(null);

  // Fetch free OSRM road-following route: Kitchen -> Customer
  useEffect(() => {
    if (restaurant?.lat == null || restaurant?.lng == null || customer?.lat == null || customer?.lng == null) {
      setBaseRoadRoute(null);
      return;
    }
    const controller = new AbortController();
    fetchRoadRoute(
      { lat: Number(restaurant.lat), lng: Number(restaurant.lng) },
      { lat: Number(customer.lat), lng: Number(customer.lng) },
      controller.signal
    ).then((res) => {
      if (!controller.signal.aborted) setBaseRoadRoute(res);
    });
    return () => controller.abort();
  }, [restaurant?.lat, restaurant?.lng, customer?.lat, customer?.lng]);

  // Fetch free OSRM road-following route: Rider -> Active Target (Kitchen or Customer)
  useEffect(() => {
    const activeDest =
      orderStatus === 'READY' && restaurant?.lat != null ? restaurant : customer;
    if (rider?.lat == null || rider?.lng == null || activeDest?.lat == null || activeDest?.lng == null) {
      setRiderRoadRoute(null);
      return;
    }
    const controller = new AbortController();
    fetchRoadRoute(
      { lat: Number(rider.lat), lng: Number(rider.lng) },
      { lat: Number(activeDest.lat), lng: Number(activeDest.lng) },
      controller.signal
    ).then((res) => {
      if (!controller.signal.aborted) setRiderRoadRoute(res);
    });
    return () => controller.abort();
  }, [rider?.lat, rider?.lng, restaurant?.lat, restaurant?.lng, customer?.lat, customer?.lng, orderStatus]);

  const liveDistanceKm = useMemo(() => {
    if (!rider?.lat || !rider?.lng) return null;
    const target = orderStatus === 'READY' && restaurant?.lat != null ? restaurant : customer;
    if (!target?.lat || !target?.lng) return null;
    return haversineKm(
      { lat: Number(rider.lat), lng: Number(rider.lng) },
      { lat: Number(target.lat), lng: Number(target.lng) }
    );
  }, [rider, restaurant, customer, orderStatus]);

  useEffect(() => {
    if (!containerRef.current || mapRef.current) return;
    const map = L.map(containerRef.current, {
      center: [28.6139, 77.209],
      zoom: 13,
      zoomControl: false,
      scrollWheelZoom: selectable,
    });
    L.control.zoom({ position: 'bottomright' }).addTo(map);

    const primaryTiles = L.tileLayer(OSM_URL, {
      attribution: '&copy; OpenStreetMap contributors',
      maxZoom: 19,
      crossOrigin: true,
    });
    primaryTiles.on('tileerror', () => {
      if (fallbackUsedRef.current || !mapRef.current) return;
      fallbackUsedRef.current = true;
      primaryTiles.remove();
      tileRef.current = L.tileLayer(ARCGIS_FALLBACK_URL, {
        attribution: 'Tiles &copy; Esri',
        maxZoom: 19,
        crossOrigin: true,
      }).addTo(mapRef.current);
    });
    tileRef.current = primaryTiles.addTo(map);

    mapRef.current = map;
    layerRef.current = L.layerGroup().addTo(map);

    // Ensure tiles size properly inside modals, drawers, and animated containers
    const invalidate = () => {
      if (mapRef.current) mapRef.current.invalidateSize({ animate: false });
    };
    const t1 = setTimeout(invalidate, 60);
    const t2 = setTimeout(invalidate, 260);
    const t3 = setTimeout(invalidate, 600);
    let ro = null;
    if (typeof ResizeObserver !== 'undefined') {
      ro = new ResizeObserver(invalidate);
      ro.observe(containerRef.current);
    }

    return () => {
      clearTimeout(t1);
      clearTimeout(t2);
      clearTimeout(t3);
      ro?.disconnect();
      map.remove();
      mapRef.current = null;
      layerRef.current = null;
      tileRef.current = null;
      fallbackUsedRef.current = false;
    };
  }, []);

  // Interactive click handler for pin-picker mode
  useEffect(() => {
    const map = mapRef.current;
    if (!map || !selectable || !onSelectLocation) return;
    const onClick = (e) => {
      onSelectLocation({
        lat: Number(e.latlng.lat.toFixed(6)),
        lng: Number(e.latlng.lng.toFixed(6)),
      });
    };
    map.on('click', onClick);
    return () => {
      map.off('click', onClick);
    };
  }, [selectable, onSelectLocation]);

  useEffect(() => {
    const map = mapRef.current;
    const group = layerRef.current;
    if (!map || !group) return;
    group.clearLayers();

    const bounds = [];

    // Multi-restaurant discovery map pins
    restaurants.forEach((r) => {
      if (r?.lat == null || r?.lng == null) return;
      const pt = [Number(r.lat), Number(r.lng)];
      L.marker(pt, {
        icon: createPin(r.active ? '#e23744' : '#18181b', KITCHEN_SVG, Boolean(r.active)),
      })
        .bindPopup(`<strong>${r.name || 'Kitchen'}</strong>`)
        .addTo(group);
      bounds.push(pt);
    });

    if (restaurant?.lat != null && restaurant?.lng != null) {
      const pt = [Number(restaurant.lat), Number(restaurant.lng)];
      L.marker(pt, {
        icon: createPin('#18181b', KITCHEN_SVG, false, 'Kitchen'),
      })
        .bindPopup(`<strong>${restaurant.name || 'Kitchen'}</strong>`)
        .addTo(group);
      bounds.push(pt);

      if (showRadius) {
        L.circle(pt, {
          radius: 2000,
          color: '#e23744',
          weight: 1.5,
          fillColor: '#e23744',
          fillOpacity: 0.06,
          dashArray: '5 6',
        }).addTo(group);
      }
    }

    if (customer?.lat != null && customer?.lng != null) {
      const pt = [Number(customer.lat), Number(customer.lng)];
      L.marker(pt, {
        icon: createPin('#e23744', HOME_SVG, false, 'Drop'),
      })
        .bindPopup(`<strong>${customer.label || 'Delivery Point'}</strong>`)
        .addTo(group);
      bounds.push(pt);
    }

    // Dashed base route Kitchen -> Customer (real road polyline via OSRM, straight-line fallback)
    if (restaurant?.lat != null && customer?.lat != null) {
      const baseCoords = baseRoadRoute?.coords || [
        [Number(restaurant.lat), Number(restaurant.lng)],
        [Number(customer.lat), Number(customer.lng)],
      ];
      L.polyline(baseCoords, {
        color: theme === 'dark' ? '#94a3b8' : '#18181b',
        weight: baseRoadRoute ? 3 : 2.5,
        opacity: baseRoadRoute ? 0.45 : 0.3,
        dashArray: '6 8',
      }).addTo(group);
    }

    // Active rider marker + solid Zomato-red real road-following polyline
    if (rider?.lat != null && rider?.lng != null) {
      const rPt = [Number(rider.lat), Number(rider.lng)];
      const activeDest =
        orderStatus === 'READY' && restaurant?.lat != null ? restaurant : customer;
      if (activeDest?.lat != null && activeDest?.lng != null) {
        const legCoords = riderRoadRoute?.coords || [
          rPt,
          [Number(activeDest.lat), Number(activeDest.lng)],
        ];
        // Subtle white casing for crisp street contrast
        if (theme !== 'dark') {
          L.polyline(legCoords, {
            color: '#ffffff',
            weight: 7,
            opacity: 0.9,
            lineCap: 'round',
            lineJoin: 'round',
          }).addTo(group);
        }
        L.polyline(legCoords, {
          color: '#e23744',
          weight: 4,
          opacity: 0.95,
          lineCap: 'round',
          lineJoin: 'round',
        }).addTo(group);
      }
      L.marker(rPt, {
        icon: createPin('#0f9d58', RIDER_SVG, true, rider.label || 'Rider'),
      })
        .bindPopup(`<strong>${rider.label || 'Live Rider'}</strong>`)
        .addTo(group);
      bounds.push(rPt);
    }

    // Fleet markers (Admin Ops / Nearby)
    riders.forEach((r) => {
      if (r?.lat == null || r?.lng == null) return;
      const pt = [Number(r.lat), Number(r.lng)];
      L.marker(pt, { icon: createPin('#10b981', RIDER_SVG, false) })
        .bindPopup(`<strong>${r.label || 'Rider'}</strong>`)
        .addTo(group);
      bounds.push(pt);
    });

    // Optional center coverage ring for fleet map
    if (showRadius && !restaurant && riders.length > 0) {
      L.circle([28.6139, 77.209], {
        radius: 2000,
        color: '#38bdf8',
        weight: 1.5,
        fillColor: '#38bdf8',
        fillOpacity: 0.08,
        dashArray: '5 6',
      }).addTo(group);
    }

    // Interactive selectable drop-pin (Address Picker)
    if (selectable && selectedLocation?.lat != null && selectedLocation?.lng != null) {
      const pt = [Number(selectedLocation.lat), Number(selectedLocation.lng)];
      const marker = L.marker(pt, {
        draggable: true,
        icon: createPin('#e23744', HOME_SVG, true, 'Drag or Click'),
      }).addTo(group);
      marker.on('dragend', () => {
        const pos = marker.getLatLng();
        onSelectLocation?.({
          lat: Number(pos.lat.toFixed(6)),
          lng: Number(pos.lng.toFixed(6)),
        });
      });
      bounds.push(pt);
    }

    boundsRef.current = bounds;
    if (bounds.length === 1) {
      map.setView(bounds[0], selectable ? 15 : 14, { animate: true });
    } else if (bounds.length > 1) {
      map.fitBounds(bounds, { padding: [52, 52], maxZoom: 15, animate: true });
    }
  }, [restaurant, restaurants, customer, rider, riders, orderStatus, theme, showRadius, selectable, selectedLocation, baseRoadRoute, riderRoadRoute]);

  function recenter() {
    const map = mapRef.current;
    const bounds = boundsRef.current;
    if (!map || bounds.length === 0) return;
    if (bounds.length === 1) {
      map.setView(bounds[0], 14, { animate: true });
    } else {
      map.fitBounds(bounds, { padding: [52, 52], maxZoom: 15, animate: true });
    }
  }

  return (
    <div
      className={`relative w-full rounded-2xl overflow-hidden border ${
        theme === 'dark' ? 'border-white/[0.1] bg-slate-900' : 'border-stone-200/80 bg-stone-100'
      }`}
    >
      <div
        ref={containerRef}
        style={{ height, minHeight: height }}
        className={`w-full ${theme === 'dark' ? 'leaflet-dark-tiles' : ''}`}
      />

      {/* Live Distance & Road Time Overlay (OSRM road-snapped, Haversine fallback) */}
      {(riderRoadRoute || liveDistanceKm != null) && (
        <div className="absolute top-3 left-3 z-[400] inline-flex items-center gap-2 px-3 py-1.5 rounded-full bg-zinc-950/90 text-white text-xs font-bold backdrop-blur-md shadow-lg">
          <span className="w-2 h-2 rounded-full bg-emerald-400 animate-pulse" />
          <span>
            {(riderRoadRoute?.distanceKm ?? liveDistanceKm).toFixed(1)} km
            {riderRoadRoute?.durationMin ? ` • ~${riderRoadRoute.durationMin} min` : ''}
          </span>
          <span className="text-zinc-400 font-medium">
            {orderStatus === 'READY' ? 'to kitchen' : 'to drop'}
          </span>
        </div>
      )}

      {/* Floating Map Controls */}
      {showControls && (
        <div className="absolute top-3 right-3 z-[400] flex items-center gap-1.5">
          {(restaurant || riders.length > 0) && (
            <button
              type="button"
              onClick={() => setShowRadius((v) => !v)}
              title="Toggle 2 km dispatch radius"
              className={`inline-flex items-center gap-1 px-2.5 py-1.5 rounded-xl text-[11px] font-bold backdrop-blur-md border shadow-sm transition-colors ${
                showRadius
                  ? 'bg-brand-600 text-white border-brand-600'
                  : theme === 'dark'
                    ? 'bg-slate-900/85 text-slate-200 border-white/15 hover:bg-slate-800'
                    : 'bg-white/90 text-ink border-stone-200 hover:bg-white'
              }`}
            >
              <Radar className="w-3.5 h-3.5" />
              2 km
            </button>
          )}
          <button
            type="button"
            onClick={recenter}
            title="Recenter map"
            className={`p-1.5 rounded-xl backdrop-blur-md border shadow-sm transition-colors ${
              theme === 'dark'
                ? 'bg-slate-900/85 text-slate-200 border-white/15 hover:bg-slate-800'
                : 'bg-white/90 text-ink border-stone-200 hover:bg-white'
            }`}
          >
            <Crosshair className="w-3.5 h-3.5" />
          </button>
        </div>
      )}
    </div>
  );
}
