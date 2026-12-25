const OSRM_BASE = 'https://router.project-osrm.org/route/v1/driving';
const ROUTE_CACHE = new Map();
const MAX_CACHE_ENTRIES = 120;

function cacheKey(a, b) {
  return `${Number(a.lat).toFixed(3)},${Number(a.lng).toFixed(3)}|${Number(b.lat).toFixed(3)},${Number(b.lng).toFixed(3)}`;
}

/**
 * Fetches a real road-following route from the free OSRM public server (no API key).
 * Uses ~100m rounded cache keys to respect fair-use limits and avoid redundant calls.
 * Returns { coords: [lat, lng][], distanceKm, durationMin } or null on failure.
 */
export async function fetchRoadRoute(from, to, signal) {
  if (!from?.lat || !from?.lng || !to?.lat || !to?.lng) return null;
  const key = cacheKey(from, to);
  if (ROUTE_CACHE.has(key)) {
    return ROUTE_CACHE.get(key);
  }

  try {
    const url = `${OSRM_BASE}/${from.lng},${from.lat};${to.lng},${to.lat}?overview=full&geometries=geojson`;
    const res = await fetch(url, { signal });
    if (!res.ok) return null;
    const data = await res.json();
    const route = data?.routes?.[0];
    if (!route?.geometry?.coordinates?.length) return null;

    const result = {
      // GeoJSON returns [lng, lat]; Leaflet expects [lat, lng]
      coords: route.geometry.coordinates.map(([lng, lat]) => [lat, lng]),
      distanceKm: route.distance / 1000,
      durationMin: Math.max(1, Math.round(route.duration / 60)),
    };

    if (ROUTE_CACHE.size >= MAX_CACHE_ENTRIES) {
      const oldestKey = ROUTE_CACHE.keys().next().value;
      ROUTE_CACHE.delete(oldestKey);
    }
    ROUTE_CACHE.set(key, result);
    return result;
  } catch {
    return null;
  }
}
