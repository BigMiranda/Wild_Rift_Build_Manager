/** The few line icons of the guide screen (one stroke width; their color is the text's). */
const PATHS = {
  plus: 'M8 3v10M3 8h10',
  minus: 'M3 8h10',
  back: 'M10 3L5 8l5 5',
  close: 'M4 4l8 8M12 4l-8 8',
  dots: 'M3.5 8h.01M8 8h.01M12.5 8h.01',
  undo: 'M6 3L3 6l3 3M3 6h6a4 4 0 010 8H6',
  redo: 'M10 3l3 3-3 3M13 6H7a4 4 0 000 8h3',
  up: 'M8 13V3M4 7l4-4 4 4',
  down: 'M8 3v10M4 9l4 4 4-4',
  trash: 'M3 4.5h10M6.5 4.5V3h3v1.5M4.5 4.5l.6 8.5h5.8l.6-8.5',
  swap: 'M3 5.5h9M9.5 3L12 5.5 9.5 8M13 10.5H4M6.5 8L4 10.5 6.5 13',
  fork: 'M8 2v4M8 6c0 3-4 2-4 5v2M8 6c0 3 4 2 4 5v2',
  forkRest: 'M5 2v12M5 5c0 3 6 2 6 5v4',
  chevron: 'M6 4l4 4-4 4',
  rune: 'M8 2l5 6-5 6-5-6z',
  spell: 'M2.5 8a2.5 2.5 0 105 0a2.5 2.5 0 10-5 0M8.5 8a2.5 2.5 0 105 0a2.5 2.5 0 10-5 0',
  text: 'M3 4h10M3 8h10M3 12h6',
  build: 'M3 3h4v4H3zM9 3h4v4H9zM3 9h4v4H3zM9 9h4v4H9z',
  search: 'M7 11.5a4.5 4.5 0 100-9 4.5 4.5 0 000 9zM10.5 10.5L14 14',
  fit: 'M3 6V3h3M10 3h3v3M13 10v3h-3M6 13H3v-3',
  copy: 'M5 5V3h8v8h-2M3 5h8v8H3z',
  flag: 'M4 14V2.5M4 3h8l-2 3 2 3H4',
  info: 'M8 14A6 6 0 108 2a6 6 0 000 12zM8 7.4v3.4M8 5.2h.01',
  clock: 'M8 14A6 6 0 108 2a6 6 0 000 12zM8 4.8V8l2.2 1.5',
  sell: 'M8 2.5v11M11 5c-.6-1-1.7-1.4-3-1.4-1.700 0-3 .8-3 2.100 0 3 6.100 1.500 6.100 4.500 0 1.400-1.400 2.200-3.100 2.200-1.500 0-2.700-.6-3.200-1.700',
  open: 'M7 3H3v10h10V9M9.500 3H13v3.500M13 3L7.500 8.500',
  star: 'M8 2l1.8 3.8 4.2.5-3.1 2.9.8 4.1L8 11.3 4.3 13.3l.8-4.1L2 6.3l4.2-.5z',
};

export default function Icon({ name, size = 16 }) {
  return (
    <svg width={size} height={size} viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth={name === 'dots' ? 2 : 1.5}
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d={PATHS[name]} /></svg>
  );
}
