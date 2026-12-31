import assert from 'node:assert/strict';
import test from 'node:test';
import { heard, EMPTY, KEPT, nameColor } from '../src/chat.js';
import { censorScenes, joinSound, ourPages, plays, prepareRecording, programsOf, splitSound } from '../src/obsStudio.js';
import { beginning, codecOf, DELTA, inTime, KEY, SETUP, SIZE, waitingRoom, packets, spotOn, touchLine } from '../src/phoneStream.js';
import { clipsOf, startOf, videoOf } from '../src/replays.js';

/** An OBS that remembers: inputs by name, with their settings and mute. */
function obsOf(inputs, extra = {}) {
  const all = new Map(Object.entries(inputs).map(([k, v]) => [k, { settings: {}, muted: false, ...v }]));
  const does = {
    GetInputList: () => ({ inputs: [...all].map(([inputName, v]) => ({ inputName, inputKind: v.kind })) }),
    GetSpecialInputs: () => ({ desktop1: all.has('Desktop') ? 'Desktop' : null, mic1: 'Mic' }),
    GetInputSettings: ({ inputName }) => ({ inputSettings: all.get(inputName).settings }),
    SetInputSettings: ({ inputName, inputSettings }) => { Object.assign(all.get(inputName).settings, inputSettings); },
    GetInputMute: ({ inputName }) => ({ inputMuted: all.get(inputName).muted }),
    SetInputMute: ({ inputName, inputMuted }) => { all.get(inputName).muted = inputMuted; },
    CreateInput: ({ inputName, inputKind, inputSettings }) => { assert.ok(!all.has(inputName)); all.set(inputName, { kind: inputKind, settings: { ...inputSettings }, muted: false }); },
    RemoveInput: ({ inputName }) => { all.delete(inputName); },
    GetRecordDirectory: () => ({ recordDirectory: 'D:/Videos' }),
    GetProfileParameter: ({ parameterName }) => ({ parameterValue: parameterName === 'Mode' ? 'Simple' : 'hybrid_mp4' }),
    GetInputPropertiesListPropertyItems: () => ({ propertyItems: [{ itemName: '[Spotify.exe]: Música', itemValue: 'Música:Chrome:Spotify.exe' }, { itemName: '[Discord.exe]: sala', itemValue: 'sala:Chrome:Discord.exe' }, { itemName: '[Discord.exe]: outra', itemValue: 'outra:Chrome:Discord.exe' }] }),
    ...extra,
  };
  return { all, call: async (type, data = {}) => { if (!does[type]) throw new Error(type); return does[type](data) ?? {}; } };
}
const page = (hash, more = {}) => ({ kind: 'browser_source', settings: { url: `http://localhost:8080/${hash}`, ...more } });
const START = { Desktop: { kind: 'wasapi_output_capture' }, Mic: { kind: 'wasapi_input_capture' }, Forja: page('#/obs/cena') };

test('som separado: o desktop sai da live, a Forja entra, o microfone fica; e tudo volta', async () => {
  const obs = obsOf(START);
  const kept = await splitSound(obs, 'Cena', ['sala:Chrome:Discord.exe']);
  assert.equal(obs.all.get('Desktop').muted, true);
  assert.equal(obs.all.get('Mic').muted, false);
  assert.equal(obs.all.get('Forja').settings.reroute_audio, true);
  assert.equal(obs.all.get('Som: Discord.exe').settings.window, 'sala:Chrome:Discord.exe');
  await joinSound(obs, JSON.parse(JSON.stringify(kept)));
  assert.equal(obs.all.get('Desktop').muted, false);
  assert.equal(obs.all.get('Forja').settings.reroute_audio, false);
  assert.ok(!obs.all.has('Som: Discord.exe'));
});

