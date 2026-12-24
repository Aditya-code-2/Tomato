export const FOOD_IMAGES = {
  hero: 'https://images.unsplash.com/photo-1585937421612-70a008356fbe?auto=format&fit=crop&w=1400&q=85',
  biryani: 'https://images.unsplash.com/photo-1563379091339-03b21ab4a4f8?auto=format&fit=crop&w=900&q=85',
  hyderabadiBiryani: 'https://images.unsplash.com/photo-1589302168068-964664d93dc0?auto=format&fit=crop&w=900&q=85',
  paneer: 'https://images.unsplash.com/photo-1631452180519-c014fe946bc7?auto=format&fit=crop&w=900&q=85',
  curry: 'https://images.unsplash.com/photo-1565557623262-b51c2513a641?auto=format&fit=crop&w=900&q=85',
  butterChicken: 'https://images.unsplash.com/photo-1603894584373-5ac82b2ae398?auto=format&fit=crop&w=900&q=85',
  riceBowl: 'https://images.unsplash.com/photo-1742599361498-79824d24e355?auto=format&fit=crop&w=900&q=85',
  pizza: 'https://images.unsplash.com/photo-1565299624946-b28f40a0ae38?auto=format&fit=crop&w=900&q=85',
  salad: 'https://images.unsplash.com/photo-1546069901-ba9599a7e63c?auto=format&fit=crop&w=900&q=85',
  pancakes: 'https://images.unsplash.com/photo-1567620905732-2d1ec7ab7445?auto=format&fit=crop&w=900&q=85',
  beverage: 'https://images.unsplash.com/photo-1551024709-8f23befc6f87?auto=format&fit=crop&w=900&q=85',
  dessert: 'https://images.unsplash.com/photo-1563805042-7684c019e1cb?auto=format&fit=crop&w=900&q=85',
  samosa: 'https://images.unsplash.com/photo-1601050690597-df0568f70950?auto=format&fit=crop&w=900&q=85',
};

const RESTAURANT_META_BY_NAME = {
  'daryaganj heritage kitchen': {
    cuisines: 'North Indian • Mughlai',
    rating: 4.8,
    priceForTwo: 700,
    isPureVeg: false,
    image: FOOD_IMAGES.butterChicken,
    etaRange: '26–32 min',
    offer: '40% OFF up to ₹80',
  },
  "nizam's biryani house": {
    cuisines: 'Hyderabadi • Biryani',
    rating: 4.6,
    priceForTwo: 550,
    isPureVeg: false,
    image: FOOD_IMAGES.hyderabadiBiryani,
    etaRange: '20–26 min',
    offer: 'FREE Dessert above ₹499',
  },
  'saravana veg courtyard': {
    cuisines: 'South Indian • Pure Veg',
    rating: 4.7,
    priceForTwo: 400,
    isPureVeg: true,
    image: FOOD_IMAGES.paneer,
    etaRange: '18–24 min',
    offer: '₹75 OFF above ₹299',
  },
  'haveli tandoor & grill': {
    cuisines: 'Tandoor • Curries',
    rating: 4.4,
    priceForTwo: 650,
    isPureVeg: false,
    image: FOOD_IMAGES.curry,
    etaRange: '25–30 min',
    offer: '20% OFF on Mains',
  },
  'green leaf bowls': {
    cuisines: 'Healthy • Rice Bowls',
    rating: 4.5,
    priceForTwo: 450,
    isPureVeg: true,
    image: FOOD_IMAGES.salad,
    etaRange: '19–25 min',
    offer: 'FREE Drink above ₹399',
  },
  'oven & basil pizzeria': {
    cuisines: 'Italian • Wood-Fired Pizza',
    rating: 4.3,
    priceForTwo: 600,
    isPureVeg: true,
    image: FOOD_IMAGES.pizza,
    etaRange: '22–28 min',
    offer: 'BUY 1 GET 1 Bread',
  },
  'old delhi chaat co.': {
    cuisines: 'Street Food • Chaat',
    rating: 3.9,
    priceForTwo: 300,
    isPureVeg: true,
    image: FOOD_IMAGES.samosa,
    etaRange: '18–22 min',
    offer: '₹50 OFF above ₹199',
  },
  'velvet bean patisserie': {
    cuisines: 'Desserts • Artisan Coffee',
    rating: 4.9,
    priceForTwo: 500,
    isPureVeg: true,
    image: FOOD_IMAGES.dessert,
    etaRange: '20–25 min',
    offer: '15% OFF on Cakes',
  },
};

export function isPlaceholderRestaurant(rest) {
  const name = (rest?.name || '').trim().toLowerCase();
  return name.startsWith('eval restaurant') || name === 'spicy' || name.length < 3;
}

export function isPlaceholderMenuItem(item) {
  const name = (item?.name || '').trim().toLowerCase();
  return name.startsWith('eval default') || name.length < 2;
}

export function getRestaurantMeta(rest, index = 0) {
  const key = (rest?.name || '').trim().toLowerCase();
  if (RESTAURANT_META_BY_NAME[key]) {
    return RESTAURANT_META_BY_NAME[key];
  }
  const pool = [
    FOOD_IMAGES.hero,
    FOOD_IMAGES.biryani,
    FOOD_IMAGES.butterChicken,
    FOOD_IMAGES.paneer,
    FOOD_IMAGES.curry,
    FOOD_IMAGES.riceBowl,
    FOOD_IMAGES.pizza,
    FOOD_IMAGES.salad,
  ];
  const prep = Number(rest?.avg_prep_minutes || 22);
  return {
    cuisines: 'North Indian • Fast Delivery',
    rating: Number(getRestaurantRating(rest)),
    priceForTwo: 400 + (index % 4) * 100,
    isPureVeg: false,
    image: pool[index % pool.length],
    etaRange: `${prep}–${prep + 6} min`,
    offer: null,
  };
}

