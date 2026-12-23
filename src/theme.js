// The first one is the default: plain white on dark, black on light.
export const ACCENTS = [
  ['#e6e6e6', 'Neutral'], ['#7fb2e5', 'Blue'], ['#7cc49a', 'Green'], ['#e0b25c', 'Amber'], ['#e07a6a', 'Red'],
]

/* Colors from older versions map to the nearest one that's left. */
export function currentAccent(saved) {
  const table = {
    '#38bdf8': '#7fb2e5', '#5ac8fa': '#7fb2e5', '#64d2ff': '#7fb2e5', '#3ea1d9': '#7fb2e5',
    '#34d399': '#7cc49a', '#30d158': '#7cc49a', '#71b06c': '#7cc49a',
    '#fbbf24': '#e0b25c', '#ffd60a': '#e0b25c', '#eeb64d': '#e0b25c',
    '#fb7185': '#e07a6a', '#f87171': '#e07a6a', '#ff6482': '#e07a6a', '#e0503a': '#e07a6a', '#ef8fa5': '#e07a6a',
  }
  return ACCENTS.some(([hex]) => hex === saved) ? saved : table[saved] || ACCENTS[0][0]
}

export function accentInk(hex) {
  // dark ink on light colors, white on dark ones
  const h = hex.replace('#', '')
  const r = parseInt(h.slice(0, 2), 16), g = parseInt(h.slice(2, 4), 16), b = parseInt(h.slice(4, 6), 16)
  const lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255
  return lum > 0.55 ? '#111112' : '#ffffff'
}
