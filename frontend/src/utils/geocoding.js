const NOMINATIM_BASE = 'https://nominatim.openstreetmap.org';

/**
 * Free OpenStreetMap Nominatim place search (no API key required).
 * Returns clean human-readable Indian locations with hidden lat/lng used strictly under the hood.
 */
export async function searchLocations(query, signal) {
  const q = (query || '').trim();
  if (q.length < 3) return [];
  const url = `${NOMINATIM_BASE}/search?format=json&limit=5&addressdetails=1&countrycodes=in&q=${encodeURIComponent(q)}`;
  const res = await fetch(url, { signal, headers: { Accept: 'application/json' } });
  if (!res.ok) return [];
  const data = await res.json();
  return (data || []).map((item) => {
    const addr = item.address || {};
    const shortLabel =
      addr.neighbourhood ||
      addr.suburb ||
      addr.road ||
      addr.city_district ||
      addr.city ||
      addr.town ||
      item.display_name.split(',')[0];
    return {
      id: String(item.place_id),
      label: shortLabel,
      address: item.display_name,
      lat: Number(Number(item.lat).toFixed(6)),
      lng: Number(Number(item.lon).toFixed(6)),
    };
  });
}

/**
 * Converts dragged map pin / browser GPS coordinates into a human-readable street address.
 */
export async function reverseGeocode(lat, lng) {
  try {
    const url = `${NOMINATIM_BASE}/reverse?format=json&lat=${lat}&lon=${lng}`;
    const res = await fetch(url, { headers: { Accept: 'application/json' } });
    if (!res.ok) return null;
    const data = await res.json();
    if (!data?.display_name) return null;
    const addr = data.address || {};
    const shortLabel =
      addr.neighbourhood ||
      addr.suburb ||
      addr.road ||
      addr.city_district ||
      addr.city ||
      addr.town ||
      data.display_name.split(',')[0];
    return {
      label: shortLabel,
      address: data.display_name,
    };
  } catch {
    return null;
  }
}
