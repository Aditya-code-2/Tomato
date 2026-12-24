import { create } from 'zustand';
import { persist } from 'zustand/middleware';

const DEFAULT_LOCATION = {
  id: 'addr-cp',
  label: 'Connaught Place',
  address: 'Block B, Connaught Place, New Delhi',
  lat: 28.6315,
  lng: 77.2167,
};

const DEFAULT_SAVED_ADDRESSES = [
  DEFAULT_LOCATION,
  {
    id: 'addr-ig',
    label: 'Work (India Gate)',
    address: 'Central Secretariat, New Delhi',
    lat: 28.6139,
    lng: 77.209,
  },
];

export const useCartStore = create(
  persist(
    (set, get) => ({
      restaurantId: null,
      restaurantName: null,
      items: {}, // { [menuItemId]: { id, name, price, category, description, image_url, qty, addOns, note } }
      deliveryLocation: DEFAULT_LOCATION,
      savedAddresses: DEFAULT_SAVED_ADDRESSES,
      favouriteIds: [],

      setDeliveryLocation: (loc) => set({ deliveryLocation: loc }),

      saveAddress: (loc) => {
        const list = get().savedAddresses;
        const exists = list.some(
          (a) => a.address.toLowerCase() === (loc.address || '').toLowerCase()
        );
        const entry = {
          id: loc.id || `addr-${Date.now()}`,
          label: loc.label || 'Saved Pin',
          address: loc.address || 'Connaught Place, New Delhi',
          lat: Number(loc.lat),
          lng: Number(loc.lng),
        };
        set({
          deliveryLocation: entry,
          savedAddresses: exists ? list : [entry, ...list].slice(0, 6),
        });
      },

      toggleFavourite: (restId) => {
        const favs = get().favouriteIds;
        const next = favs.includes(restId)
          ? favs.filter((id) => id !== restId)
          : [...favs, restId];
        set({ favouriteIds: next });
      },

      addOrUpdateItem: (restaurant, item, delta, customization = null) => {
        const currentRestId = get().restaurantId;
        const currentItems = get().items;
        const hasOtherRest =
          currentRestId &&
          currentRestId !== restaurant.id &&
          Object.keys(currentItems).length > 0;

        if (hasOtherRest) {
          return { conflict: true, currentRestaurantName: get().restaurantName };
        }

        const existing = currentItems[item.id];
        const nextQty = (existing?.qty || 0) + delta;
        const updated = { ...currentItems };
        if (nextQty <= 0) {
          delete updated[item.id];
        } else {
          updated[item.id] = {
            id: item.id,
            name: item.name,
            price: Number(item.price),
            category: item.category,
            description: item.description,
            image_url: item.image_url,
            qty: nextQty,
            addOns: customization?.addOns ?? existing?.addOns ?? [],
            note: customization?.note ?? existing?.note ?? '',
          };
        }

        const empty = Object.keys(updated).length === 0;
        set({
          restaurantId: empty ? null : restaurant.id,
          restaurantName: empty ? null : restaurant.name,
          items: updated,
        });
        return { conflict: false };
      },

      replaceWithItem: (restaurant, item, customization = null) =>
        set({
          restaurantId: restaurant.id,
          restaurantName: restaurant.name,
          items: {
            [item.id]: {
              id: item.id,
              name: item.name,
              price: Number(item.price),
              category: item.category,
              description: item.description,
              image_url: item.image_url,
              qty: 1,
              addOns: customization?.addOns || [],
              note: customization?.note || '',
            },
          },
        }),

      clearCart: () =>
        set({
          restaurantId: null,
          restaurantName: null,
          items: {},
        }),
    }),
    {
      name: 'tomato-live-cart',
    }
  )
);
