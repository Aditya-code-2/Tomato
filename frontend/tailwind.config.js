/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      colors: {
        brand: {
          50: '#fff1f2',
          100: '#ffe1e4',
          200: '#ffc8ce',
          500: '#ef4452',
          600: '#e23744',
          700: '#c82835',
        },
        ink: '#18181b',
        surface: '#faf9f7',
      },
      fontFamily: {
        sans: ['"Plus Jakarta Sans"', 'system-ui', '-apple-system', 'sans-serif'],
        mono: ['"JetBrains Mono"', 'ui-monospace', 'SFMono-Regular', 'monospace'],
      },
      boxShadow: {
        card: '0 1px 2px rgba(24, 24, 27, 0.04), 0 8px 24px -12px rgba(24, 24, 27, 0.08)',
        float: '0 12px 40px -12px rgba(24, 24, 27, 0.16)',
      },
    },
  },
  plugins: [],
};
