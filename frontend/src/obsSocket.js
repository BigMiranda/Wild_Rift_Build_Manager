/**
 * OBS's own remote control (obs-websocket 5, in OBS since 28: Ferramentas > Configurações do servidor WebSocket), used for
 * two things, each on the user's click: to read where their sources are, so that our scene fits around them (obsFit.js), and
 * to put our page or the sources they name in place (docs/ao-vivo-obs.md). It talks only to
 * the OBS of this computer; the password stays in the page's memory and is never saved or sent to the app's server.
 */
export const OBS_ADDRESS = 'ws://127.0.0.1:4455';

const base64 = (buffer) => btoa(String.fromCharCode(...new Uint8Array(buffer)));
const sha = async (text) => base64(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text)));
/** The answer to the server's challenge (the protocol's rule): the password itself never travels. */
export const authOf = async (password, salt, challenge) => sha((await sha(password + salt)) + challenge);

/**
 * A connection: { call(type, data), close() }. Throws 'senha' (wrong or missing password) or 'fora' (nothing answers).
 */
export function connectObs(password, { address = OBS_ADDRESS, Socket = globalThis.WebSocket } = {}) {
  return new Promise((resolve, reject) => {
    const ws = new Socket(address);
    const waiting = new Map();
    let seq = 0;
    let ready = false;
    let gone = false;
    const slow = setTimeout(() => { ws.close(); reject(new Error('fora')); }, 5000);
    const call = (type, data = {}) => new Promise((ok, no) => {
      if (gone) { no(new Error('fora')); return; }
      const id = `r${++seq}`;
      waiting.set(id, { ok, no });
      ws.send(JSON.stringify({ op: 6, d: { requestType: type, requestId: id, requestData: data } }));
    });
    ws.onmessage = async (e) => {
      const { op, d } = JSON.parse(e.data);
      if (op === 0) {
        const auth = d.authentication;
        ws.send(JSON.stringify({ op: 1, d: { rpcVersion: 1, eventSubscriptions: 0, ...(auth ? { authentication: await authOf(password ?? '', auth.salt, auth.challenge) } : {}) } }));
      } else if (op === 2) {
        ready = true;
        clearTimeout(slow);
        resolve({ call, close: () => ws.close(), get open() { return !gone; } });
      } else if (op === 7) {
        const w = waiting.get(d.requestId);
        waiting.delete(d.requestId);
        if (d.requestStatus.result) w?.ok(d.responseData ?? {});
        else w?.no(new Error(d.requestStatus.comment ?? `OBS ${d.requestStatus.code}`));
      }
    };
    ws.onclose = (e) => {
      gone = true;
      clearTimeout(slow);
      waiting.forEach((w) => w.no(new Error('fora')));
      waiting.clear();
      if (!ready) reject(new Error(e.code === 4009 ? 'senha' : 'fora'));
    };
  });
}

/** Whether a source is one of our own pages. */
async function isOurs(obs, item) {
  if (item.inputKind !== 'browser_source') return false;
  const { inputSettings } = await obs.call('GetInputSettings', { inputName: item.sourceName }).catch(() => ({}));
  return /#\/obs(\/|$|\?)/.test(inputSettings?.url ?? '');
}

/** What is in the scene on air, from the bottom up: { scene, canvas: [w, h], sources: [{ id, name, kind, on, ours, w, h (as cropped), transform }] }. */
export async function readObs(obs) {
  const [video, now] = await Promise.all([obs.call('GetVideoSettings'), obs.call('GetCurrentProgramScene')]);
  const scene = now.sceneName ?? now.currentProgramSceneName;
  const { sceneItems } = await obs.call('GetSceneItemList', { sceneName: scene });
  return {
    scene,
    canvas: [video.baseWidth, video.baseHeight],
    sources: await Promise.all([...sceneItems].sort((a, b) => (a.sceneItemIndex ?? 0) - (b.sceneItemIndex ?? 0)).map(async (i) => {
      const t = i.sceneItemTransform;
      return { id: i.sceneItemId, name: i.sourceName, kind: i.inputKind ?? null, on: i.sceneItemEnabled !== false, ours: await isOurs(obs, i), transform: t, w: t.sourceWidth - (t.cropLeft ?? 0) - (t.cropRight ?? 0), h: t.sourceHeight - (t.cropTop ?? 0) - (t.cropBottom ?? 0) };
    })),
  };
}

/** A small picture of a source, as a data address. */
export const pictureOf = async (obs, name, width = 480) => (await obs.call('GetSourceScreenshot', { sourceName: name, imageFormat: 'png', imageWidth: width })).imageData;

/** Our page as a new source on top of the scene on air; the name says it is ours, and a second one takes a number. */
export async function addPage(obs, state, url) {
  const { inputs = [] } = await obs.call('GetInputList');
  const names = new Set(inputs.map((i) => i.inputName));
  let name = 'Forja';
  for (let i = 2; names.has(name); i++) name = `Forja ${i}`;
  await obs.call('CreateInput', { sceneName: state.scene, inputName: name, inputKind: 'browser_source', inputSettings: { url, width: state.canvas[0], height: state.canvas[1] }, sceneItemEnabled: true });
  return name;
}

/** The transform that makes a source fill an area without stretching. */
export const fillArea = (a) => ({
  positionX: a.x, positionY: a.y, rotation: 0, alignment: 5, boundsType: 'OBS_BOUNDS_SCALE_INNER', boundsAlignment: 0, boundsWidth: Math.max(1, a.w), boundsHeight: Math.max(1, a.h),
});

/** A transform as it was, with only what OBS takes back. */
export function backTo(t) {
  const keep = ['positionX', 'positionY', 'rotation', 'scaleX', 'scaleY', 'alignment', 'boundsType', 'boundsAlignment'];
  const out = Object.fromEntries(keep.filter((k) => t[k] != null).map((k) => [k, t[k]]));
  return t.boundsType && t.boundsType !== 'OBS_BOUNDS_NONE' ? { ...out, boundsWidth: Math.max(1, t.boundsWidth), boundsHeight: Math.max(1, t.boundsHeight) } : out;
}

/** Puts each named source under its area: `pairs` = [{ name, box }]. Gives what it moved, to undo. */
export async function alignObs(obs, state, pairs) {
  const moved = [];
  for (const { name, box } of pairs) {
    const s = state.sources.find((x) => x.name === name);
    if (!s) continue;
    await obs.call('SetSceneItemTransform', { sceneName: state.scene, sceneItemId: s.id, sceneItemTransform: fillArea(box) });
    moved.push({ scene: state.scene, id: s.id, name, transform: backTo(s.transform) });
  }
  return moved;
}

export async function undoAlign(obs, moved) {
  for (const m of moved) await obs.call('SetSceneItemTransform', { sceneName: m.scene, sceneItemId: m.id, sceneItemTransform: m.transform });
}
