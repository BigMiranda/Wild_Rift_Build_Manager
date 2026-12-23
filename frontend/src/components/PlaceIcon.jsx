const PATHS = {
  campeoes: 'M12 3a4.5 4.5 0 1 1 0 9 4.5 4.5 0 0 1 0-9zm0 11c4.6 0 8 2.3 8 5.4V21H4v-1.6C4 16.3 7.4 14 12 14z',
  marca: 'M3 7h13c0 2.8 2 4 5 4v2c-2.4 0-4 .6-5 2l1 3H7l1-3c-1.2-1.6-2.8-2.4-5-2.6zM9 19h6v2H9z',
  build: 'M13.5 2.5l8 8-3.2 3.2-2.4-2.4L6.4 20.8a2.3 2.3 0 0 1-3.2-3.2l9.5-9.5-2.4-2.4z',
  arena: 'M3 3h4l7.5 7.5-3 3L4 6zM21 3h-4l-3.6 3.6 3 3L20 6zM8.3 12.7l3 3-3.1 3.1 1.1 1.1L8 21l-2.2-2.2L3 21.5 2.5 21l2.7-2.8L3 16l1.1-1.3 1.1 1.1zM15.7 12.7l-3 3 3.1 3.1-1.1 1.1L16 21l2.2-2.2 2.8 2.7.5-.5-2.7-2.8L21 16l-1.1-1.3-1.1 1.1z',
  partidas: 'M5 3h14v18H5zM8 7v2h8V7zm0 4v2h8v-2zm0 4v2h5v-2z',
  laboratorio: 'M9 3h6v2h-1v4.6l5.2 8.6A2 2 0 0 1 17.5 21h-11a2 2 0 0 1-1.7-2.8L10 9.6V5H9zm1.6 9L8.2 16h7.6l-2.4-4z',
  mais: 'M4 5h6v6H4zm10 0h6v6h-6zM4 15h6v6H4zm10 0h6v6h-6z',
  busca: 'M10.5 4a6.5 6.5 0 0 1 5.2 10.4l4.4 4.4-1.4 1.4-4.4-4.4A6.5 6.5 0 1 1 10.5 4zm0 2a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9z',
  seta: 'M9 6l6 6-6 6-1.4-1.4 4.6-4.6-4.6-4.6z',
};

/** The places' marks on the bar, and the search's. */
export default function PlaceIcon({ name, size = 18 }) {
  return <svg className="place-icon" width={size} height={size} viewBox="0 0 24 24" aria-hidden="true"><path d={PATHS[name]} fill="currentColor" /></svg>;
}