test('o que já estava mudo continua mudo depois de desfazer, e uma falha não deixa a live sem som', async () => {
  const obs = obsOf({ ...START, Desktop: { kind: 'wasapi_output_capture', muted: true } });
  await joinSound(obs, await splitSound(obs, 'Cena'));
  assert.equal(obs.all.get('Desktop').muted, true);
  const broken = obsOf(START, { CreateInput: () => { throw new Error('não deu'); } });
  await assert.rejects(splitSound(broken, 'Cena', ['a:b:c.exe']));
  assert.equal(broken.all.get('Desktop').muted, false);
  assert.equal(broken.all.get('Forja').settings.reroute_audio, false, 'e o que mudou antes da falha volta');
});

test('a página que grava entra uma vez só, com a permissão, e diz a pasta', async () => {
  const obs = obsOf(START);
  assert.deepEqual(await prepareRecording(obs, 'Cena', 'http://localhost:8080/'), { pasta: 'D:/Videos', formato: 'hybrid_mp4' });
  await prepareRecording(obs, 'Cena', 'http://localhost:8080/');
  assert.deepEqual(await ourPages(obs), { cena: 'Forja', controle: 'Forja (controle)' });
  assert.equal(obs.all.size, 4);
  const s = obs.all.get('Forja (controle)').settings;
  assert.deepEqual([s.url, s.webpage_control_level], ['http://localhost:8080/#/obs/controle', 5]);
  assert.equal(obs.all.get('Forja').settings.webpage_control_level, undefined, 'a página da cena, que abre a câmera, não ganha permissão');
  assert.deepEqual([plays('hybrid_mp4'), plays('mkv'), plays('flv'), plays(null)], [true, true, false, true]);
});

test('os programas abertos são listados sem deixar rastro no OBS', async () => {
  const obs = obsOf(START);
  assert.deepEqual((await programsOf(obs, 'Cena')).map((p) => p.value), ['Música:Chrome:Spotify.exe', 'sala:Chrome:Discord.exe']);
  assert.equal(obs.all.size, 3);
});

test('as cenas da censura são achadas pelo nome', () => {
  assert.deepEqual(censorScenes(['Pausa', 'App', 'Partida ao vivo', 'Partida ao vivo mutado'], 'Pausa'), { cena: 'Partida ao vivo mutado', normal: 'Partida ao vivo' });
  assert.deepEqual(censorScenes(['Jogo', 'Sem microfone (mudo)'], 'Jogo'), { cena: 'Sem microfone (mudo)', normal: 'Jogo' });
  assert.deepEqual(censorScenes(['Jogo'], 'Jogo'), { cena: null, normal: 'Jogo' });
  assert.deepEqual(censorScenes([]), { cena: null, normal: null });
});

test('a imagem do celular com atraso: nada sai antes da hora nem fora de ordem, e sem atraso sai tudo', () => {
  const room = waitingRoom();
  room.ms = 2000;
  [0, 500, 1000].forEach((t) => room.give(`p${t}`, t));
  assert.deepEqual(room.due(1999), []);
  assert.deepEqual(room.due(2500), ['p0', 'p500']);
  room.ms = 0;
  assert.deepEqual(room.due(2501), ['p1000']);
  assert.ok(room.empty);
  const first = beginning();
  const p = (kind, pts) => ({ kind, pts, data: null });
  [p(SIZE, 0), p(SETUP, 0), p(DELTA, 1), p(KEY, 2), p(DELTA, 3), p(KEY, 4), p(DELTA, 5)].forEach((x) => first.take(x));
  assert.deepEqual(first.all().map((x) => x.pts), [0, 0, 4, 5], 'do último quadro inteiro em diante');
});

test('o chat: chega, some quando apagada, não repete e não cresce para sempre', () => {
  const m = (id) => ({ id: String(id), autor: 'a', partes: [] });
  let c = heard(EMPTY, { mensagens: [m(1), m(2)], estado: { ligado: true } });
  c = heard(heard(c, { mensagem: m(2) }), { apagadas: ['1'] });
  assert.deepEqual(c.mensagens.map((x) => x.id), ['2']);
  for (let i = 3; i < KEPT + 50; i++) c = heard(c, { mensagem: m(i) });
  assert.equal(c.mensagens.length, KEPT);
  assert.equal(c.estado.ligado, true);
  assert.equal(nameColor('#FFFFFF', 'x'), '#FFFFFF');
  assert.match(nameColor('#0000FF', 'x'), /color-mix/);
  assert.equal(nameColor(null, 'ana'), nameColor(null, 'ana'));
});

