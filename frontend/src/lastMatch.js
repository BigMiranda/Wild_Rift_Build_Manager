/** The match screen last opened (the "Partida" screen goes back to it). */
export const LAST_MATCH = 'ornn-planner-last-real-match';
export const lastMatch = () => {
  try {
    const v = Number(localStorage.getItem(LAST_MATCH));
    return Number.isFinite(v) && v > 0 ? v : null;
  } catch {
    return null;
  }
};
