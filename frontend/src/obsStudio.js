/**
 * What the app sets in the user's OBS once, on their click, over obsSocket.js (docs/ao-vivo-estudio.md): the small page
 * that lets the app record, and the stream's own sound. Everything it changes is told and can be put back as it was.
 */
const CONTROL = '#/obs/controle';
/** obs-browser's level that lets a page start and stop a recording; ours only does that (pages/ObsControl.jsx). */
const ALL = 5;
const APP_SOUND = 'wasapi_process_output_capture';

const inputsOf = async (obs) => (await obs.call('GetInputList')).inputs ?? [];
const urlOf = async (obs, name) => (await obs.call('GetInputSettings', { inputName: name }).catch(() => ({}))).inputSettings?.url ?? '';
const free = (names, base) => { let n = base; for (let i = 2; names.includes(n); i++) n = `${base} ${i}`; return n; };

/** Our pages in OBS: { cena, controle } (names; null = not there). */
export async function ourPages(obs) {
  const out = { cena: null, controle: null };
  for (const i of (await inputsOf(obs)).filter((x) => x.inputKind === 'browser_source')) {
    const url = await urlOf(obs, i.inputName);
    if (url.includes(CONTROL)) out.controle ??= i.inputName;
    else if (/#\/obs\/cena/.test(url)) out.cena ??= i.inputName;
  }
  return out;
}

/** Lets the app record: puts the control page in (or gives it back its level). `base` = the app's address. Gives { pasta, formato }. */
export async function prepareRecording(obs, scene, base) {
  const settings = { url: `${base}${CONTROL}`, width: 16, height: 16, shutdown: false, restart_when_active: false, webpage_control_level: ALL };
  const { controle } = await ourPages(obs);
  if (controle) await obs.call('SetInputSettings', { inputName: controle, inputSettings: settings, overlay: true });
  else {
    const names = (await inputsOf(obs)).map((i) => i.inputName);
    await obs.call('CreateInput', { sceneName: scene, inputName: free(names, 'Forja (controle)'), inputKind: 'browser_source', inputSettings: settings, sceneItemEnabled: true });
  }
  const { recordDirectory: pasta } = await obs.call('GetRecordDirectory');
  const param = async (c, n) => (await obs.call('GetProfileParameter', { parameterCategory: c, parameterName: n }).catch(() => ({}))).parameterValue ?? null;
  const mode = await param('Output', 'Mode');
  return { pasta, formato: await param(mode === 'Advanced' ? 'AdvOut' : 'SimpleOutput', 'RecFormat2') };
}

/** Whether the browser plays that recording (OBS's own mkv included: seen on this PC). */
export const plays = (formato) => formato == null || /mp4|mov|mkv/.test(formato);

/**
 * The user's two scenes for being heard and seen or not, when they have not said which: the one named as muted, and the one its
 * name comes from ("Forja mutado" and "Forja"), else the one on air. { normal, cena } (null = not found).
 */
export function censorScenes(cenas, now = null) {
  const cena = cenas.find((n) => /mut|mudo|censur|privad/i.test(n)) ?? null;
  const rest = cenas.filter((n) => n !== cena);
  return { cena, normal: rest.filter((n) => cena?.toLowerCase().startsWith(n.toLowerCase())).sort((a, b) => b.length - a.length)[0] ?? (now !== cena ? now : null) ?? rest[0] ?? null };
}

/** The computer's whole sound in OBS: [{ name, muted }]. */
async function desktopOf(obs) {
  const special = await obs.call('GetSpecialInputs');
  const names = [special.desktop1, special.desktop2, ...(await inputsOf(obs)).filter((i) => i.inputKind === 'wasapi_output_capture').map((i) => i.inputName)];
  return Promise.all([...new Set(names.filter(Boolean))].map(async (name) => ({ name, muted: (await obs.call('GetInputMute', { inputName: name })).inputMuted })));
}

/** The program in a window as OBS writes it ("title:class:exe"). */
export const programOf = (value) => value.split(':').at(-1);

/**
 * The stream hears only the app's page (the game when the page draws the phone, the scene's effects) and the programs
 * chosen; the computer's whole sound is muted there, and goes on in the user's ears. Gives what `joinSound` needs; when a
 * step fails, what was changed is put back first.
 */
export async function splitSound(obs, scene, programs = []) {
  const kept = { muted: [], page: null, created: [] };
  try {
    await split(obs, scene, programs, kept);
  } catch (e) {
    await joinSound(obs, kept).catch(() => {});
    throw e;
  }
  return kept;
}

async function split(obs, scene, programs, kept) {
  const { cena } = await ourPages(obs);
  if (cena) {
    const { inputSettings } = await obs.call('GetInputSettings', { inputName: cena });
    kept.page = { name: cena, before: !!inputSettings.reroute_audio };
    await obs.call('SetInputSettings', { inputName: cena, inputSettings: { reroute_audio: true }, overlay: true });
  }
  for (const window of programs) {
    const inputs = await inputsOf(obs);
    const name = `Som: ${programOf(window)}`;
    if (inputs.some((i) => i.inputName === name)) continue;
    await obs.call('CreateInput', { sceneName: scene, inputName: name, inputKind: APP_SOUND, inputSettings: { window, priority: 2 }, sceneItemEnabled: true });
    kept.created.push(name);
  }
  // last: the stream is never left without its own sound by a step that failed
  for (const d of await desktopOf(obs)) {
    if (d.muted) continue;
    await obs.call('SetInputMute', { inputName: d.name, inputMuted: true });
    kept.muted.push(d.name);
  }
}

/** Everything as it was before `splitSound`. What the user has taken off since is left alone. */
export async function joinSound(obs, kept) {
  const names = (await inputsOf(obs)).map((i) => i.inputName);
  for (const name of kept.muted) if (names.includes(name)) await obs.call('SetInputMute', { inputName: name, inputMuted: false });
  if (kept.page && names.includes(kept.page.name)) await obs.call('SetInputSettings', { inputName: kept.page.name, inputSettings: { reroute_audio: kept.page.before }, overlay: true });
  for (const name of kept.created) if (names.includes(name)) await obs.call('RemoveInput', { inputName: name });
}

/** The programs with a window open now, as OBS lists them: [{ name, value }]. Asked through a source made for it and taken off. */
export async function programsOf(obs, scene) {
  const inputs = await inputsOf(obs);
  let name = inputs.find((i) => i.inputKind === APP_SOUND)?.inputName;
  const made = !name;
  if (made) {
    name = free(inputs.map((i) => i.inputName), 'Forja (lista)');
    await obs.call('CreateInput', { sceneName: scene, inputName: name, inputKind: APP_SOUND, inputSettings: {}, sceneItemEnabled: false });
  }
  try {
    const { propertyItems = [] } = await obs.call('GetInputPropertiesListPropertyItems', { inputName: name, propertyName: 'window' });
    const by = new Map();
    for (const p of propertyItems) if (p.itemValue && !by.has(programOf(p.itemValue))) by.set(programOf(p.itemValue), { name: p.itemName, value: p.itemValue });
    return [...by.values()];
  } finally {
    if (made) await obs.call('RemoveInput', { inputName: name });
  }
}
