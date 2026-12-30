/** The two chats in one, as the app's server tells them (backend live/ChatService), pure: the list after each word of it. */
export const KEPT = 200;
export const EMPTY = { mensagens: [], estado: null };

export function heard(now, said) {
  const next = { ...now };
  if (said.estado) next.estado = said.estado;
  if (said.mensagens) next.mensagens = said.mensagens;
  if (said.mensagem && !next.mensagens.some((m) => m.id === said.mensagem.id)) next.mensagens = [...next.mensagens, said.mensagem].slice(-KEPT);
  if (said.apagadas) next.mensagens = next.mensagens.filter((m) => !said.apagadas.includes(m.id));
  return next;
}

/** The author's color made light enough to be read on the dark background; none chosen = one that is always the same for a name. */
export function nameColor(cor, name) {
  let h = 0;
  for (const c of name) h = (h * 31 + c.codePointAt(0)) % 360;
  if (!cor) return `hsl(${h} 70% 72%)`;
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(cor.slice(i, i + 2), 16));
  const light = (0.299 * r + 0.587 * g + 0.114 * b) / 255;
  return light >= 0.55 ? cor : `color-mix(in srgb, ${cor} ${Math.round(100 * (0.45 / (1 - light)))}%, white)`;
}