test('a imagem do celular: os pacotes saem inteiros, corte como cortar', () => {
  const packet = (kind, pts, data) => { const b = new Uint8Array(13 + data.length); const v = new DataView(b.buffer); b[0] = kind; v.setBigInt64(1, BigInt(pts)); v.setUint32(9, data.length); b.set(data, 13); return b; };
  const all = new Uint8Array([...packet(1, 0, [0, 0, 0, 1, 0x67, 0x64, 0, 0x28, 9]), ...packet(2, 40, [1, 2, 3]), ...packet(4, 41, [])]);
  for (const size of [1, 5, 13, 100]) {
    const cut = packets();
    const out = [];
    for (let i = 0; i < all.length; i += size) out.push(...cut(all.slice(i, i + size)));
    assert.deepEqual(out.map((p) => [p.kind, p.pts, p.data.length]), [[1, 0, 9], [2, 40, 3], [4, 41, 0]]);
    assert.equal(codecOf(out[0].data), 'avc1.640028');
  }
});

test('o toque cai no ponto certo, com faixas em volta da imagem', () => {
  const box = { left: 10, top: 20, width: 200, height: 200 };
  assert.deepEqual(spotOn(box, [200, 100], 110, 120), { x: 0.5, y: 0.5 });
  assert.deepEqual(spotOn(box, [200, 100], 10, 70), { x: 0, y: 0 });
  assert.ok(spotOn(box, [200, 100], 110, 30).y < 0, 'na faixa preta não é o celular');
});

test('uma conexão muda é dada por morta; uma viva, não', async () => {
  let cut = 0;
  await assert.rejects(inTime(new Promise(() => {}), 10, () => { cut++; }), /silêncio/);
  assert.equal(await inTime(Promise.resolve(3), 10, () => { cut++; }), 3);
  assert.equal(cut, 1);
});

test('os toques vão em ordem e nenhum "soltar" se perde', async () => {
  const sent = [];
  let free;
  const line = touchLine((list) => { sent.push(list); return new Promise((ok) => { free = ok; }); });
  line({ a: 0, d: 0, x: 0 });
  for (let i = 1; i < 6; i++) line({ a: 2, d: 0, x: i });
  line({ a: 1, d: 0, x: 6 });
  free();
  await new Promise((ok) => { setTimeout(ok); });
  assert.deepEqual(sent.map((l) => l.map((x) => [x.a, x.x])), [[[0, 0]], [[2, 5], [1, 6]]]);
});

test('os replays: os momentos que valem, no segundo certo do vídeo', () => {
  const clips = clipsOf({ fights: [{ t: 600, nos: 4, eles: 1 }], mine: [{ t: 605, k: 2, d: 0, a: 1 }, { t: 200, k: 0, d: 1, a: 0 }, { t: 300, k: 0, d: 0, a: 1 }] }, [{ kind: 'virada', m: 12 }, { kind: 'pico', m: 14 }]);
  assert.deepEqual(clips.map((c) => [c.t, c.k]), [[200, 'morte'], [600, 'luta'], [720, 'virada']]);
  const video = { id: 1, jogo: 7, existe: true, zero: 40, segundos: 900 };
  assert.equal(startOf(video, 600), 626);
  assert.equal(startOf(video, 5), 31);
  assert.equal(startOf(video, 2000), null, 'o vídeo acabou antes');
  assert.equal(startOf({ ...video, zero: null }, 600), null);
  assert.equal(videoOf([{ ...video, existe: false }, video], 7), video);
});