export function getDishImage(item) {
  if (item?.image_url) return item.image_url;
  const text = `${item?.name || ''} ${item?.category || ''} ${item?.description || ''}`.toLowerCase();
  if (text.includes('pizza') || text.includes('garlic bread')) return FOOD_IMAGES.pizza;
  if (text.includes('salad') || text.includes('falafel') || text.includes('bruschetta')) return FOOD_IMAGES.salad;
  if (text.includes('pancake') || text.includes('waffle') || text.includes('croissant')) return FOOD_IMAGES.pancakes;
  if (text.includes('cake') || text.includes('tiramisu') || text.includes('gulab') || text.includes('kulfi') || text.includes('cheesecake') || text.includes('dessert')) return FOOD_IMAGES.dessert;
  if (text.includes('coffee') || text.includes('lassi') || text.includes('chaas') || text.includes('tea') || text.includes('juice') || text.includes('detox') || text.includes('beverage') || text.includes('cooler') || text.includes('chocolate')) return FOOD_IMAGES.beverage;
  if (text.includes('samosa') || text.includes('chaat') || text.includes('tikki') || text.includes('vada')) return FOOD_IMAGES.samosa;
  if (text.includes('biryani') || text.includes('pulao')) return FOOD_IMAGES.hyderabadiBiryani;
  if (text.includes('paneer') || text.includes('tikka') || text.includes('roll') || text.includes('wrap')) return FOOD_IMAGES.paneer;
  if (text.includes('butter chicken') || text.includes('chicken')) return FOOD_IMAGES.butterChicken;
  if (text.includes('rice') || text.includes('bowl')) return FOOD_IMAGES.riceBowl;
  if (text.includes('curry') || text.includes('masala') || text.includes('makhani')) return FOOD_IMAGES.curry;
  return FOOD_IMAGES.hero;
}

export function getRestaurantImage(rest, index = 0) {
  return getRestaurantMeta(rest, index).image;
}

export function getRestaurantRating(rest) {
  const key = (rest?.name || '').trim().toLowerCase();
  if (RESTAURANT_META_BY_NAME[key]) {
    return RESTAURANT_META_BY_NAME[key].rating.toFixed(1);
  }
  const seed = (rest?.id || 'a').charCodeAt(0) + (rest?.id || 'a').charCodeAt((rest?.id?.length || 1) - 1);
  return (4.0 + ((seed % 9) * 0.1)).toFixed(1);
}

export function getDishRating(item) {
  const seed = (item?.name || 'a').length + (item?.id || 'b').charCodeAt((item?.id?.length || 1) - 1);
  return (4.1 + ((seed % 9) * 0.1)).toFixed(1);
}

export function haversineKm(a, b) {
  if (!a?.lat || !a?.lng || !b?.lat || !b?.lng) return null;
  const toRad = (deg) => (deg * Math.PI) / 180;
  const R = 6371;
  const dLat = toRad(Number(b.lat) - Number(a.lat));
  const dLng = toRad(Number(b.lng) - Number(a.lng));
  const h =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(Number(a.lat))) *
      Math.cos(toRad(Number(b.lat))) *
      Math.sin(dLng / 2) *
      Math.sin(dLng / 2);
  return R * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
}

export function getDishAddOns(item) {
  const cat = (item?.category || '').toLowerCase();
  if (cat.includes('beverage')) {
    return [
      { id: 'less-ice', label: 'Less Ice', price: 0 },
      { id: 'extra-mint', label: 'Extra Mint / Topping', price: 20 },
    ];
  }
  if (cat.includes('dessert')) {
    return [
      { id: 'extra-cream', label: 'Extra Rabri / Cream', price: 35 },
      { id: 'warm-up', label: 'Serve Warm', price: 0 },
    ];
  }
  return [
    { id: 'extra-dip', label: 'Extra Chutney / Dip', price: 25 },
    { id: 'spicy', label: 'Make It Extra Spicy', price: 0 },
    { id: 'butter', label: 'Extra Butter / Cheese', price: 40 },
  ];
}

export const FOOD_FALLBACK_SVG =
  'data:image/svg+xml;utf8,' +
  encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" width="800" height="600" viewBox="0 0 800 600">
      <defs>
        <linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stop-color="#27272a"/>
          <stop offset="100%" stop-color="#7f1d1d"/>
        </linearGradient>
      </defs>
      <rect width="800" height="600" fill="url(#g)"/>
      <circle cx="400" cy="300" r="110" fill="none" stroke="rgba(255,255,255,0.16)" stroke-width="6"/>
      <circle cx="400" cy="300" r="68" fill="rgba(255,255,255,0.08)"/>
      <text x="400" y="310" text-anchor="middle" fill="rgba(255,255,255,0.85)" font-family="system-ui,sans-serif" font-weight="800" font-size="28">tomato.live</text>
    </svg>`
  );

export function handleImgError(e) {
  const img = e.currentTarget;
  if (img.dataset.fallbackApplied) return;
  img.dataset.fallbackApplied = '1';
  img.src = FOOD_FALLBACK_SVG;
}

export function isLikelyVeg(item) {
  const text = `${item?.name || ''} ${item?.description || ''}`.toLowerCase();
  const nonVegTerms = ['chicken', 'mutton', 'lamb', 'fish', 'prawn', 'egg', 'beef', 'pork', 'meat'];
  return !nonVegTerms.some((t) => text.includes(t));
}
